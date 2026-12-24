package org.schabi.newpipe.extractor.services.youtube;

import com.grack.nanojson.JsonParser;
import org.junit.jupiter.api.Test;
import org.schabi.newpipe.extractor.exceptions.ParsingException;
import org.schabi.newpipe.extractor.localization.Localization;
import org.schabi.newpipe.extractor.localization.TimeAgoPatternsManager;
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamInfoItemExtractor;

import java.time.Duration;
import java.time.OffsetDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.parseDateFrom;

class YoutubeScheduledDateTest {
    @Test
    void readsScheduledTimesFromSearchRowsInTimeOrder() throws Exception {
        final var parser = TimeAgoPatternsManager.getTimeAgoParserFor(new Localization("en"));
        final var scheduled = OffsetDateTime.parse("2026-12-25T09:30Z");
        for (String text : new String[]{"Kuhlelelwe umhlaka-2026-12-25 9:30",
                "Scheduled for 12/25/26 09:30", "12/25/2026\u00a0 9:30"}) {
            final var row = JsonParser.object().from("{\"videoInfo\":{\"runs\":[{\"text\":\""
                    + text + "\"}]}}");
            final var item = new YoutubeStreamInfoItemExtractor(row, parser);
            assertEquals(scheduled, item.getUploadDate().offsetDateTime());
            assertEquals(30, Duration.between(parseDateFrom("2026-12-25T09:00Z"),
                    item.getUploadDate().offsetDateTime()).toMinutes());
        }
        assertTrue(parseDateFrom("2026-12-25").isBefore(scheduled));
        assertEquals(scheduled.toInstant(), parseDateFrom("2026-12-25T10:30+01:00").toInstant());
    }

    @Test
    void malformedDatesDoNotBecomePlausibleTimestamps() {
        for (String text : new String[]{null, "", "Scheduled", "2026-02-30 9:30",
                "12/25/26 24:00", "2026-12-25 9:70", "12/25/26 9:300", "13/1/26 9:30"}) {
            assertThrows(ParsingException.class, () -> parseDateFrom(text), text);
        }
    }
}
