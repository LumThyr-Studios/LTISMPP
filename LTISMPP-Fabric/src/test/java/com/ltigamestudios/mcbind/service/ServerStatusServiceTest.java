package com.ltigamestudios.mcbind.service;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.ltigamestudios.mcbind.config.ModConfig;
import com.ltigamestudios.mcbind.support.TestApiServer;
import com.ltigamestudios.mcbind.web.ApiClient;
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
        ModConfig config = new ModConfig();
        config.serverToken = "status-token";
        config.apiBase = server.url();
        config.timeoutMs = 2000;
        config.heartbeatSeconds = 30;
        service = new ServerStatusService(new ApiClient(config));
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    @Test
    void reportOnlinePostsChineseServerNameAndLowercaseStatus() {
        server.enqueue(200, "{\"ok\":true,\"server\":\"主服务器\",\"status\":\"online\",\"updatedAt\":1760000000000}");

        ApiClient.ApiResponse response = service.reportOnline("主服务器");

        assertTrue(response.ok());
        assertEquals(200, response.status);
        assertNotNull(response.json);
        assertEquals("online", response.json.get("status").getAsString());

        TestApiServer.RecordedRequest request = server.takeRequest();
        assertNotNull(request);
        assertEquals("POST", request.method());
        assertEquals("/api/mc/serveronline", request.path());
        assertEquals("status-token", request.header("X-Server-Token"));
        assertEquals("application/json", request.header("Accept"));
        assertEquals("application/json", request.header("Content-Type"));

        JsonObject body = JsonParser.parseString(request.body()).getAsJsonObject();
        assertEquals(2, body.size());
        assertEquals("主服务器", body.get("server").getAsString());
        assertEquals("online", body.get("status").getAsString());
    }

    @Test
    void reportOfflinePostsOfflineStatus() {
        server.enqueue(200, "{\"ok\":true,\"server\":\"测试副服\",\"status\":\"offline\"}");

        ApiClient.ApiResponse response = service.reportOffline("测试副服");

        assertTrue(response.ok());
        assertNotNull(response.json);
        assertEquals("offline", response.json.get("status").getAsString());

        TestApiServer.RecordedRequest request = server.takeRequest();
        assertNotNull(request);
        assertEquals("/api/mc/serveronline", request.path());
        JsonObject body = JsonParser.parseString(request.body()).getAsJsonObject();
        assertEquals(2, body.size());
        assertEquals("测试副服", body.get("server").getAsString());
        assertEquals("offline", body.get("status").getAsString());
    }

    @Test
    void forbiddenResponseIsReturnedForLogging() {
        server.enqueue(403, "{\"error\":\"Forbidden.\"}");

        ApiClient.ApiResponse response = service.reportOnline("主服务器");

        assertFalse(response.ok());
        assertEquals(403, response.status);
        assertEquals("Forbidden.", response.errorMessage());
    }

    @Test
    void validationErrorFromWorkerIsReturnedForLogging() {
        server.enqueue(400, "{\"error\":\"Invalid server name.\"}");

        ApiClient.ApiResponse response = service.reportOffline("x".repeat(65));

        assertFalse(response.ok());
        assertEquals(400, response.status);
        assertEquals("Invalid server name.", response.errorMessage());
        assertNotNull(server.takeRequest());
    }

    @Test
    void missingApiBaseFailsWithoutSendingRequest() {
        ModConfig config = new ModConfig();
        config.serverToken = "status-token";
        ServerStatusService unconfigured = new ServerStatusService(new ApiClient(config));

        ApiClient.ApiResponse response = unconfigured.reportOnline("主服务器");

        assertFalse(response.ok());
        assertEquals(-1, response.status);
        assertNull(response.json);
        assertTrue(response.errorMessage().contains("api-base"));
        assertNull(server.takeRequest());
    }
}
