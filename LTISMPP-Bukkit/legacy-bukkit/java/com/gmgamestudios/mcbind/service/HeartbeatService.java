package com.gmgamestudios.mcbind.service;

import com.gmgamestudios.mcbind.web.ApiClient;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.bukkit.entity.Player;

import java.util.Collection;

/**
 * 在线心跳上报。
 *
 * 定期收集当前在线玩家（名字 + UUID），POST 给 Worker 的 /api/mc/heartbeat，
 * 供网站展示「该账号绑定的 MC 玩家是否在线」。
 */
public final class HeartbeatService {

    private final ApiClient client;

    public HeartbeatService(ApiClient client) {
        this.client = client;
    }

    /**
     * 上报在线玩家名单。
     *
     * @param onlinePlayers 当前在线玩家集合
     * @return true 表示上报成功（HTTP 2xx），false 表示失败
     */
    public boolean report(Collection<? extends Player> onlinePlayers) {
        JsonArray players = new JsonArray();
        for (Player p : onlinePlayers) {
            JsonObject o = new JsonObject();
            o.addProperty("name", p.getName());
            o.addProperty("uuid", p.getUniqueId().toString());
            players.add(o);
        }

        JsonObject body = new JsonObject();
        body.add("players", players);
        body.addProperty("count", players.size());
        body.addProperty("serverTime", System.currentTimeMillis());

        ApiClient.ApiResponse resp = client.post("/api/mc/heartbeat", body);
        return resp.ok();
    }
}
