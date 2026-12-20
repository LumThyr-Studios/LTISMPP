package com.ltigamestudios.mcbind.service;

import com.google.gson.JsonObject;
import com.ltigamestudios.mcbind.web.ApiClient;

/**
 * 服务器上线 / 离线上报。
 *
 * 服务器每次启动时向 Worker 上报 online，关闭前上报 offline。
 * 地址：POST /api/mc/serveronline
 * 请求体：{ "server": "服务器名称", "status": "online" | "offline" }
 *
 * Worker 收到上报后会同时清空该服务器的旧在线玩家名单。
 */
public final class ServerStatusService {

    public static final String STATUS_ONLINE = "online";
    public static final String STATUS_OFFLINE = "offline";
    public static final String PATH = "/api/mc/serveronline";

    private final ApiClient client;

    public ServerStatusService(ApiClient client) {
        this.client = client;
    }

    /**
     * 上报本服务器的上线 / 离线状态。
     *
     * @param server 服务器名称（与网站 Worker 的 MC_SERVER_PREVIEWS[].name 完全一致）
     * @param status {@link #STATUS_ONLINE} 或 {@link #STATUS_OFFLINE}（必须小写）
     * @return HTTP 响应；调用方用 {@code ok()} / {@code errorMessage()} 判断结果并记录日志
     */
    public ApiClient.ApiResponse report(String server, String status) {
        JsonObject body = new JsonObject();
        body.addProperty("server", server);
        body.addProperty("status", status);
        return client.post(PATH, body);
    }
}
