package dev.drimtim.smppets.item;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class HeadTextureTest {

    private static final String HASH = "56fc854bb84cf4b7697297973e02b79bc10698460b51a639c60e5e417734e11a";
    private static final String ADDRESS = "http://textures.minecraft.net/texture/" + HASH;

    private static String base64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void understandsEveryFormat() {
        String json = "{\"textures\":{\"SKIN\":{\"url\":\"" + ADDRESS + "\"}}}";
        for (String value : new String[] {HASH, ADDRESS, ADDRESS.replace("http:", "https:"), base64(json)}) {
            assertEquals(ADDRESS, HeadTexture.parse(value).orElseThrow().toString());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "steve", "https://example.com/texture/abc", "eyJub3RoaW5nIjp0cnVlfQ=="})
    void rejectsAnythingElse(String value) {
        assertTrue(HeadTexture.parse(value).isEmpty());
    }

    @Test
    void rejectsOtherServersInsideBase64() {
        assertTrue(HeadTexture.parse(base64("{\"url\":\"http://example.com/" + HASH + "\"}")).isEmpty());
    }
}
