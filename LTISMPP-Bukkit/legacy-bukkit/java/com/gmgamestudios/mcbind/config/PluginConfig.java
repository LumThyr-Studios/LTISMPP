package com.gmgamestudios.mcbind.config;

import com.gmgamestudios.mcbind.GMSSMPPPlugin;
import org.bukkit.configuration.file.FileConfiguration;

/**
 * 封装插件配置读取。
 */
public final class PluginConfig {

    private final GMSSMPPPlugin plugin;

    public PluginConfig(GMSSMPPPlugin plugin) {
        this.plugin = plugin;
    }

    private FileConfiguration cfg() {
        return plugin.getConfig();
    }

    public String getServerToken() {
        return cfg().getString("server-token", "");
    }

    public String getApiBase() {
        String base = cfg().getString("api-base", "");
        // 去掉末尾斜杠，避免拼接出双斜杠
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base;
    }

    public int getTimeoutMs() {
        return cfg().getInt("timeout-ms", 8000);
    }

    public int getHeartbeatSeconds() {
        return cfg().getInt("heartbeat-seconds", 120);
    }
}