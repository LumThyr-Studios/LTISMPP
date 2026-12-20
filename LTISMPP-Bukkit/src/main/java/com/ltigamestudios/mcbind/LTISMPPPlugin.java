package com.ltigamestudios.mcbind;

import com.ltigamestudios.mcbind.command.BindCommand;
import com.ltigamestudios.mcbind.command.ReloadCommand;
import com.ltigamestudios.mcbind.config.PluginConfig;
import com.ltigamestudios.mcbind.listener.JoinListener;
import com.ltigamestudios.mcbind.service.BindingService;
import com.ltigamestudios.mcbind.service.HeartbeatService;
import com.ltigamestudios.mcbind.service.ServerStatusService;
import com.ltigamestudios.mcbind.web.ApiClient;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * LTI Game Studios SMP 插件（Paper / Bukkit 服务端）。
 *
 * <p>职责：</p>
 * <ul>
 *   <li>加载 plugins/LTISMPP/config.yml、初始化 HTTP 客户端</li>
 *   <li>注册 /bind、/ltimc 命令与进服/下线监听器</li>
 *   <li>启动时上报 serveronline=online、关闭前上报 serveronline=offline</li>
 *   <li>事件驱动在线状态同步 + 定时心跳兜底</li>
 *   <li>进服时异步查询绑定状态（frozen 时踢出）</li>
 * </ul>
 *
 * <p>线程模型：服务器主线程只负责收集在线玩家快照、派发回主线程的任务；
 * 所有 HTTP 请求都在单独的 {@value #WORKER_THREAD_NAME} 守护线程上串行执行，
 * 不会阻塞服务器 tick。只有 onDisable 的 offline 上报会等待该工作线程完成
 * （最多约为 2 倍 HTTP 超时），以保证服务器关闭前确实发出了离线上报。</p>
 */
public final class LTISMPPPlugin extends JavaPlugin {

    /** 允许玩家使用 /bind 的权限节点。 */
    public static final String BIND_PERMISSION = "ltismpp.bind";
    /** 允许使用 /ltimc reload 的权限节点。 */
    public static final String ADMIN_PERMISSION = "ltismpp.admin";
    /** 后台工作线程名称。 */
    public static final String WORKER_THREAD_NAME = "LTISMPP-Worker";

    private static final String[] BANNER = {
            "==============================================",
            "██╗      ████████╗ ██╗ ███████╗ ███╗   ███╗ ██████╗  ██████╗",
            "██║      ╚══██╔══╝ ██║ ██╔════╝ ████╗ ████║ ██╔══██╗ ██╔══██╗",
            "██║         ██║    ██║ ███████╗ ██╔████╔██║ ██████╔╝ ██████╔╝",
            "██║         ██║    ██║ ╚════██║ ██║╚██╔╝██║ ██╔═══╝  ██╔═══╝",
            "███████╗    ██║    ██║ ███████║ ██║ ╚═╝ ██║ ██║       ██║",
            "╚══════╝    ╚═╝    ╚═╝ ╚══════╝ ╚═╝     ╚═╝ ╚═╝       ╚═╝",
            "=============================================="
    };

    private volatile PluginConfig config;
    private volatile ApiClient apiClient;
    private volatile BindingService bindingService;
    private volatile HeartbeatService heartbeatService;
    private volatile ServerStatusService serverStatusService;

    /** 单线程后台执行器：所有 HTTP 请求都在这里串行执行。 */
    private ThreadPoolExecutor worker;

    /** 当前生效的定时心跳任务（热重载时重建）。 */
    private BukkitTask heartbeatTask;

    /** 已（或正在）上报 online 的服务器身份；只在服务器主线程读写。 */
    private AnnouncedServer announcedServer;

    /**
     * 一次 online 上报对应的服务器名称与接口配置。
     * 热重载改了 server-name / api-base / server-token 时要先用旧身份上报 offline。
     */
    private record AnnouncedServer(String serverName, String apiBase, String serverToken,
                                   int timeoutMs, ServerStatusService service) {
        boolean sameTarget(String otherName, String otherApiBase, String otherServerToken) {
            return serverName.equals(otherName)
                    && apiBase.equals(otherApiBase)
                    && serverToken.equals(otherServerToken);
        }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();

        this.worker = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(), runnable -> {
            Thread thread = new Thread(runnable, WORKER_THREAD_NAME);
            thread.setDaemon(true);
            return thread;
        });
        this.heartbeatTask = null;
        this.announcedServer = null;
        applyConfig();

        printBanner();

        registerCommand("bind", new BindCommand(this));
        registerCommand("ltimc", new ReloadCommand(this));

        getServer().getPluginManager().registerEvents(new JoinListener(this), this);

        getLogger().info("LTISMPP enabled. API base: " + config.getApiBase());
        // 先入队 online 上报，再启动定时心跳 / 下一 tick 的 startup 心跳：
        // 单线程 FIFO 保证 serveronline(online) 一定先于本服的心跳到达 Worker。
        announceServerOnlineAtStartup();
        restartHeartbeatTask();
        // 服务器启动完成后（下一 tick）立即全量上报一次在线名单
        runNextTick(() -> syncOnlineStatus("startup"));
    }

    @Override
    public void onDisable() {
        cancelHeartbeatTask();

        AnnouncedServer announced = this.announcedServer;
        this.announcedServer = null;

        ThreadPoolExecutor executor = this.worker;
        this.worker = null;
        if (executor != null) {
            // 丢掉尚未开始的普通任务（心跳 / 状态查询等），让正在执行的那一个自然完成，
            // 再把 offline 报告排到它后面。这样即使关闭时还有在途心跳，也不会出现
            // offline 之后又到达一条本服心跳、把玩家名单重新写回去的情况。
            executor.getQueue().clear();
            if (announced != null && !executor.isShutdown()) {
                ServerStatusService service = announced.service();
                String serverName = announced.serverName();
                try {
                    executor.execute(() -> reportServerStatus(
                            service, serverName, ServerStatusService.STATUS_OFFLINE, "shutdown"));
                } catch (RejectedExecutionException e) {
                    getLogger().warning("Could not queue the server offline report: " + e.getMessage());
                }
            }
            executor.shutdown();

            if (announced != null) {
                // 等待正在执行的任务（至多一个 HTTP 超时）和 offline 上报（至多一个超时）完成。
                long waitMillis = Math.max(5000L, announced.timeoutMs() * 2L + 1000L);
                try {
                    if (!executor.awaitTermination(waitMillis, TimeUnit.MILLISECONDS)) {
                        executor.shutdownNow();
                        getLogger().warning("Timed out waiting for the server offline report to be sent.");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    executor.shutdownNow();
                }
            } else {
                executor.shutdownNow();
            }
        }

        getLogger().info("LTISMPP disabled.");
    }

    /** 用当前配置重建 HTTP 客户端与业务对象。 */
    private void applyConfig() {
        PluginConfig newConfig = PluginConfig.from(getConfig());
        ApiClient client = new ApiClient(newConfig);
        this.config = newConfig;
        this.apiClient = client;
        this.bindingService = new BindingService(client);
        this.heartbeatService = new HeartbeatService(client);
        this.serverStatusService = new ServerStatusService(client);
    }

    /** 启动时上报一次 serveronline=online；server-name 无效时跳过并给出明确提示。 */
    private void announceServerOnlineAtStartup() {
        PluginConfig current = this.config;
        if (!current.hasValidServerName()) {
            warnInvalidServerName();
            return;
        }
        String serverName = current.getServerName();
        ServerStatusService service = this.serverStatusService;
        this.announcedServer = new AnnouncedServer(serverName, current.getApiBase(),
                current.getServerToken(), current.getTimeoutMs(), service);
        executeAsync("server online report", () -> reportServerStatus(
                service, serverName, ServerStatusService.STATUS_ONLINE, "startup"));
    }

    /** 在工作线程上执行 serveronline 请求并记录结果。 */
    private void reportServerStatus(ServerStatusService service, String serverName,
                                    String status, String trigger) {
        ServerStatusService.Result result = service.report(serverName, status);
        if (result.success) {
            getLogger().info("Server status [" + serverName + "] reported: " + status
                    + " (" + trigger + ").");
        } else {
            getLogger().warning("Server status [" + serverName + "] report failed: " + status
                    + " (" + trigger + "): " + result.error);
        }
    }

    private void warnInvalidServerName() {
        getLogger().warning("server-name is missing or invalid: it must be 1-64 characters without "
                + "control characters and must exactly match MC_SERVER_PREVIEWS[].name in the site's worker.js. "
                + "Server online/offline reports and heartbeats are disabled until this is fixed "
                + "(edit plugins/LTISMPP/config.yml, then run /ltimc reload).");
    }

    /** 分行打印启动横幅。 */
    private void printBanner() {
        for (String line : BANNER) {
            getLogger().info(line);
        }
    }

    /** 启动（或热重载后重启）定时心跳：每隔 heartbeat-seconds 秒上报一次在线名单。 */
    private void restartHeartbeatTask() {
        cancelHeartbeatTask();
        if (!config.hasValidServerName()) {
            // 没有有效的 server-name 就无法按网站要求带上 server 字段，不发送心跳。
            return;
        }
        long intervalTicks = config.getHeartbeatSeconds() * 20L;
        heartbeatTask = getServer().getScheduler().runTaskTimer(
                this, () -> syncOnlineStatus("heartbeat"), intervalTicks, intervalTicks);
    }

    private void cancelHeartbeatTask() {
        if (heartbeatTask != null) {
            heartbeatTask.cancel();
            heartbeatTask = null;
        }
    }

    /**
     * 从主线程收集在线名单快照，然后交给后台串行工作线程上报。
     * 必须在服务器主线程调用（Bukkit 的在线玩家集合不是线程安全的）。
     *
     * @param trigger 触发来源标识，用于控制台日志区分（如 join:Steve、quit:Steve）
     */
    public void syncOnlineStatus(String trigger) {
        if (!isEnabled()) {
            return;
        }
        if (!getServer().isPrimaryThread()) {
            throw new IllegalStateException("syncOnlineStatus must be called on the server thread");
        }
        PluginConfig current = this.config;
        if (!current.hasValidServerName()) {
            // 心跳必须带 server 字段；server-name 无效时不发送，等待管理员修正并 reload。
            return;
        }
        String serverName = current.getServerName();

        List<HeartbeatService.PlayerInfo> snapshot = new ArrayList<>();
        for (Player player : getServer().getOnlinePlayers()) {
            snapshot.add(new HeartbeatService.PlayerInfo(player.getName(), player.getUniqueId().toString()));
        }
        int count = snapshot.size();
        HeartbeatService service = this.heartbeatService;

        executeAsync("online sync [" + trigger + "]", () -> {
            boolean ok = service.report(serverName, snapshot);
            if (ok) {
                getLogger().info("Online sync [" + trigger + "] (" + serverName + "): " + count
                        + " online player(s) reported.");
            } else {
                getLogger().warning("Online sync [" + trigger + "] (" + serverName + ") failed.");
            }
        });
    }

    /**
     * 异步查询玩家绑定状态，再回到主线程执行欢迎 / 提示 / 封禁逻辑。
     * 必须在服务器主线程调用。
     */
    public void checkPlayerAsync(Player player) {
        String name = player.getName();
        String uuid = player.getUniqueId().toString();
        BindingService service = this.bindingService;

        executeAsync("status check for " + name, () -> {
            BindingService.StatusResult status = service.status(name, uuid);
            runOnMainThread(() -> handlePlayerStatus(player, name, status));
        });
    }

    /** 回到主线程后的玩家状态处理：未绑定提示、frozen 踢出、正常欢迎。 */
    private void handlePlayerStatus(Player player, String name, BindingService.StatusResult status) {
        if (!isEnabled()) {
            return;
        }
        if (!status.reachable) {
            getLogger().warning("Could not reach site API for player " + name + ": " + status.error);
            return;
        }
        // 查询期间玩家可能已经下线：此时不再发消息/踢人
        if (!player.isOnline()) {
            return;
        }

        if (!status.bound) {
            player.sendMessage(Component.text(
                    "Your Minecraft account is not linked to a site account yet.", NamedTextColor.GRAY));
            getLogger().info(name + " (unbound) joined.");
            return;
        }

        if ("frozen".equalsIgnoreCase(status.status)) {
            player.kick(Component.text("Your account has been frozen. Contact support.", NamedTextColor.RED));
            getLogger().info("Kicked frozen player: " + name);
            return;
        }

        player.sendMessage(Component.text(
                "Welcome back! Linked as " + status.role + ".", NamedTextColor.GREEN));
        getLogger().info(name + " joined as " + status.role + " (site user: " + status.siteUser + ")");
    }

    /**
     * 异步绑定：提交 name + uuid + code，结果回到主线程通过 callback 返回。
     */
    public void bindAsync(String name, String uuid, String code, Consumer<BindingService.Result> callback) {
        BindingService service = this.bindingService;
        executeAsync("bind for " + name, () -> {
            BindingService.Result result = service.bind(name, uuid, code);
            runOnMainThread(() -> callback.accept(result));
        });
    }

    /** 提交到后台串行工作线程。插件关闭期间的提交会被安静地丢弃。 */
    private void executeAsync(String description, Runnable task) {
        ThreadPoolExecutor executor = this.worker;
        if (executor == null || executor.isShutdown()) {
            return;
        }
        try {
            executor.execute(task);
        } catch (RejectedExecutionException e) {
            getLogger().fine("LTISMPP worker is shutting down; dropped " + description);
        }
    }

    /** 从任意线程安排一个在下一 tick 的服务器主线程执行的任务。 */
    public void runNextTick(Runnable task) {
        scheduleSync(task, 1L);
    }

    private void runOnMainThread(Runnable task) {
        scheduleSync(task, 0L);
    }

    /** 回到服务器主线程执行；插件已禁用或服务器关闭时安静地忽略。 */
    private void scheduleSync(Runnable task, long delayTicks) {
        if (!isEnabled()) {
            return;
        }
        try {
            getServer().getScheduler().runTaskLater(this, () -> {
                if (isEnabled()) {
                    task.run();
                }
            }, delayTicks);
        } catch (IllegalPluginAccessException e) {
            getLogger().fine("Server is no longer accepting LTISMPP tasks: " + e.getMessage());
        }
    }

    /**
     * 重新加载 plugins/LTISMPP/config.yml（供 /ltimc reload 使用）。
     * 会重建 HTTP 客户端并按新的 heartbeat-seconds 重启定时心跳。
     *
     * <p>server-name / api-base / server-token 没变时不会重复上报 online，
     * 也不会打断当前服务器的 online 状态。若 server-name 改了（或接口目标改了），
     * 会先用旧配置把旧名称上报为 offline，再用新配置把新名称上报为 online；
     * 若新 server-name 无效，则上报旧名称 offline 并暂停上线/心跳上报。</p>
     */
    public void reloadPlugin() {
        AnnouncedServer previous = this.announcedServer;
        reloadConfig();
        applyConfig();

        PluginConfig current = this.config;
        String newName = current.hasValidServerName() ? current.getServerName() : null;

        if (previous != null && (newName == null
                || !previous.sameTarget(newName, current.getApiBase(), current.getServerToken()))) {
            // 名称或接口目标变了（或新配置无效）：先用旧配置把旧名称置为 offline。
            ServerStatusService oldService = previous.service();
            String oldName = previous.serverName();
            this.announcedServer = null;
            executeAsync("server offline report (reload)", () -> reportServerStatus(
                    oldService, oldName, ServerStatusService.STATUS_OFFLINE, "reload"));
        }

        if (newName == null) {
            this.announcedServer = null;
            warnInvalidServerName();
        } else if (this.announcedServer == null) {
            ServerStatusService service = this.serverStatusService;
            this.announcedServer = new AnnouncedServer(newName, current.getApiBase(),
                    current.getServerToken(), current.getTimeoutMs(), service);
            executeAsync("server online report (reload)", () -> reportServerStatus(
                    service, newName, ServerStatusService.STATUS_ONLINE, "reload"));
        } else {
            // 名称、api-base、token 都没变：不重复上报 online，只更新为新配置的服务对象。
            this.announcedServer = new AnnouncedServer(newName, current.getApiBase(),
                    current.getServerToken(), current.getTimeoutMs(), this.serverStatusService);
        }

        restartHeartbeatTask();
        getLogger().info("Configuration reloaded. API base: " + current.getApiBase());
    }

    /**
     * 安全注册命令：getCommand 可能返回 null（例如 plugin.yml 未声明该命令），
     * 这里显式判空，避免 NPE 并给出可读日志。
     */
    private void registerCommand(String name, CommandExecutor executor) {
        PluginCommand command = getCommand(name);
        if (command == null) {
            getLogger().severe("Command '" + name + "' is not declared in plugin.yml - skipping registration.");
            return;
        }
        command.setExecutor(executor);
        if (executor instanceof TabCompleter tabCompleter) {
            command.setTabCompleter(tabCompleter);
        }
    }

    public PluginConfig getPluginConfig() {
        return config;
    }

    public ApiClient getApiClient() {
        return apiClient;
    }

    public BindingService getBindingService() {
        return bindingService;
    }

    public HeartbeatService getHeartbeatService() {
        return heartbeatService;
    }

    public ServerStatusService getServerStatusService() {
        return serverStatusService;
    }
}
