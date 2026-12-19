package org.schabi.newpipe.extractor.utils;

import org.junit.jupiter.api.Test;
import org.schabi.newpipe.extractor.exceptions.ParsingException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class NumberParsingTest {
    @Test
    void countsWithAndWithoutMultipliers() throws Exception {
        assertEquals(1500000L, Utils.mixedNumberWordToLong("1.5M views"));
        assertEquals(2500L, Utils.mixedNumberWordToLong("2,5k"));
        assertEquals(3000000000L, Utils.mixedNumberWordToLong("3B"));
        assertEquals(123L, Utils.mixedNumberWordToLong("123 views"));
        assertEquals(0L, Utils.mixedNumberWordToLong("No views"));
        assertThrows(ParsingException.class, () -> Utils.mixedNumberWordToLong("unavailable"));
        assertEquals("123456", Utils.removeNonDigitCharacters("123,456 views"));
    }
}
