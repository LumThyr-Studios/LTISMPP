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
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * LTI Game Studios SMP 模组（Forge 服务端）。
 *
 * 职责：
 *   加载 config/ltismpp.json、初始化 HTTP 客户端
 *   注册 /bind、/ltimc 命令
 *   监听玩家进服/下线（事件驱动在线状态同步 + 绑定状态校验）
 *   开服上报 online、关服前上报 offline（/api/mc/serveronline）
 *   启动定时心跳上报（兜底纠正）
 */
@Mod(LTISMPPMod.MOD_ID)
public final class LTISMPPMod {

    public static final String MOD_ID = "ltismpp";
    public static final Logger LOGGER = LogManager.getLogger("LTISMPP");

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

    private final Path configDir;
    private volatile ModConfig config;
    private volatile ApiClient apiClient;
    private volatile BindingService bindingService;
    private volatile HeartbeatService heartbeatService;
    private volatile ServerStatusService serverStatusService;

    private int heartbeatTicks;
    private int heartbeatIntervalTicks = 20 * 120;

    /** 关服上报标记：初始为 true（未开服时 ServerStopping 不会再上报），开服后复位为 false */
    private final AtomicBoolean offlineReported = new AtomicBoolean(true);
    /** 服务器进入关闭流程后，不再排队任何在线心跳 / 下线同步任务 */
    private volatile boolean stopping;

    /**
     * 下线触发的在线同步任务。
     * Forge 的 PlayerLoggedOutEvent 在玩家被移出在线列表之前触发，
     * 所以要延迟到下一 tick 开始再收集在线名单并上报。
     */
    private final Queue<String> pendingQuitSyncs = new ConcurrentLinkedQueue<>();

    public LTISMPPMod() {
        this.configDir = FMLPaths.CONFIGDIR.get();
        this.config = ModConfig.load(configDir);
        applyConfig();

        printBanner();

        // 命令注册、服务器启动、服务器 tick 心跳（Forge 事件总线）
        MinecraftForge.EVENT_BUS.register(this);

        // 玩家进服/下线回调（Forge 事件总线）
        JoinListener.register(this);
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

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        BindCommand.register(event.getDispatcher(), this);
        ReloadCommand.register(event.getDispatcher(), this);
    }

    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent event) {
        this.stopping = false;
        this.offlineReported.set(false);
        LOGGER.info("LTI Game Studios SMP mod enabled. API base: {}", config.getApiBase());
        LOGGER.info("Reporting server name: {}", config.getServerName());

        // 顺序很重要：Worker 收到 serveronline 会清空该服务器的旧在线名单，
        // 所以必须先上报 online，再让 startup 心跳写入当前在线玩家。
        // 两者都在同一个单线程 worker 中按 FIFO 执行。
        reportServerOnline();
        syncOnlineStatus(event.getServer(), "startup");
    }

    /**
     * 关服前上报 offline。
     *
     * 所有 HTTP 请求都在单线程 worker 中串行执行，所以 offline 排在已提交的
     * 心跳 / 同步任务之后，不会出现离线后又被补发心跳的情况。
     * 关服流程会等待这次上报完成（有超时上限），避免进程立刻退出导致 offline 丢失。
     */
    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        this.stopping = true;
        if (!offlineReported.compareAndSet(false, true)) {
            return;
        }
        reportServerOfflineBlocking();
    }

    /** 开服上报 online（异步，排在 worker 队列中，先于 startup 心跳执行） */
    private void reportServerOnline() {
        String serverName = config.getServerName();
        if (serverName.isEmpty()) {
            LOGGER.warn("serverName is not configured in config/ltismpp.json; skipping server online report.");
            return;
        }
        ServerStatusService service = this.serverStatusService;
        worker.execute(() -> {
            ApiClient.ApiResponse resp = service.report(serverName, ServerStatusService.STATUS_ONLINE);
            if (resp.ok()) {
                LOGGER.info("Server online reported [{}].", serverName);
            } else {
                LOGGER.warn("Server online report [{}] failed: {}", serverName, resp.errorMessage());
            }
        });
    }

    /** 关服前上报 offline（在 worker 中执行，并等待完成后再让服务器继续关闭） */
    private void reportServerOfflineBlocking() {
        String serverName = config.getServerName();
        if (serverName.isEmpty()) {
            LOGGER.warn("serverName is not configured in config/ltismpp.json; skipping server offline report.");
            return;
        }
        ServerStatusService service = this.serverStatusService;
        Future<?> future = worker.submit(() -> {
            ApiClient.ApiResponse resp = service.report(serverName, ServerStatusService.STATUS_OFFLINE);
            if (resp.ok()) {
                LOGGER.info("Server offline reported [{}].", serverName);
            } else {
                LOGGER.warn("Server offline report [{}] failed: {}", serverName, resp.errorMessage());
            }
        });

        // 给排在前面的心跳 / 同步任务和 offline 请求本身留出足够时间，同时避免关服无限卡住
        long waitMs = Math.max(10_000L, (long) config.getTimeoutMs() * 4L + 2_000L);
        try {
            future.get(waitMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            LOGGER.warn("Timed out after {} ms waiting for server offline report [{}].", waitMs, serverName);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOGGER.warn("Interrupted while waiting for server offline report [{}].", serverName);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            LOGGER.warn("Server offline report [{}] failed: {}", serverName, cause.toString());
        }
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            // 处理上一 tick 排队的下线同步（此时玩家已被移出在线列表）
            String trigger;
            while ((trigger = pendingQuitSyncs.poll()) != null) {
                syncOnlineStatus(event.getServer(), trigger);
            }
            return;
        }

        if (++heartbeatTicks < heartbeatIntervalTicks) {
            return;
        }
        heartbeatTicks = 0;
        syncOnlineStatus(event.getServer(), "heartbeat");
    }

    /** 玩家下线：排到下一 tick 开始再做在线名单快照上报 */
    public void queueQuitSync(String trigger) {
        pendingQuitSyncs.add(trigger);
    }

    /**
     * 从主线程收集在线名单，然后在后台线程上报。
     *
     * @param trigger 触发来源标识，用于控制台日志区分（如 join:Steve、quit:Steve）
     */
    public void syncOnlineStatus(MinecraftServer server, String trigger) {
        if (stopping) {
            return;
        }
        List<PlayerInfo> snapshot = new ArrayList<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            snapshot.add(new PlayerInfo(player.getGameProfile().getName(), player.getUUID().toString()));
        }
        int count = snapshot.size();
        HeartbeatService service = this.heartbeatService;
        String serverName = this.config.getServerName();
        worker.execute(() -> {
            boolean ok = service.report(serverName, snapshot);
            if (ok) {
                LOGGER.info("Online sync [{}]: {} online player(s) reported.", trigger, count);
            } else {
                LOGGER.warn("Online sync [{}] failed.", trigger);
            }
        });
    }

    /** 异步查询绑定状态，回到主线程执行封禁/欢迎逻辑 */
    public void checkPlayerAsync(MinecraftServer server, ServerPlayer player) {
        String name = player.getGameProfile().getName();
        String uuid = player.getUUID().toString();
        BindingService service = this.bindingService;
        worker.execute(() -> {
            BindingService.StatusResult status = service.status(name, uuid);
            executeOnServer(server, () -> handlePlayerStatus(player, name, status));
        });
    }

    private void handlePlayerStatus(ServerPlayer player, String name, BindingService.StatusResult status) {
        if (!status.reachable) {
            LOGGER.warn("Could not reach site API for player {}: {}", name, status.error);
            return;
        }

        if (!status.bound) {
            player.sendSystemMessage(Component.literal("Your Minecraft account is not linked to a site account yet.")
                    .withStyle(ChatFormatting.GRAY));
            LOGGER.info("{} (unbound) joined.", name);
            return;
        }

        if ("frozen".equalsIgnoreCase(status.status)) {
            player.connection.disconnect(Component.literal("Your account has been frozen. Contact support.")
                    .withStyle(ChatFormatting.RED));
            LOGGER.info("Kicked frozen player: {}", name);
            return;
        }

        player.sendSystemMessage(Component.literal("Welcome back! Linked as " + status.role + ".")
                .withStyle(ChatFormatting.GREEN));
        LOGGER.info("{} joined as {} (site user: {})", name, status.role, status.siteUser);
    }

    /** 异步绑定：提交 name + uuid + code，结果回到主线程通过 callback 返回 */
    public void bindAsync(MinecraftServer server, String name, String uuid, String code,
                          Consumer<BindingService.Result> callback) {
        BindingService service = this.bindingService;
        worker.execute(() -> {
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
        LOGGER.info("Configuration reloaded. API base: {}, server name: {}",
                reloaded.getApiBase(), reloaded.getServerName());
    }

    public ModConfig getModConfig() {
        return config;
    }

    public ApiClient getApiClient() {
        return apiClient;
    }
}
