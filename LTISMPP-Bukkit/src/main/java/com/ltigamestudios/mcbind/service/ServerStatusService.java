package com.ltigamestudios.mcbind.service;

import com.google.gson.JsonObject;
import com.ltigamestudios.mcbind.config.PluginConfig;
import com.ltigamestudios.mcbind.web.ApiClient;

/**
 * 服务器上线 / 离线状态上报。
 *
 * <p>插件在服务器启动（onEnable）时向 Worker 的 {@code /api/mc/serveronline}
 * POST {@code {"server":"<server-name>","status":"online"}}，在关闭（onDisable）时
 * 上报 {@code "status":"offline"}。Worker 收到后会更新这台服务器的状态，
 * 并顺带清掉该服务器的旧在线玩家名单。</p>
 *
 * <p>本类不依赖 Bukkit，可在任意线程调用。</p>
 */
public final class ServerStatusService {

    public static final String ENDPOINT = "/api/mc/serveronline";
    public static final String STATUS_ONLINE = "online";
    public static final String STATUS_OFFLINE = "offline";

    private final ApiClient client;

    public ServerStatusService(ApiClient client) {
        this.client = client;
    }

    /** 上报服务器已上线。 */
    public Result reportOnline(String serverName) {
        return report(serverName, STATUS_ONLINE);
    }

    /** 上报服务器已离线。 */
    public Result reportOffline(String serverName) {
        return report(serverName, STATUS_OFFLINE);
    }

    /**
     * 上报服务器状态。
     *
     * @param serverName 服务器名称（会 trim，之后写入请求体的 {@code server} 字段）
     * @param status     只能是 {@code "online"} 或 {@code "offline"}（小写）
     * @return 上报结果；参数不合法时直接失败、不发送请求
     */
    public Result report(String serverName, String status) {
        if (!STATUS_ONLINE.equals(status) && !STATUS_OFFLINE.equals(status)) {
            return Result.failure("status must be \"online\" or \"offline\".");
        }
        String server = serverName == null ? "" : serverName.strip();
        if (!PluginConfig.isValidServerName(server)) {
            return Result.failure("Invalid server name.");
        }

        JsonObject body = new JsonObject();
        body.addProperty("server", server);
        body.addProperty("status", status);

        ApiClient.ApiResponse resp = client.post(ENDPOINT, body);
        if (resp.ok()) {
            return Result.success();
        }
        return Result.failure(resp.errorMessage());
    }

    /** 上线 / 离线上报结果。 */
    public static final class Result {
        public final boolean success;
        public final String error;

        private Result(boolean success, String error) {
            this.success = success;
            this.error = error;
        }

        public static Result success() {
            return new Result(true, null);
        }

        public static Result failure(String error) {
            return new Result(false, error);
        }
    }
}
