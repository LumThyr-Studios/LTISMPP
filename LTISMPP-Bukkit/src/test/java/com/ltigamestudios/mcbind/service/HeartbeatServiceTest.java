package com.ltigamestudios.mcbind.service;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.ltigamestudios.mcbind.config.PluginConfig;
import com.ltigamestudios.mcbind.support.TestApiServer;
import com.ltigamestudios.mcbind.web.ApiClient;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeartbeatServiceTest {

    private TestApiServer server;
    private HeartbeatService service;

    @BeforeEach
    void setUp() throws IOException {
        server = new TestApiServer();
        service = new HeartbeatService(new ApiClient(config(server.url())));
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    private static PluginConfig config(String apiBase) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("server-token", "heartbeat-token");
        yaml.set("api-base", apiBase);
        yaml.set("server-name", "主服务器");
        yaml.set("timeout-ms", 2000);
        yaml.set("heartbeat-seconds", 30);
        return PluginConfig.from(yaml);
    }

    @Test
    void reportPostsOnlinePlayerSnapshot() {
        long before = System.currentTimeMillis();
        server.enqueue(200, "{\"ok\":true}");

        boolean ok = service.report("主服务器", List.of(
                new HeartbeatService.PlayerInfo("Steve", "uuid-steve"),
                new HeartbeatService.PlayerInfo("Alex", "uuid-alex")));
        long after = System.currentTimeMillis();

        assertTrue(ok);

        TestApiServer.RecordedRequest request = server.takeRequest();
        assertNotNull(request);
        assertEquals("POST", request.method());
        assertEquals("/api/mc/heartbeat", request.path());
        assertEquals("heartbeat-token", request.header("X-Server-Token"));
        assertEquals("application/json", request.header("Content-Type"));
        assertEquals("application/json", request.header("Accept"));

        JsonObject body = JsonParser.parseString(request.body()).getAsJsonObject();
        assertEquals(4, body.size());
        assertEquals("主服务器", body.get("server").getAsString());
        JsonArray players = body.getAsJsonArray("players");
        assertNotNull(players);
        assertEquals(2, players.size());
        JsonObject first = players.get(0).getAsJsonObject();
        assertEquals(2, first.size());
        assertEquals("Steve", first.get("name").getAsString());
        assertEquals("uuid-steve", first.get("uuid").getAsString());
        JsonObject second = players.get(1).getAsJsonObject();
        assertEquals("Alex", second.get("name").getAsString());
        assertEquals("uuid-alex", second.get("uuid").getAsString());
        assertEquals(2, body.get("count").getAsInt());
        long reportedTime = body.get("serverTime").getAsLong();
        assertTrue(reportedTime >= before && reportedTime <= after, "serverTime should be current epoch millis");
    }

    @Test
    void reportWithNoPlayersSendsEmptyArrayAndZeroCount() {
        server.enqueue(200, "{\"ok\":true}");

        boolean ok = service.report("主服务器", List.of());

        assertTrue(ok);
        TestApiServer.RecordedRequest request = server.takeRequest();
        assertNotNull(request);
        JsonObject body = JsonParser.parseString(request.body()).getAsJsonObject();
        JsonArray players = body.getAsJsonArray("players");
        assertNotNull(players);
        assertTrue(players.isEmpty());
        assertEquals(0, body.get("count").getAsInt());
        assertEquals("主服务器", body.get("server").getAsString());
        assertEquals(4, body.size());
    }

    @Test
    void reportReturnsFalseOnHttpError() {
        server.enqueue(500, "{\"error\":\"boom\"}");

        boolean ok = service.report("主服务器", List.of(
                new HeartbeatService.PlayerInfo("Steve", "uuid-steve")));

        assertFalse(ok);
    }

    @Test
    void reportReturnsFalseWithoutSendingWhenApiBaseMissing() {
        HeartbeatService unconfigured = new HeartbeatService(new ApiClient(config("")));

        boolean ok = unconfigured.report("主服务器", List.of(
                new HeartbeatService.PlayerInfo("Steve", "uuid-steve")));

        assertFalse(ok);
        assertNull(server.takeRequest());
    }

    @Test
    void reportSendsTrimmedChineseServerName() {
        server.enqueue(200, "{\"ok\":true}");

        boolean ok = service.report("  测试副服  ", List.of(
                new HeartbeatService.PlayerInfo("Steve", "uuid-steve")));

        assertTrue(ok);
        TestApiServer.RecordedRequest request = server.takeRequest();
        assertNotNull(request);
        JsonObject body = JsonParser.parseString(request.body()).getAsJsonObject();
        assertEquals("测试副服", body.get("server").getAsString());
    }

    @Test
    void reportRejectsInvalidServerNameWithoutSendingRequest() {
        assertFalse(service.report("", List.of()));
        assertFalse(service.report("   ", List.of()));
        assertFalse(service.report("x".repeat(65), List.of()));
        assertFalse(service.report("bad\nname", List.of()));
        assertFalse(service.report(null, List.of()));
        assertNull(server.takeRequest());
    }
}
