package org.schabi.newpipe.extractor.services.niconico;

import com.grack.nanojson.JsonObject;

import org.schabi.newpipe.extractor.localization.DateWrapper;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

import javax.annotation.Nullable;

public final class NiconicoServiceParsingHelper {
    private NiconicoServiceParsingHelper() {

    }

    @Nullable
    public static String getUploaderUrl(final JsonObject owner) {
        final String id = owner.getString("id", "");
        if (id.isEmpty()) {
            return null;
        }
        return switch (owner.getString("ownerType", "user")) {
            case "channel" -> NiconicoService.CHANNEL_URL + id;
            case "user" -> NiconicoService.USER_URL + id;
            default -> null;
        };
    }

    public static DateWrapper parseSnapshotDateTime(final String textDateTime) {
        final ZonedDateTime zonedDateTime = ZonedDateTime.parse(
                textDateTime, DateTimeFormatter.ISO_ZONED_DATE_TIME);
        return new DateWrapper(zonedDateTime.toOffsetDateTime());
    }

    public static DateWrapper parseRSSDateTime(final String textDateTime) {
        final LocalDateTime localDateTime = LocalDateTime.parse(
                textDateTime, DateTimeFormatter.ofPattern("uuuu'年'MM'月'dd'日' HH'：'mm'：'ss"));
        // given datetime is
        return new DateWrapper(localDateTime.atOffset(ZoneOffset.ofHours(9)));
    }
}
