package org.schabi.newpipe.extractor.services.bilibili.linkHandler;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.schabi.newpipe.extractor.exceptions.ParsingException;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BilibiliStreamLinkHandlerFactoryTest {
    private static final String VIDEO = "https://www.bilibili.com/video/BV1xx411c7mD";
    private static final String SHARE = "share_plat=android&timestamp=1700000000";
    private final BilibiliStreamLinkHandlerFactory factory = new BilibiliStreamLinkHandlerFactory();

    @Test
    void shareMetadataDoesNotSetThePartOrPlaybackTime() throws ParsingException {
        assertEquals("BV1xx411c7mD?p=1", factory.fromUrl(VIDEO + "?" + SHARE).getId());
    }

    @Test
    void explicitParametersAfterShareMetadataAreUsed() throws ParsingException {
        assertEquals("BV1xx411c7mD?p=2#timestamp=42",
                factory.fromUrl(VIDEO + "/?" + SHARE + "&p=2&t=42").getId());
    }

    @Test
    void canonicalTimestampSurvivesOpeningTheLinkAgain() throws ParsingException {
        final String id = "BV1xx411c7mD?p=2#timestamp=42";
        assertEquals(id, factory.fromUrl(factory.getUrl(id)).getId());
    }

    @ParameterizedTest
    @CsvSource({
            "https://www.bilibili.com/video/av170001/?p=3, BV17x411w7KC?p=3",
            "https://player.bilibili.com/player.html?aid=170001&p=3, BV17x411w7KC?p=3",
            "https://player.bilibili.com/player.html?bvid=BV1xx411c7mD, BV1xx411c7mD?p=1",
            "https://m.bilibili.com/video/BV1xx411c7mD/?p&t, BV1xx411c7mD?p=1",
            "https://m.bilibili.com/video/BV1xx411c7mD/?source=https://example.org/a&p=3, BV1xx411c7mD?p=3",
            "https://www.bilibili.com/bangumi/play/ep123?t=42, ep123#timestamp=42",
            "https://live.bilibili.com/123?timestamp=1700000000, 123"
    })
    void acceptsOtherStreamLinkForms(final String url, final String expected)
            throws ParsingException {
        assertEquals(expected, factory.fromUrl(url).getId());
    }
}
