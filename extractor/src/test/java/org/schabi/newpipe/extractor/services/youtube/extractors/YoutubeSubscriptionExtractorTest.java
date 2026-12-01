package org.schabi.newpipe.extractor.services.youtube.extractors;

import org.junit.jupiter.api.Test;
import org.schabi.newpipe.extractor.services.youtube.YoutubeService;
import org.schabi.newpipe.extractor.subscription.SubscriptionItem;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;

class YoutubeSubscriptionExtractorTest {
    @Test
    void importsSubscriptionsAfterUnrelatedCsvInTakeoutArchive() throws Exception {
        final String id = "UC1JTQBa5QxZCpXrFSkMxmPw";
        final String channelUrl = "https://www.youtube.com/channel/" + id;
        final ByteArrayOutputStream archive = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(archive)) {
            zip.putNextEntry(new ZipEntry("Takeout/index.html"));
            zip.write("<html></html>".getBytes(UTF_8));
            zip.putNextEntry(new ZipEntry("Takeout/YouTube/history.csv"));
            zip.write("Video ID,Video Title\nexample,Example video\n".getBytes(UTF_8));
            zip.putNextEntry(new ZipEntry("Takeout/YouTube/subscriptions/subscriptions.csv"));
            zip.write(("Channel Id,Channel Url,Channel Title\n"
                    + id + "," + channelUrl + ",Raycevick\n").getBytes(UTF_8));
        }

        final List<SubscriptionItem> items = new YoutubeService(0).getSubscriptionExtractor()
                .fromInputStream(new ByteArrayInputStream(archive.toByteArray()), "application/zip");

        assertEquals(1, items.size());
        assertEquals(channelUrl, items.get(0).getUrl());
        assertEquals("Raycevick", items.get(0).getName());
    }
}
