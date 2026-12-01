package org.schabi.newpipe.extractor.services.niconico.extractors;

import com.grack.nanojson.JsonObject;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandlerFactory;
import org.schabi.newpipe.extractor.services.niconico.NiconicoService;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

class NiconicoUploaderUrlTest {
    @ParameterizedTest
    @CsvSource({
            "channel, ch12345, https://ch.nicovideo.jp/ch12345",
            "user, 12345, https://www.nicovideo.jp/user/12345"
    })
    void uploaderLinksOpenTheOwnerFromSearchAndPlaylistItems(
            final String ownerType, final String id, final String expectedUrl) {
        final JsonObject owner = new JsonObject();
        owner.put("ownerType", ownerType);
        owner.put("id", id);
        final JsonObject item = new JsonObject();
        item.put("owner", owner);
        final JsonObject playlistEntry = new JsonObject();
        playlistEntry.put("video", item);

        final ListLinkHandlerFactory channels = new NiconicoService(6).getChannelLHFactory();
        assertAll(
                () -> assertEquals(expectedUrl, channels.fromUrl(
                        new NiconicoSearchContentItemExtractor(item).getUploaderUrl()).getUrl()),
                () -> assertEquals(expectedUrl, channels.fromUrl(
                        new NiconicoPlaylistContentItemExtractor(playlistEntry)
                                .getUploaderUrl()).getUrl()),
                () -> assertEquals(expectedUrl, channels.fromUrl(
                        new NiconicoPlaylistInfoItemExtractor(item).getUploaderUrl()).getUrl()));
    }
}
