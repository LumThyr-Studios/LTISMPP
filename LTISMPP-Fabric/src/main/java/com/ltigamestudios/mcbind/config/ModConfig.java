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

    /** HTTP 请求超时默认值（毫秒）。 */
    public static final int DEFAULT_TIMEOUT_MS = 8000;
    /** 在线心跳上报间隔默认值（秒）。 */
    public static final int DEFAULT_HEARTBEAT_SECONDS = 120;
    /** 小于该值的超时配置会回退为默认值。 */
    public static final int MIN_TIMEOUT_MS = 1000;
    /** 小于该值的心跳间隔会回退为默认值。 */
    public static final int MIN_HEARTBEAT_SECONDS = 5;
    /** Worker 接受的服务器名称最大长度（UTF-16 码元数，与网站校验一致）。 */
    public static final int MAX_SERVER_NAME_LENGTH = 64;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** 与网站 Worker 环境变量 MC_SERVER_TOKEN 一致的密钥 */
    public String serverToken = "";
    /**
     * 本服务器在网站 Worker 的 MC_SERVER_PREVIEWS[].name 中配置的名称。
     * 留空时不发送上线/下线状态，心跳沿用不带 server 的旧格式。
     */
    public String serverName = "";
    /** 网站 Worker 的 API 地址（不带末尾斜杠） */
    public String apiBase = "";
    /** 请求超时（毫秒） */
    public int timeoutMs = DEFAULT_TIMEOUT_MS;
    /** 在线心跳上报间隔（秒） */
    public int heartbeatSeconds = DEFAULT_HEARTBEAT_SECONDS;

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

        if (serverName == null) {
            serverName = "";
        }
        serverName = serverName.trim();
        if (!serverName.isEmpty() && !isValidServerName(serverName)) {
            LTISMPPMod.LOGGER.warn(
                    "Invalid serverName (must be 1-{} characters without control characters); ignoring it.",
                    MAX_SERVER_NAME_LENGTH);
            serverName = "";
        }

        if (apiBase == null) {
            apiBase = "";
        }
        apiBase = apiBase.trim();
        // 去掉末尾斜杠，避免拼接出双斜杠
        while (apiBase.endsWith("/")) {
            apiBase = apiBase.substring(0, apiBase.length() - 1);
        }

        if (timeoutMs < MIN_TIMEOUT_MS) {
            timeoutMs = DEFAULT_TIMEOUT_MS;
        }
        if (heartbeatSeconds < MIN_HEARTBEAT_SECONDS) {
            heartbeatSeconds = DEFAULT_HEARTBEAT_SECONDS;
        }
    }

    public String getServerToken() {
        return serverToken;
    }

    public String getServerName() {
        return serverName;
    }

    public String getApiBase() {
        return apiBase;
    }

    public int getTimeoutMs() {
        return timeoutMs;
    }

    public int getHeartbeatSeconds() {
        return heartbeatSeconds;
    }

    /** 与 Worker 的 isValidMcServerName 保持相同规则：非空、最多 64 个 UTF-16 码元、不含控制字符。 */
    public static boolean isValidServerName(String name) {
        if (name == null || name.isEmpty() || name.length() > MAX_SERVER_NAME_LENGTH) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            if (ch <= 0x1F || ch == 0x7F) {
                return false;
            }
        }
        return true;
    }
}
