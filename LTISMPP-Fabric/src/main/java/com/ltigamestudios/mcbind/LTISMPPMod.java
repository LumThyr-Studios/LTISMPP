package com.ltigamestudios.mcbind;

import com.ltigamestudios.mcbind.command.BindCommand;
import com.ltigamestudios.mcbind.command.ReloadCommand;
import com.ltigamestudios.mcbind.config.ModConfig;
import com.ltigamestudios.mcbind.listener.JoinListener;
import com.ltigamestudios.mcbind.service.BindingService;
import com.ltigamestudios.mcbind.service.HeartbeatService;
import com.ltigamestudios.mcbind.service.HeartbeatService.PlayerInfo;
import com.ltigamestudios.mcbind.service.ServerStatusService;
import com.ltigamestudios.mcbind.web.ApiClient;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * LTI Game Studios SMP 模组（服务端）。
 *
 * 职责：
 *   加载 config/ltismpp.json、初始化 HTTP 客户端
 *   注册 /bind、/ltimc 命令
 *   注册进服/下线回调（事件驱动在线状态同步 + 绑定状态校验）
 *   启动定时心跳上报（兜底纠正）
 *   启动完成后上报服务器 online，关闭前上报 offline
 */
public final class LTISMPPMod implements DedicatedServerModInitializer {

    public static final String MOD_ID = "ltismpp";
    public static final Logger LOGGER = LoggerFactory.getLogger("LTISMPP");

    private static final String[] BANNER = {
            "==============================================",
            "██╗      ████████╗ ██╗ ███████╗ ███╗   ███╗ ██████╗  ██████╗",
            "██║      ╚══██╔══╝ ██║ ██╔════╝ ████╗ ████║ ██╔══██╗ ██╔══██╗",
            "██║         ██║    ██║ ███████╗ ██╔████╔██║ ██████╔╝ ██████╔╝",
            "██║         ██║    ██║ ╚════██║ ██║╚██╔╝██║ ██╔═══╝  ██╔═══╝",
            "███████╗    ██║    ██║ ███████║ ██║ ╚═╝ ██║ ██║      ██║",
            "╚══════╝    ╚═╝    ╚═╝ ╚══════╝ ╚═╝     ╚═╝ ╚═╝      ╚═╝",
            "=============================================="
    };

    /** 单线程后台执行器：所有 HTTP 请求都在这里串行执行，避免阻塞服务器主线程 */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "LTISMPP-Worker");
        thread.setDaemon(true);
        return thread;
    });

    /** 串行化 Worker 的网络任务，并保证关闭时的 offline 一定排在在途请求之后。 */
    private final Object networkLock = new Object();

    private Path configDir;
    private volatile ModConfig config;
    private volatile ApiClient apiClient;
    private volatile BindingService bindingService;
    private volatile HeartbeatService heartbeatService;
    private volatile ServerStatusService serverStatusService;

    /** 本次运行实际向 Worker 登记的服务器名；启动时固定，避免 reload 改名校验出现残留状态。 */
    private volatile String activeServerName = "";
    private volatile boolean serverStarted;
    private volatile boolean serverStopping;

    private int heartbeatTicks;
    private int heartbeatIntervalTicks = 20 * 120;

    @Override
    public void onInitializeServer() {
        this.configDir = FabricLoader.getInstance().getConfigDir();
        this.config = ModConfig.load(configDir);
        applyConfig();

        printBanner();

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            BindCommand.register(dispatcher, this);
            ReloadCommand.register(dispatcher, this);
        });

        JoinListener.register(this);

        ServerLifecycleEvents.SERVER_STARTED.register(this::onServerStarted);
        ServerLifecycleEvents.SERVER_STOPPING.register(this::onServerStopping);

        ServerTickEvents.END_SERVER_TICK.register(this::onServerTick);
    }

    /** 用当前配置重建 HTTP 客户端与业务对象 */
    private void applyConfig() {
        ApiClient client = new ApiClient(config);
        this.apiClient = client;
        this.bindingService = new BindingService(client);
        this.heartbeatService = new HeartbeatService(client);
        this.serverStatusService = new ServerStatusService(client);
        this.heartbeatIntervalTicks = Math.max(5, config.getHeartbeatSeconds()) * 20;
    }

    private void printBanner() {
        for (String line : BANNER) {
            LOGGER.info(line);
        }
    }

    /**
     * 启动完成：先向 Worker 报告 online（Worker 会清空本服旧在线名单），
     * 再立即上报当前在线名单。两者都在同一个单线程 FIFO 队列中，顺序有保证。
     */
    private void onServerStarted(MinecraftServer server) {
        if (serverStarted || serverStopping) {
            return;
        }
        serverStarted = true;
        String serverName = config.getServerName();
        this.activeServerName = serverName;
        LOGGER.info("LTI Game Studios SMP mod enabled. API base: {}", config.getApiBase());

        if (serverName.isEmpty()) {
            LOGGER.warn("serverName is not configured in config/ltismpp.json; "
                    + "server online/offline reporting is disabled and heartbeats use the legacy server-less format.");
        } else {
            ServerStatusService service = this.serverStatusService;
            submitNetworkTask(() -> {
                ApiClient.ApiResponse response = service.reportOnline(serverName);
                if (response.ok()) {
                    LOGGER.info("Server status reported [{}]: {}", serverName, ServerStatusService.STATUS_ONLINE);
                } else {
                    LOGGER.warn("Failed to report server [{}] online: {}", serverName, response.errorMessage());
                }
            });
        }

        syncOnlineStatus(server, "startup");
    }

    /**
     * 关闭前：取消尚未执行的排队任务，必要时中断在途请求，然后同步等待 offline 上报完成。
     * 这样不会把 online 留在网站上，也不会出现旧心跳晚于 offline 写入而把玩家重新标记在线。
     */
    private void onServerStopping(MinecraftServer server) {
        if (serverStopping) {
            return;
        }
        serverStopping = true;

        String serverName = activeServerName;
        ServerStatusService service = this.serverStatusService;
        worker.shutdownNow();

        long graceMillis = Math.max(1000L, (long) config.getTimeoutMs());
        try {
            if (!worker.awaitTermination(graceMillis, TimeUnit.MILLISECONDS)) {
                LOGGER.warn("Worker did not stop within {} ms; waiting for its in-flight request before offline report.",
                        graceMillis);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOGGER.warn("Interrupted while stopping the LTISMPP worker; proceeding with offline report.");
        }

        if (serverName.isEmpty()) {
            LOGGER.info("serverName is not configured; skipped server offline report.");
            return;
        }

        synchronized (networkLock) {
            try {
                ApiClient.ApiResponse response = service.reportOffline(serverName);
                if (response.ok()) {
                    LOGGER.info("Server status reported [{}]: {}", serverName, ServerStatusService.STATUS_OFFLINE);
                } else {
                    LOGGER.warn("Failed to report server [{}] offline: {}", serverName, response.errorMessage());
                }
            } catch (RuntimeException e) {
                LOGGER.warn("Failed to report server [{}] offline: {}", serverName, e.toString());
            }
        }
    }

    /**
     * 把网络任务交给唯一的 Worker 线程。所有任务共享 networkLock，关闭时可以直接
     * 在服务器线程等待该锁，确保 offline 请求严格发生在所有在途请求之后。
     *
     * @return 任务是否已成功提交
     */
    private boolean submitNetworkTask(Runnable task) {
        if (serverStopping || worker.isShutdown()) {
            return false;
        }
        try {
            worker.execute(() -> {
                synchronized (networkLock) {
                    try {
                        task.run();
                    } catch (RuntimeException e) {
                        LOGGER.error("Background LTISMPP task failed", e);
                    }
                }
            });
            return true;
        } catch (RejectedExecutionException e) {
            LOGGER.debug("LTISMPP worker is shutting down; task rejected.");
            return false;
        }
    }

    private void onServerTick(MinecraftServer server) {
        if (++heartbeatTicks < heartbeatIntervalTicks) {
            return;
        }
        heartbeatTicks = 0;
        syncOnlineStatus(server, "heartbeat");
    }

    /**
     * 从主线程收集在线名单，然后在后台线程上报。
     *
     * @param trigger 触发来源标识，用于控制台日志区分（如 join:Steve、quit:Steve）
     */
    public void syncOnlineStatus(MinecraftServer server, String trigger) {
        if (serverStopping || worker.isShutdown()) {
            return;
        }
        List<PlayerInfo> snapshot = new ArrayList<>();
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            snapshot.add(new PlayerInfo(player.getGameProfile().getName(), player.getUuid().toString()));
        }
        int count = snapshot.size();
        HeartbeatService service = this.heartbeatService;
        String serverName = this.activeServerName;
        submitNetworkTask(() -> {
            boolean ok = service.report(serverName, snapshot);
            if (ok) {
                LOGGER.info("Online sync [{}]: {} online player(s) reported.", trigger, count);
            } else {
                LOGGER.warn("Online sync [{}] failed.", trigger);
            }
        });
    }

    /** 异步查询绑定状态，回到主线程执行封禁/欢迎逻辑 */
    public void checkPlayerAsync(MinecraftServer server, ServerPlayerEntity player) {
        String name = player.getGameProfile().getName();
        String uuid = player.getUuid().toString();
        BindingService service = this.bindingService;
        submitNetworkTask(() -> {
            BindingService.StatusResult status = service.status(name, uuid);
            executeOnServer(server, () -> handlePlayerStatus(player, name, status));
        });
    }

    private void handlePlayerStatus(ServerPlayerEntity player, String name, BindingService.StatusResult status) {
        if (!status.reachable) {
            LOGGER.warn("Could not reach site API for player {}: {}", name, status.error);
            return;
        }

        if (!status.bound) {
            player.sendMessage(Text.literal("Your Minecraft account is not linked to a site account yet.")
                    .formatted(Formatting.GRAY));
            LOGGER.info("{} (unbound) joined.", name);
            return;
        }

        if ("frozen".equalsIgnoreCase(status.status)) {
            player.networkHandler.disconnect(Text.literal("Your account has been frozen. Contact support.")
                    .formatted(Formatting.RED));
            LOGGER.info("Kicked frozen player: {}", name);
            return;
        }

        player.sendMessage(Text.literal("Welcome back! Linked as " + status.role + ".").formatted(Formatting.GREEN));
        LOGGER.info("{} joined as {} (site user: {})", name, status.role, status.siteUser);
    }

    /** 异步绑定：提交 name + uuid + code，结果回到主线程通过 callback 返回 */
    public void bindAsync(MinecraftServer server, String name, String uuid, String code,
                          Consumer<BindingService.Result> callback) {
        BindingService service = this.bindingService;
        submitNetworkTask(() -> {
            BindingService.Result result = service.bind(name, uuid, code);
            executeOnServer(server, () -> callback.accept(result));
        });
    }

    private void executeOnServer(MinecraftServer server, Runnable task) {
        try {
            server.execute(task);
        } catch (RuntimeException e) {
            // 服务器正在关闭时任务会被拒绝，忽略即可
            LOGGER.debug("Server is no longer accepting tasks: {}", e.toString());
        }
    }

    /** 重新加载 config/ltismpp.json（供 /ltimc reload 使用） */
    public void reload() {
        ModConfig reloaded = ModConfig.load(configDir);
        this.config = reloaded;
        applyConfig();
        this.heartbeatTicks = 0;
        LOGGER.info("Configuration reloaded. API base: {}", reloaded.getApiBase());
        if (!activeServerName.equals(reloaded.getServerName())) {
            LOGGER.warn("serverName changed in config, but the running server keeps reporting as '{}' "
                    + "until restart to avoid leaving a stale online entry.", activeServerName);
        }
    }

    public ModConfig getModConfig() {
        return config;
    }

    public ApiClient getApiClient() {
        return apiClient;
    }
}
