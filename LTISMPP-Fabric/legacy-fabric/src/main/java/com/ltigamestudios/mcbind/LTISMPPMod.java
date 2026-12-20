package com.ltigamestudios.mcbind;

import com.ltigamestudios.mcbind.command.BindCommand;
import com.ltigamestudios.mcbind.command.ReloadCommand;
import com.ltigamestudios.mcbind.config.ModConfig;
import com.ltigamestudios.mcbind.listener.JoinListener;
import com.ltigamestudios.mcbind.service.BindingService;
import com.ltigamestudios.mcbind.service.HeartbeatService;
import com.ltigamestudios.mcbind.service.HeartbeatService.PlayerInfo;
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
import java.util.function.Consumer;

/**
 * LTI Game Studios SMP 模组（服务端）。
 *
 * 职责：
 *   加载 config/ltismpp.json、初始化 HTTP 客户端
 *   注册 /bind、/ltimc 命令
 *   注册进服/下线回调（事件驱动在线状态同步 + 绑定状态校验）
 *   启动定时心跳上报（兜底纠正）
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

    private Path configDir;
    private volatile ModConfig config;
    private volatile ApiClient apiClient;
    private volatile BindingService bindingService;
    private volatile HeartbeatService heartbeatService;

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

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            LOGGER.info("LTI Game Studios SMP mod enabled. API base: {}", config.getApiBase());
            syncOnlineStatus(server, "startup");
        });

        ServerTickEvents.END_SERVER_TICK.register(this::onServerTick);
    }

    /** 用当前配置重建 HTTP 客户端与业务对象 */
    private void applyConfig() {
        ApiClient client = new ApiClient(config);
        this.apiClient = client;
        this.bindingService = new BindingService(client);
        this.heartbeatService = new HeartbeatService(client);
        this.heartbeatIntervalTicks = Math.max(5, config.getHeartbeatSeconds()) * 20;
    }

    private void printBanner() {
        for (String line : BANNER) {
            LOGGER.info(line);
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
        List<PlayerInfo> snapshot = new ArrayList<>();
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            snapshot.add(new PlayerInfo(player.getGameProfile().getName(), player.getUuid().toString()));
        }
        int count = snapshot.size();
        HeartbeatService service = this.heartbeatService;
        worker.execute(() -> {
            boolean ok = service.report(snapshot);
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
        worker.execute(() -> {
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
        LOGGER.info("Configuration reloaded. API base: {}", reloaded.getApiBase());
    }

    public ModConfig getModConfig() {
        return config;
    }

    public ApiClient getApiClient() {
        return apiClient;
    }
}
