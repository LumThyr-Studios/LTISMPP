package com.ltigamestudios.mcbind.service;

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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerStatusServiceTest {

    private TestApiServer server;
    private ServerStatusService service;

    @BeforeEach
    void setUp() throws IOException {
        server = new TestApiServer();
        service = new ServerStatusService(new ApiClient(config(server.url())));
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    private static PluginConfig config(String apiBase) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("server-token", "status-token");
        yaml.set("api-base", apiBase);
        yaml.set("server-name", "主服务器");
        yaml.set("timeout-ms", 2000);
        yaml.set("heartbeat-seconds", 30);
        return PluginConfig.from(yaml);
    }

    @Test
    void reportOnlinePostsServerAndOnlineStatus() {
        server.enqueue(200, "{\"ok\":true,\"server\":\"主服务器\",\"status\":\"online\",\"updatedAt\":1766000000000}");

        ServerStatusService.Result result = service.reportOnline("主服务器");

        assertTrue(result.success);
        assertNull(result.error);

        TestApiServer.RecordedRequest request = server.takeRequest();
        assertNotNull(request);
        assertEquals("POST", request.method());
        assertEquals("/api/mc/serveronline", request.path());
        assertEquals("status-token", request.header("X-Server-Token"));
        assertEquals("application/json", request.header("Accept"));
        assertEquals("application/json", request.header("Content-Type"));
        assertEquals("{\"server\":\"主服务器\",\"status\":\"online\"}", request.body());

        JsonObject body = JsonParser.parseString(request.body()).getAsJsonObject();
        assertEquals(2, body.size());
        assertEquals("主服务器", body.get("server").getAsString());
        assertEquals("online", body.get("status").getAsString());
    }

    @Test
    void reportOfflineTrimsChineseNameAndSendsOfflineStatus() {
        server.enqueue(200, "{\"ok\":true,\"server\":\"测试副服\",\"status\":\"offline\"}");

        ServerStatusService.Result result = service.reportOffline("  测试副服  ");

        assertTrue(result.success);
        assertNull(result.error);
        TestApiServer.RecordedRequest request = server.takeRequest();
        assertNotNull(request);
        assertEquals("/api/mc/serveronline", request.path());
        assertEquals("{\"server\":\"测试副服\",\"status\":\"offline\"}", request.body());
    }

    @Test
    void reportFailureReturnsWorkerError() {
        server.enqueue(403, "{\"error\":\"Forbidden.\"}");

        ServerStatusService.Result result = service.reportOnline("主服务器");

        assertFalse(result.success);
        assertEquals("Forbidden.", result.error);
        assertNotNull(server.takeRequest());
    }

    @Test
    void invalidStatusOrServerNameIsRejectedWithoutSendingRequest() {
        ServerStatusService.Result badStatus = service.report("主服务器", "running");
        assertFalse(badStatus.success);
        assertTrue(badStatus.error.contains("online"));
        assertTrue(badStatus.error.contains("offline"));

        ServerStatusService.Result upperCase = service.report("主服务器", "ONLINE");
        assertFalse(upperCase.success);

        ServerStatusService.Result emptyName = service.reportOnline("");
        assertFalse(emptyName.success);
        assertEquals("Invalid server name.", emptyName.error);

        assertFalse(service.reportOnline("   ").success);
        assertFalse(service.reportOnline("x".repeat(65)).success);
        assertFalse(service.reportOnline("bad\nname").success);
        assertFalse(service.reportOnline(null).success);
        assertNull(server.takeRequest());
    }

    @Test
    void missingApiBaseFailsWithoutSendingRequest() {
        ServerStatusService unconfigured = new ServerStatusService(new ApiClient(config("")));

        ServerStatusService.Result result = unconfigured.reportOnline("主服务器");

        assertFalse(result.success);
        assertNotNull(result.error);
        assertTrue(result.error.contains("api-base"));
        assertNull(server.takeRequest());
    }
}
