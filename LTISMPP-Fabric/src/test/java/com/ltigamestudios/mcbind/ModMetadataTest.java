package com.ltigamestudios.mcbind;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModMetadataTest {

    @Test
    void processedFabricMetadataIsComplete() throws Exception {
        String path = "/fabric.mod.json";
        try (InputStream in = ModMetadataTest.class.getResourceAsStream(path)) {
            assertNotNull(in, path + " must be on the classpath");
            JsonObject metadata = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8))
                    .getAsJsonObject();

            assertEquals("ltismpp", metadata.get("id").getAsString());
            assertEquals("1.1.0", metadata.get("version").getAsString());
            assertEquals("LTI SMPP", metadata.get("name").getAsString());
            assertEquals("server", metadata.get("environment").getAsString());

            JsonArray serverEntrypoints = metadata.getAsJsonObject("entrypoints").getAsJsonArray("server");
            assertEquals(1, serverEntrypoints.size());
            assertEquals("com.ltigamestudios.mcbind.LTISMPPMod", serverEntrypoints.get(0).getAsString());

            JsonObject depends = metadata.getAsJsonObject("depends");
            assertEquals(">=0.16.10", depends.get("fabricloader").getAsString());
            assertEquals("*", depends.get("fabric-api").getAsString());
            assertEquals("~1.20.1", depends.get("minecraft").getAsString());
            assertEquals(">=17", depends.get("java").getAsString());
            assertTrue(metadata.get("license").getAsString().length() > 0);
        }
    }
}
