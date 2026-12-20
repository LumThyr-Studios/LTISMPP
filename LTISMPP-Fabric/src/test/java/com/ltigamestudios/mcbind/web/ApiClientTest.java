package com.ltigamestudios.mcbind.web;

import com.google.gson.JsonObject;
import com.ltigamestudios.mcbind.config.ModConfig;
import com.ltigamestudios.mcbind.support.TestApiServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApiClientTest {

    private TestApiServer server;

    @BeforeEach
    void setUp() throws IOException {
        server = new TestApiServer();
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    private static ModConfig config(String apiBase) {
        ModConfig config = new ModConfig();
        config.serverToken = "test-token";
        config.apiBase = apiBase;
        config.timeoutMs = 2000;
        config.heartbeatSeconds = 30;
        return config;
    }

    @Test
    void getSendsAuthHeadersAndParsesJson() {
        server.enqueue(200, "{\"bound\":true}");
        ApiClient client = new ApiClient(config(server.url()));

        ApiClient.ApiResponse response = client.get("/api/mc/status?name=Steve&uuid=abc");

        assertTrue(response.ok());
        assertEquals(200, response.status);
        assertNotNull(response.json);
        assertTrue(response.json.get("bound").getAsBoolean());

        TestApiServer.RecordedRequest request = server.takeRequest();
        assertNotNull(request);
        assertEquals("GET", request.method());
        assertEquals("/api/mc/status", request.path());
        assertEquals("name=Steve&uuid=abc", request.query());
        assertEquals("test-token", request.header("X-Server-Token"));
        assertEquals("application/json", request.header("Accept"));
        assertTrue(request.body().isEmpty());
    }

    @Test
    void postSendsJsonBodyAndContentType() {
        server.enqueue(200, "{\"ok\":true}");
        ApiClient client = new ApiClient(config(server.url()));
        JsonObject body = new JsonObject();
        body.addProperty("name", "Steve");

        ApiClient.ApiResponse response = client.post("/api/mc/bind", body);

        assertTrue(response.ok());
        TestApiServer.RecordedRequest request = server.takeRequest();
        assertNotNull(request);
        assertEquals("POST", request.method());
        assertEquals("/api/mc/bind", request.path());
        assertEquals("{\"name\":\"Steve\"}", request.body());
        assertEquals("application/json", request.header("Content-Type"));
        assertEquals("application/json", request.header("Accept"));
        assertEquals("test-token", request.header("X-Server-Token"));
    }

    @Test
    void errorMessagePrefersJsonErrorField() {
        server.enqueue(401, "{\"error\":\"Invalid server token\"}");
        ApiClient client = new ApiClient(config(server.url()));

        ApiClient.ApiResponse response = client.get("/api/mc/status");

        assertFalse(response.ok());
        assertEquals(401, response.status);
        assertNotNull(response.json);
        assertEquals("Invalid server token", response.errorMessage());
    }

    @Test
    void nonPrimitiveErrorFieldDoesNotBreakErrorMessage() {
        server.enqueue(500, "{\"error\":null}");
        ApiClient client = new ApiClient(config(server.url()));

        ApiClient.ApiResponse response = client.get("/api/mc/status");

        assertFalse(response.ok());
        assertEquals("HTTP 500", response.errorMessage());
    }

    @Test
    void nonJsonResponseKeepsRawBodyWithoutJson() {
        server.enqueue(502, "<html>Bad Gateway</html>");
        ApiClient client = new ApiClient(config(server.url()));

        ApiClient.ApiResponse response = client.get("/api/mc/status");

        assertFalse(response.ok());
        assertNull(response.json);
        assertEquals("<html>Bad Gateway</html>", response.raw);
        assertEquals("HTTP 502", response.errorMessage());
    }

    @Test
    void jsonArrayResponseIsNotTreatedAsJsonObject() {
        server.enqueue(200, "[]");
        ApiClient client = new ApiClient(config(server.url()));

        ApiClient.ApiResponse response = client.get("/api/mc/status");

        assertTrue(response.ok());
        assertNull(response.json);
        assertEquals("[]", response.raw);
    }

    @Test
    void missingApiBaseFailsWithoutSendingRequest() {
        ApiClient client = new ApiClient(config(""));

        ApiClient.ApiResponse response = client.get("/api/mc/status");

        assertFalse(response.ok());
        assertEquals(-1, response.status);
        assertNull(response.json);
        assertTrue(response.errorMessage().contains("api-base"));
        assertNull(server.takeRequest());
    }

    @Test
    void connectionFailureBecomesTransportErrorResponse() throws IOException {
        String deadUrl;
        try (TestApiServer temporary = new TestApiServer()) {
            deadUrl = temporary.url();
        }
        ApiClient client = new ApiClient(config(deadUrl));

        ApiClient.ApiResponse response = client.get("/api/mc/status");

        assertFalse(response.ok());
        assertEquals(-1, response.status);
        assertNull(response.json);
        assertNotNull(response.raw);
        assertFalse(response.raw.isBlank());
        assertNotEquals("HTTP -1", response.errorMessage());
    }
}
