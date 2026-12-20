package com.ltigamestudios.mcbind.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModConfigTest {

    @TempDir
    Path configDir;

    @Test
    void loadCreatesUsableDefaultConfigWhenFileIsMissing() throws Exception {
        Path file = configDir.resolve("ltismpp.json");
        assertTrue(Files.notExists(file));

        ModConfig config = ModConfig.load(configDir);

        assertTrue(Files.isRegularFile(file));
        assertEquals("", config.getServerToken());
        assertEquals("", config.getServerName());
        assertEquals("", config.getApiBase());
        assertEquals(8000, config.getTimeoutMs());
        assertEquals(120, config.getHeartbeatSeconds());

        JsonObject persisted = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals(5, persisted.size());
        assertEquals("", persisted.get("serverToken").getAsString());
        assertEquals("", persisted.get("serverName").getAsString());
        assertEquals("", persisted.get("apiBase").getAsString());
        assertEquals(8000, persisted.get("timeoutMs").getAsInt());
        assertEquals(120, persisted.get("heartbeatSeconds").getAsInt());
    }

    @Test
    void loadNormalizesValuesAndPersistsThem() throws Exception {
        Path file = configDir.resolve("ltismpp.json");
        Files.writeString(file, """
                {
                  "serverToken": "  secret-token  ",
                  "serverName": "  主服务器  ",
                  "apiBase": "  https://example.test/worker///  ",
                  "timeoutMs": 1500,
                  "heartbeatSeconds": 30
                }
                """, StandardCharsets.UTF_8);

        ModConfig config = ModConfig.load(configDir);

        assertEquals("secret-token", config.getServerToken());
        assertEquals("主服务器", config.getServerName());
        assertEquals("https://example.test/worker", config.getApiBase());
        assertEquals(1500, config.getTimeoutMs());
        assertEquals(30, config.getHeartbeatSeconds());

        JsonObject persisted = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals("secret-token", persisted.get("serverToken").getAsString());
        assertEquals("主服务器", persisted.get("serverName").getAsString());
        assertEquals("https://example.test/worker", persisted.get("apiBase").getAsString());
        assertEquals(1500, persisted.get("timeoutMs").getAsInt());
        assertEquals(30, persisted.get("heartbeatSeconds").getAsInt());
    }

    @Test
    void invalidNumbersFallBackToDefaults() throws Exception {
        Path file = configDir.resolve("ltismpp.json");
        Files.writeString(file, "{\"timeoutMs\":999,\"heartbeatSeconds\":4}", StandardCharsets.UTF_8);

        ModConfig config = ModConfig.load(configDir);

        assertEquals("", config.getServerName());
        assertEquals(8000, config.getTimeoutMs());
        assertEquals(120, config.getHeartbeatSeconds());
    }

    @Test
    void boundaryValuesAreAccepted() throws Exception {
        Path file = configDir.resolve("ltismpp.json");
        Files.writeString(file, "{\"timeoutMs\":1000,\"heartbeatSeconds\":5}", StandardCharsets.UTF_8);

        ModConfig config = ModConfig.load(configDir);

        assertEquals(1000, config.getTimeoutMs());
        assertEquals(5, config.getHeartbeatSeconds());
    }

    @Test
    void explicitNullsAreNormalizedWithoutThrowing() throws Exception {
        Path file = configDir.resolve("ltismpp.json");
        Files.writeString(file, """
                {"serverToken":null,"serverName":null,"apiBase":null,"timeoutMs":0,"heartbeatSeconds":0}
                """, StandardCharsets.UTF_8);

        ModConfig config = ModConfig.load(configDir);

        assertEquals("", config.getServerToken());
        assertEquals("", config.getServerName());
        assertEquals("", config.getApiBase());
        assertEquals(8000, config.getTimeoutMs());
        assertEquals(120, config.getHeartbeatSeconds());
    }

    @Test
    void malformedJsonFallsBackToDefaultsAndRepairsFile() throws Exception {
        Path file = configDir.resolve("ltismpp.json");
        Files.writeString(file, "{not valid json", StandardCharsets.UTF_8);

        ModConfig config = ModConfig.load(configDir);

        assertEquals("", config.getServerToken());
        assertEquals("", config.getServerName());
        assertEquals("", config.getApiBase());
        assertEquals(8000, config.getTimeoutMs());
        assertEquals(120, config.getHeartbeatSeconds());

        JsonObject persisted = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals(8000, persisted.get("timeoutMs").getAsInt());
        assertEquals(120, persisted.get("heartbeatSeconds").getAsInt());
        assertEquals("", persisted.get("serverName").getAsString());
    }

    @Test
    void serverNameAcceptsChineseAndMaximumLength() throws Exception {
        String name = "主".repeat(ModConfig.MAX_SERVER_NAME_LENGTH);
        Path file = configDir.resolve("ltismpp.json");
        JsonObject raw = new JsonObject();
        raw.addProperty("serverName", name);
        Files.writeString(file, raw.toString(), StandardCharsets.UTF_8);

        ModConfig config = ModConfig.load(configDir);

        assertEquals(name, config.getServerName());
    }

    @Test
    void invalidServerNameIsClearedAndNotPersisted() throws Exception {
        Path file = configDir.resolve("ltismpp.json");
        for (String invalid : new String[]{
                "x".repeat(ModConfig.MAX_SERVER_NAME_LENGTH + 1),
                "bad\nname",
                "bad\u007fname"
        }) {
            JsonObject raw = new JsonObject();
            raw.addProperty("serverName", invalid);
            Files.writeString(file, raw.toString(), StandardCharsets.UTF_8);

            ModConfig config = ModConfig.load(configDir);

            assertEquals("", config.getServerName());
            JsonObject persisted = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            assertEquals("", persisted.get("serverName").getAsString());
        }
    }

    @Test
    void serverNameValidationMatchesWorkerRules() {
        assertTrue(ModConfig.isValidServerName("主服务器"));
        assertTrue(ModConfig.isValidServerName("x".repeat(ModConfig.MAX_SERVER_NAME_LENGTH)));
        assertTrue(!ModConfig.isValidServerName(null));
        assertTrue(!ModConfig.isValidServerName(""));
        assertTrue(!ModConfig.isValidServerName("x".repeat(ModConfig.MAX_SERVER_NAME_LENGTH + 1)));
        assertTrue(!ModConfig.isValidServerName("line1\nline2"));
        assertTrue(!ModConfig.isValidServerName("delete\u007f"));
    }
}
