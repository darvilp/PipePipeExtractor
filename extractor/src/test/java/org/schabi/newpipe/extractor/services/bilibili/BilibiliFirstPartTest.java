package org.schabi.newpipe.extractor.services.bilibili;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.schabi.newpipe.extractor.exceptions.ParsingException;
import org.schabi.newpipe.extractor.services.bilibili.linkHandler.BilibiliStreamLinkHandlerFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BilibiliFirstPartTest {
    @Test
    void aTimestampDoesNotDisableSponsorBlockOnTheFirstPart() throws ParsingException {
        final String id = new BilibiliStreamLinkHandlerFactory()
                .fromUrl("https://www.bilibili.com/video/BV1xx411c7mD?p=1&t=42").getId();

        assertEquals("BV1xx411c7mD?p=1#timestamp=42", id);
        assertTrue(utils.isFirstP(id));
    }

    @ParameterizedTest
    @CsvSource({
            "BV1xx411c7mD, true",
            "BV1xx411c7mD?other=1&p=1, true",
            "BV1xx411c7mD?p=01#timestamp=42, true",
            "BV1xx411c7mD?p=2#timestamp=42, false",
            "BV1xx411c7mD?p=10#timestamp=42, false",
            "BV1xx411c7mD?p=invalid, false",
            "ep123#timestamp=42, true",
            "https://www.bilibili.com/video/BV1xx411c7mD?timestamp=42, true"
    })
    void checksTheWholePartParameter(final String urlOrId, final boolean expected) {
        assertEquals(expected, utils.isFirstP(urlOrId));
    }
}
