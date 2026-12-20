package com.ltigamestudios.mcbind.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.ltigamestudios.mcbind.LTISMPPMod;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 模组配置，对应服务器目录下的 config/ltismpp.json。
 *
 * 首次启动会自动生成模板；修改后可用 /ltimc reload 热重载。
 */
public final class ModConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** 与网站 Worker 环境变量 MC_SERVER_TOKEN 一致的密钥 */
    public String serverToken = "";
    /** 网站 Worker 的 API 地址（不带末尾斜杠） */
    public String apiBase = "";
    /**
     * 服务器名称：必须与网站 Worker 的 MC_SERVER_PREVIEWS[].name 完全一致。
     * 用于 /api/mc/serveronline 的开服 / 关服状态上报，以及 /api/mc/heartbeat 的 server 字段。
     */
    public String serverName = "";
    /** 请求超时（毫秒） */
    public int timeoutMs = 8000;
    /** 在线心跳上报间隔（秒） */
    public int heartbeatSeconds = 120;

    private transient Path file;

    /** 读取配置；文件不存在或损坏时回退到默认值并写回模板 */
    public static ModConfig load(Path configDir) {
        Path file = configDir.resolve("ltismpp.json");
        ModConfig cfg = null;
        if (Files.isRegularFile(file)) {
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                cfg = GSON.fromJson(reader, ModConfig.class);
            } catch (Exception e) {
                LTISMPPMod.LOGGER.warn("Failed to read config {}: {}", file, e.toString());
            }
        }
        if (cfg == null) {
            cfg = new ModConfig();
            LTISMPPMod.LOGGER.info("Created default config at {}", file);
        }
        cfg.file = file;
        cfg.normalize();
        cfg.save();
        return cfg;
    }

    /** 写回配置文件 */
    public void save() {
        if (file == null) {
            return;
        }
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(this, writer);
            }
        } catch (IOException e) {
            LTISMPPMod.LOGGER.warn("Failed to write config {}: {}", file, e.toString());
        }
    }

    private void normalize() {
        if (serverToken == null) {
            serverToken = "";
        }
        serverToken = serverToken.trim();

        if (apiBase == null) {
            apiBase = "";
        }
        apiBase = apiBase.trim();
        // 去掉末尾斜杠，避免拼接出双斜杠
        while (apiBase.endsWith("/")) {
            apiBase = apiBase.substring(0, apiBase.length() - 1);
        }

        if (serverName == null) {
            serverName = "";
        }
        serverName = serverName.trim();

        if (timeoutMs < 1000) {
            timeoutMs = 8000;
        }
        if (heartbeatSeconds < 5) {
            heartbeatSeconds = 120;
        }
    }

    public String getServerToken() {
        return serverToken;
    }

    public String getApiBase() {
        return apiBase;
    }

    public String getServerName() {
        return serverName;
    }

    public int getTimeoutMs() {
        return timeoutMs;
    }

    public int getHeartbeatSeconds() {
        return heartbeatSeconds;
    }
}
