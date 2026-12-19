package org.schabi.newpipe.extractor.services.niconico.extractors;

import com.grack.nanojson.JsonObject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.schabi.newpipe.extractor.services.niconico.extractors.NiconicoStreamExtractor.videoThumbnailUrl;

class NiconicoThumbnailTest {
    @Test
    void preferPlayerImageAndKeepLegacyFallback() {
        final JsonObject images = new JsonObject();
        assertEquals("", videoThumbnailUrl(images));
        images.put("ogp", "http://example.org/ogp");
        assertEquals("https://example.org/ogp", videoThumbnailUrl(images));
        images.put("player", " ");
        assertEquals("https://example.org/ogp", videoThumbnailUrl(images));
        images.put("player", "http://example.org/player");
        assertEquals("https://example.org/player", videoThumbnailUrl(images));
    }
}
