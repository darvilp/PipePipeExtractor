package org.schabi.newpipe.extractor.stream;

import org.junit.jupiter.api.Test;
import org.schabi.newpipe.extractor.MediaFormat;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AudioStreamVariantTest {
    @Test
    void equalBitrateVariantsSurviveStreamDeduplication() {
        final AudioStream.Builder builder = new AudioStream.Builder()
                .setId("140").setContent("https://example.invalid/audio", true)
                .setMediaFormat(MediaFormat.M4A).setAverageBitrate(128).setAudioTrackId("en.0");
        final AudioStream standard = builder.build();
        final AudioStream compressed = builder.setIsDrc(true).build();

        assertFalse(standard.isDrc());
        assertTrue(compressed.isDrc());
        assertFalse(standard.equalStats(compressed));
        assertTrue(compressed.equalStats(builder.build()));
    }
}
