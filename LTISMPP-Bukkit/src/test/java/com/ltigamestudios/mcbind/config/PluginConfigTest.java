package com.ltigamestudios.mcbind.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginConfigTest {

    @Test
    void bundledDefaultConfigIsCompleteAndUsesDefaults() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        try (InputStream in = PluginConfigTest.class.getResourceAsStream("/config.yml")) {
            assertNotNull(in, "bundled config.yml must be on the classpath");
            yaml.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }

        // 旧 legacy 配置里 heartbeat-seconds 是空值，补齐后必须是可直接使用的整数
        assertTrue(yaml.isInt("heartbeat-seconds"));
        assertEquals(120, yaml.getInt("heartbeat-seconds"));
        assertTrue(yaml.isString("server-name"));
        assertEquals("", yaml.getString("server-name"));

        PluginConfig config = PluginConfig.from(yaml);
        assertEquals("", config.getServerToken());
        assertEquals("", config.getApiBase());
        assertEquals("", config.getServerName());
        assertFalse(config.hasValidServerName());
        assertEquals(8000, config.getTimeoutMs());
        assertEquals(120, config.getHeartbeatSeconds());
    }

    @Test
    void missingKeysFallBackToDefaults() {
        PluginConfig config = PluginConfig.from(new YamlConfiguration());

        assertEquals("", config.getServerToken());
        assertEquals("", config.getApiBase());
        assertEquals(PluginConfig.DEFAULT_SERVER_NAME, config.getServerName());
        assertFalse(config.hasValidServerName());
        assertEquals(8000, config.getTimeoutMs());
        assertEquals(120, config.getHeartbeatSeconds());
    }

    @Test
    void trimsTokenBaseAndTrailingSlashes() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                server-token: '  secret-token  '
                api-base: '  https://example.test/worker///  '
                server-name: '  主服务器-测试服  '
                timeout-ms: 1500
                heartbeat-seconds: 30
                """);

        PluginConfig config = PluginConfig.from(yaml);

        assertEquals("secret-token", config.getServerToken());
        assertEquals("https://example.test/worker", config.getApiBase());
        assertEquals("主服务器-测试服", config.getServerName());
        assertTrue(config.hasValidServerName());
        assertEquals(1500, config.getTimeoutMs());
        assertEquals(30, config.getHeartbeatSeconds());
    }

    @Test
    void invalidNumbersFallBackToDefaults() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                timeout-ms: 999
                heartbeat-seconds: 4
                """);

        PluginConfig config = PluginConfig.from(yaml);

        assertEquals(8000, config.getTimeoutMs());
        assertEquals(120, config.getHeartbeatSeconds());
    }

    @Test
    void blankOrNonNumericValuesFallBackToDefaults() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                server-token:
                api-base:
                server-name:
                timeout-ms: not-a-number
                heartbeat-seconds:
                """);

        PluginConfig config = PluginConfig.from(yaml);

        assertEquals("", config.getServerToken());
        assertEquals("", config.getApiBase());
        assertEquals(PluginConfig.DEFAULT_SERVER_NAME, config.getServerName());
        assertFalse(config.hasValidServerName());
        assertEquals(8000, config.getTimeoutMs());
        assertEquals(120, config.getHeartbeatSeconds());
    }

    @Test
    void boundaryValuesBelowMinimumsAreRejected() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                timeout-ms: 1000
                heartbeat-seconds: 5
                """);

        PluginConfig config = PluginConfig.from(yaml);

        assertEquals(1000, config.getTimeoutMs());
        assertEquals(5, config.getHeartbeatSeconds());
    }

    @Test
    void blankOrTooLongServerNameIsKeptButMarkedInvalid() throws Exception {
        YamlConfiguration blank = new YamlConfiguration();
        blank.loadFromString("server-name: '   '");
        PluginConfig empty = PluginConfig.from(blank);
        assertEquals("", empty.getServerName());
        assertFalse(empty.hasValidServerName());

        YamlConfiguration tooLong = new YamlConfiguration();
        tooLong.loadFromString("server-name: '" + "x".repeat(65) + "'");
        PluginConfig longName = PluginConfig.from(tooLong);
        assertEquals(65, longName.getServerName().length());
        assertFalse(longName.hasValidServerName());
    }

    @Test
    void serverNameRulesMatchWebsiteWorker() {
        assertTrue(PluginConfig.isValidServerName("主服务器"));
        assertTrue(PluginConfig.isValidServerName("测试 副服"));
        assertTrue(PluginConfig.isValidServerName("a".repeat(64)));
        assertTrue(PluginConfig.isValidServerName(" 主服务器 "), "leading/trailing whitespace is trimmed by the Worker");

        assertFalse(PluginConfig.isValidServerName(null));
        assertFalse(PluginConfig.isValidServerName(""));
        assertFalse(PluginConfig.isValidServerName("   "));
        assertFalse(PluginConfig.isValidServerName("a".repeat(65)));
        assertFalse(PluginConfig.isValidServerName("主\n服务器"));
        assertFalse(PluginConfig.isValidServerName("主\u0000服务器"));
        assertFalse(PluginConfig.isValidServerName("主\u001F服务器"));
        assertFalse(PluginConfig.isValidServerName("主\u007F服务器"));
    }
}
