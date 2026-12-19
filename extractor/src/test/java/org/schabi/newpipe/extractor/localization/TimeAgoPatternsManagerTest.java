package org.schabi.newpipe.extractor.localization;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.schabi.newpipe.extractor.localization.TimeAgoPatternsManager.getTimeAgoParserFor;

class TimeAgoPatternsManagerTest {
    @Test
    void cachedLookupsKeepUnsupportedLanguagesSeparateAndReturnFreshParsers() {
        final Localization english = new Localization("en");
        final Localization unknown = new Localization("zz", "ZZ");
        final TimeAgoParser first = getTimeAgoParserFor(english);
        assertNotNull(first);
        assertNull(getTimeAgoParserFor(unknown));
        final TimeAgoParser second = getTimeAgoParserFor(english);
        assertNotNull(second);
        assertNotSame(first, second);
        assertNull(getTimeAgoParserFor(unknown));
    }
}
