package com.ltigamestudios.mcbind.config;

import org.bukkit.configuration.ConfigurationSection;

/**
 * 插件配置的快照，对应 plugins/LTISMPP/config.yml。
 *
 * <p>首次启动由 {@code saveDefaultConfig()} 生成模板；修改后可用
 * {@code /ltimc reload} 热重载。{@code server-name} 是这台服务器在网站上的名称，
 * 会作为 {@code server} 字段随上线 / 离线通知和心跳一起上报。</p>
 */
public final class PluginConfig {

    /** 服务器名称的默认值，必须与网站 worker.js 中 MC_SERVER_PREVIEWS[].name 一致。 */
    public static final String DEFAULT_SERVER_NAME = "";
    /** 网站 Worker 接受的服务器名称最大长度（Java / JavaScript 字符串 length）。 */
    public static final int MAX_SERVER_NAME_LENGTH = 64;
    /** HTTP 请求超时默认值（毫秒）。 */
    public static final int DEFAULT_TIMEOUT_MS = 8000;
    /** 在线心跳上报间隔默认值（秒）。 */
    public static final int DEFAULT_HEARTBEAT_SECONDS = 120;
    /** 小于该值的超时配置会被视为无效并回退默认值。 */
    public static final int MIN_TIMEOUT_MS = 1000;
    /** 小于该值的心跳间隔会被视为无效并回退默认值。 */
    public static final int MIN_HEARTBEAT_SECONDS = 5;

    private final String serverToken;
    private final String apiBase;
    private final String serverName;
    private final int timeoutMs;
    private final int heartbeatSeconds;

    private PluginConfig(String serverToken, String apiBase, String serverName,
                         int timeoutMs, int heartbeatSeconds) {
        this.serverToken = serverToken;
        this.apiBase = apiBase;
        this.serverName = serverName;
        this.timeoutMs = timeoutMs;
        this.heartbeatSeconds = heartbeatSeconds;
    }

    /**
     * 从 Bukkit 的配置节读取并规范化配置。
     * 缺失的键使用默认值，非法值回退到默认值，永不为 {@code null}。
     */
    public static PluginConfig from(ConfigurationSection cfg) {
        String token = normalizeToken(cfg.getString("server-token", ""));
        String base = normalizeApiBase(cfg.getString("api-base", ""));
        String serverName = normalizeServerName(cfg.getString("server-name", DEFAULT_SERVER_NAME));
        int timeout = normalizeTimeout(cfg.getInt("timeout-ms", DEFAULT_TIMEOUT_MS));
        int heartbeat = normalizeHeartbeat(cfg.getInt("heartbeat-seconds", DEFAULT_HEARTBEAT_SECONDS));
        return new PluginConfig(token, base, serverName, timeout, heartbeat);
    }

    private static String normalizeToken(String raw) {
        return raw == null ? "" : raw.trim();
    }

    private static String normalizeApiBase(String raw) {
        if (raw == null) {
            return "";
        }
        String base = raw.trim();
        // 去掉末尾斜杠，避免拼接出双斜杠
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base;
    }

    private static String normalizeServerName(String raw) {
        // 键缺失时（例如从 1.0.0 升级上来的旧 config.yml）回退到默认名；
        // 显式写空字符串则保留为空，由 isValidServerName 判定为无效并提示管理员修正。
        return raw == null ? DEFAULT_SERVER_NAME : raw.strip();
    }

    /**
     * 与网站 Worker 的 isValidMcServerName 规则一致：
     * 去除首尾空白后长度为 1–64，且不含 U+0000–U+001F、U+007F 控制字符。
     */
    public static boolean isValidServerName(String name) {
        if (name == null) {
            return false;
        }
        String candidate = name.strip();
        int length = candidate.length();
        if (length < 1 || length > MAX_SERVER_NAME_LENGTH) {
            return false;
        }
        for (int i = 0; i < length; i++) {
            char c = candidate.charAt(i);
            if (c <= 0x1F || c == 0x7F) {
                return false;
            }
        }
        return true;
    }

    private static int normalizeTimeout(int value) {
        return value < MIN_TIMEOUT_MS ? DEFAULT_TIMEOUT_MS : value;
    }

    private static int normalizeHeartbeat(int value) {
        return value < MIN_HEARTBEAT_SECONDS ? DEFAULT_HEARTBEAT_SECONDS : value;
    }

    /** 与网站 Worker 环境变量 MC_SERVER_TOKEN 一致的密钥。 */
    public String getServerToken() {
        return serverToken;
    }

    /** 网站 Worker 的 API 地址，已去掉末尾斜杠；未配置时为空字符串。 */
    public String getApiBase() {
        return apiBase;
    }

    /** 这台服务器在网站上的名称（已 trim），会作为 API 的 server 字段上报。 */
    public String getServerName() {
        return serverName;
    }

    /** 当前 server-name 是否符合网站 Worker 的校验规则。 */
    public boolean hasValidServerName() {
        return isValidServerName(serverName);
    }

    /** HTTP 请求超时（毫秒），保证不小于 {@link #MIN_TIMEOUT_MS}。 */
    public int getTimeoutMs() {
        return timeoutMs;
    }

    /** 在线心跳上报间隔（秒），保证不小于 {@link #MIN_HEARTBEAT_SECONDS}。 */
    public int getHeartbeatSeconds() {
        return heartbeatSeconds;
    }
}
