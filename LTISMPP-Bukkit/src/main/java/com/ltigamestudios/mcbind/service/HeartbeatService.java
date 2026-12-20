package com.ltigamestudios.mcbind.service;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.ltigamestudios.mcbind.config.PluginConfig;
import com.ltigamestudios.mcbind.web.ApiClient;

import java.util.List;

/**
 * 在线心跳上报。
 *
 * <p>定期把本服的服务器名称和在线玩家快照（名字 + UUID）POST 给 Worker 的
 * /api/mc/heartbeat；Worker 按 {@code server} 字段分别保存每台服务器的名单，
 * 供网站展示「该账号绑定的 MC 玩家是否在线、在哪个服务器」。
 * 本类不依赖 Bukkit，可在任意后台线程调用。</p>
 */
public final class HeartbeatService {

    private final ApiClient client;

    public HeartbeatService(ApiClient client) {
        this.client = client;
    }

    /** 在线玩家快照：先在服务器主线程收集，再交给后台线程上报。 */
    public record PlayerInfo(String name, String uuid) {
    }

    /**
     * 上报本服的在线玩家名单。
     *
     * @param serverName    这台服务器在网站上的名称（会写入请求体的 {@code server} 字段）
     * @param onlinePlayers 当前在线玩家快照（不可变或不会被调用方再修改）
     * @return true 表示上报成功（HTTP 2xx），false 表示失败或 serverName 无效（不会发请求）
     */
    public boolean report(String serverName, List<PlayerInfo> onlinePlayers) {
        String server = serverName == null ? "" : serverName.strip();
        if (!PluginConfig.isValidServerName(server)) {
            return false;
        }

        JsonArray players = new JsonArray();
        for (PlayerInfo player : onlinePlayers) {
            JsonObject entry = new JsonObject();
            entry.addProperty("name", player.name());
            entry.addProperty("uuid", player.uuid());
            players.add(entry);
        }

        JsonObject body = new JsonObject();
        body.addProperty("server", server);
        body.add("players", players);
        body.addProperty("count", players.size());
        body.addProperty("serverTime", System.currentTimeMillis());

        ApiClient.ApiResponse resp = client.post("/api/mc/heartbeat", body);
        return resp.ok();
    }
}
