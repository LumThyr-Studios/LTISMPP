package com.gmgamestudios.mcbind;

import com.gmgamestudios.mcbind.command.BindCommand;
import com.gmgamestudios.mcbind.command.ReloadCommand;
import com.gmgamestudios.mcbind.config.PluginConfig;
import com.gmgamestudios.mcbind.listener.JoinListener;
import com.gmgamestudios.mcbind.service.HeartbeatService;
import com.gmgamestudios.mcbind.web.ApiClient;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

/**
 * GM Game Studios SMP Plugin。
 *
 * 职责：
 *   加载配置、初始化 HTTP 客户端
 *   注册 /bind、/gmmc 命令
 *   注册进服/下线监听器（事件驱动在线状态同步 + 绑定状态校验）
 *   启动定时心跳上报（兜底纠正）
 */
public final class GMSSMPPPlugin extends JavaPlugin {

    private static final String[] BANNER = {
        "§4==============================================",
        "§b ████  █   █ ████  ████  █   █ ████  ████",
        "§a█      ██ ██ █     █     ██ ██ █   █ █   █",
        "§c█ ███  █ █ █ ████  ████  █ █ █ ████  ████",
        "§d█   █  █   █     █     █ █   █ █     █",
        "§e ████  █   █ ████  ████  █   █ █     █",
        "§9=============================================="
    };

    private PluginConfig config;
    private ApiClient apiClient;
    private HeartbeatService heartbeatService;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        this.config = new PluginConfig(this);
        this.apiClient = new ApiClient(this.config);
        this.heartbeatService = new HeartbeatService(this.apiClient);

        printBanner();

        registerCommand("bind", new BindCommand(this));
        registerCommand("gmmc", new ReloadCommand(this));

        getServer().getPluginManager().registerEvents(new JoinListener(this), this);

        startHeartbeat();

        getLogger().info("GM Game Studios SMP Plugin enabled. API base: " + config.getApiBase());
    }

    /** 分行打印启动横幅 */
    private void printBanner() {
        for (String line : BANNER) {
            getLogger().info(line);
        }
    }

    /** 启动定时心跳：每隔 heartbeat-seconds 秒上报一次在线名单（兜底纠正） */
    private void startHeartbeat() {
        long intervalTicks = Math.max(20L, config.getHeartbeatSeconds() * 20L);
        new BukkitRunnable() {
            @Override
            public void run() {
                doReportOnline("heartbeat");
            }
        }.runTaskTimerAsynchronously(this, 20L, intervalTicks);
    }

    /**
     * 从主线程安全地触发一次在线上报（内部异步执行）。
     * 供 JoinListener 在玩家加入/下线事件里调用，实现事件驱动的即时同步。
     *
     * @param trigger 触发来源标识，用于控制台日志区分（如 join:Steve、quit:Steve）
     */
    public void syncOnlineStatus(String trigger) {
        getServer().getScheduler().runTaskAsynchronously(this, () -> doReportOnline(trigger));
    }

    /** 实际执行上报（需在异步线程调用），并在控制台打印提示 */
    private void doReportOnline(String trigger) {
        int count = getServer().getOnlinePlayers().size();
        boolean ok = heartbeatService.report(getServer().getOnlinePlayers());
        if (ok) {
            getLogger().info("Online sync [" + trigger + "]: " + count + " online player(s) reported.");
        } else {
            getLogger().warning("Online sync [" + trigger + "] failed.");
        }
    }

    /**
     * 安全注册命令：getCommand 可能返回 null（当 plugin.yml 未声明该命令时），
     * 这里显式判空，避免 NPE 并给出可读日志。
     */
    private void registerCommand(String name, org.bukkit.command.CommandExecutor executor) {
        PluginCommand cmd = getCommand(name);
        if (cmd == null) {
            getLogger().severe("Command '" + name + "' is not declared in plugin.yml — skipping registration.");
            return;
        }
        cmd.setExecutor(executor);
    }

    @Override
    public void onDisable() {
        getLogger().info("GM Game Studios SMP Plugin disabled.");
    }

    /** 重新加载配置（供 /gmmc reload 使用） */
    public void reload() {
        reloadConfig();
        this.config = new PluginConfig(this);
        this.apiClient = new ApiClient(this.config);
        this.heartbeatService = new HeartbeatService(this.apiClient);
        getLogger().info("Configuration reloaded.");
    }

    public PluginConfig getPluginConfig() {
        return config;
    }

    public ApiClient getApiClient() {
        return apiClient;
    }
}
