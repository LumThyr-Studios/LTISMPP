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

class BindingServiceTest {

    private TestApiServer server;
    private BindingService service;

    @BeforeEach
    void setUp() throws IOException {
        server = new TestApiServer();
        ModConfig config = new ModConfig();
        config.serverToken = "test-token";
        config.apiBase = server.url();
        config.timeoutMs = 2000;
        config.heartbeatSeconds = 30;
        service = new BindingService(new ApiClient(config));
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    @Test
    void bindPostsNameUuidAndCode() {
        server.enqueue(200, "{\"ok\":true,\"siteUsername\":\"SteveSite\"}");

        BindingService.Result result = service.bind("Steve", "uuid-1", "LTI-ABC123");

        assertTrue(result.success);
        assertEquals("Successfully bound to site account: SteveSite", result.message);

        TestApiServer.RecordedRequest request = server.takeRequest();
        assertNotNull(request);
        assertEquals("POST", request.method());
        assertEquals("/api/mc/bind", request.path());
        assertEquals("test-token", request.header("X-Server-Token"));
        assertEquals("application/json", request.header("Content-Type"));

        JsonObject body = JsonParser.parseString(request.body()).getAsJsonObject();
        assertEquals(3, body.size());
        assertEquals("Steve", body.get("name").getAsString());
        assertEquals("uuid-1", body.get("uuid").getAsString());
        assertEquals("LTI-ABC123", body.get("code").getAsString());
    }

    @Test
    void bindUsesGenericSiteNameWhenResponseOmitsIt() {
        server.enqueue(200, "{\"ok\":true}");

        BindingService.Result result = service.bind("Steve", "uuid-1", "LTI-ABC123");

        assertTrue(result.success);
        assertEquals("Successfully bound to site account: your site account", result.message);
    }

    @Test
    void bindHandlesExplicitNullSiteUsername() {
        server.enqueue(200, "{\"ok\":true,\"siteUsername\":null}");

        BindingService.Result result = service.bind("Steve", "uuid-1", "LTI-ABC123");

        assertTrue(result.success);
        assertEquals("Successfully bound to site account: your site account", result.message);
    }

    @Test
    void bindFailureReturnsServerError() {
        server.enqueue(400, "{\"error\":\"Invalid or expired binding code\"}");

        BindingService.Result result = service.bind("Steve", "uuid-1", "LTI-BAD");

        assertFalse(result.success);
        assertEquals("Invalid or expired binding code", result.message);
    }

    @Test
    void statusParsesBoundPlayerAndEncodesQuery() {
        server.enqueue(200, """
                {"bound":true,"role":"Admin","status":"active","uuidMatch":true,"username":"SiteSteve"}
                """);

        BindingService.StatusResult status = service.status("A B", "uuid/1");

        assertTrue(status.reachable);
        assertTrue(status.bound);
        assertEquals("Admin", status.role);
        assertEquals("active", status.status);
        assertTrue(status.uuidMatch);
        assertEquals("SiteSteve", status.siteUser);
        assertNull(status.error);

        TestApiServer.RecordedRequest request = server.takeRequest();
        assertNotNull(request);
        assertEquals("GET", request.method());
        assertEquals("/api/mc/status", request.path());
        assertEquals("name=A+B&uuid=uuid%2F1", request.query());
    }

    @Test
    void statusAppliesDefaultsForMissingOptionalFields() {
        server.enqueue(200, "{\"bound\":false}");

        BindingService.StatusResult status = service.status("Steve", "uuid-1");

        assertTrue(status.reachable);
        assertFalse(status.bound);
        assertEquals("Member", status.role);
        assertEquals("active", status.status);
        assertTrue(status.uuidMatch);
        assertNull(status.siteUser);
        assertNull(status.error);
    }

    @Test
    void statusTreatsExplicitJsonNullsAsDefaults() {
        server.enqueue(200, """
                {"bound":true,"role":null,"status":null,"uuidMatch":null,"username":null}
                """);

        BindingService.StatusResult status = service.status("Steve", "uuid-1");

        assertTrue(status.reachable);
        assertTrue(status.bound);
        assertEquals("Member", status.role);
        assertEquals("active", status.status);
        assertTrue(status.uuidMatch);
        assertNull(status.siteUser);
    }

    @Test
    void statusHttpErrorIsReportedAsUnreachable() {
        server.enqueue(503, "{\"error\":\"Database unavailable\"}");

        BindingService.StatusResult status = service.status("Steve", "uuid-1");

        assertFalse(status.reachable);
        assertFalse(status.bound);
        assertNull(status.role);
        assertNull(status.status);
        assertFalse(status.uuidMatch);
        assertNull(status.siteUser);
        assertEquals("Database unavailable", status.error);
    }

    @Test
    void statusWithNonJsonSuccessBodyIsUnreachable() {
        server.enqueue(200, "not-json");

        BindingService.StatusResult status = service.status("Steve", "uuid-1");

        assertFalse(status.reachable);
        assertFalse(status.bound);
        assertEquals("HTTP 200", status.error);
    }
}
