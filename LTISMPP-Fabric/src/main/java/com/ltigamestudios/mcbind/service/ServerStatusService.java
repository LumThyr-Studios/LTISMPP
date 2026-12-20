package com.ltigamestudios.mcbind.service;

import com.google.gson.JsonObject;
import com.ltigamestudios.mcbind.web.ApiClient;

/**
 * 服务器上线 / 离线上报，对应 Worker 的 POST /api/mc/serveronline。
 *
 * <p>Worker 收到后更新网站服务器预览卡片的在线状态，并清空该服务器名下的旧在线玩家名单。
 * {@code server} 必须与 Worker 的 {@code MC_SERVER_PREVIEWS[].name} 完全一致。</p>
 */
public final class ServerStatusService {

    public static final String STATUS_ONLINE = "online";
    public static final String STATUS_OFFLINE = "offline";

    private final ApiClient client;

    public ServerStatusService(ApiClient client) {
        this.client = client;
    }

    /** 服务器启动完成：上报 status=online。 */
    public ApiClient.ApiResponse reportOnline(String serverName) {
        return report(serverName, STATUS_ONLINE);
    }

    /** 服务器关闭前：上报 status=offline。 */
    public ApiClient.ApiResponse reportOffline(String serverName) {
        return report(serverName, STATUS_OFFLINE);
    }

    private ApiClient.ApiResponse report(String serverName, String status) {
        JsonObject body = new JsonObject();
        body.addProperty("server", serverName);
        body.addProperty("status", status);
        return client.post("/api/mc/serveronline", body);
    }
}
