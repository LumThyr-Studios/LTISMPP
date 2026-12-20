package com.ltigamestudios.mcbind.service;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.ltigamestudios.mcbind.web.ApiClient;

import java.util.List;

/**
 * 在线心跳上报。
 *
 * 定期收集当前在线玩家（名字 + UUID），连同服务器名称一起 POST 给 Worker 的 /api/mc/heartbeat，
 * 供网站展示「该账号绑定的 MC 玩家是否在线，以及在哪台服务器上」。
 */
public final class HeartbeatService {

    private final ApiClient client;

    public HeartbeatService(ApiClient client) {
        this.client = client;
    }

    /** 在线玩家快照（先在服务器主线程收集，再交给后台线程上报） */
    public record PlayerInfo(String name, String uuid) {
    }

    /**
     * 上报在线玩家名单。
     *
     * @param serverName    服务器名称（与网站 Worker 的 MC_SERVER_PREVIEWS[].name 完全一致）
     * @param onlinePlayers 当前在线玩家快照
     * @return true 表示上报成功（HTTP 2xx），false 表示失败
     */
    public boolean report(String serverName, List<PlayerInfo> onlinePlayers) {
        JsonArray players = new JsonArray();
        for (PlayerInfo player : onlinePlayers) {
            JsonObject entry = new JsonObject();
            entry.addProperty("name", player.name());
            entry.addProperty("uuid", player.uuid());
            players.add(entry);
        }

        JsonObject body = new JsonObject();
        body.addProperty("server", serverName == null ? "" : serverName);
        body.add("players", players);
        body.addProperty("count", players.size());
        body.addProperty("serverTime", System.currentTimeMillis());

        ApiClient.ApiResponse resp = client.post("/api/mc/heartbeat", body);
        return resp.ok();
    }
}
