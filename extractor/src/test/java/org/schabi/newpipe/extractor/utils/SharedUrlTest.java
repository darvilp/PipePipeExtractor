package org.schabi.newpipe.extractor.utils;

import org.junit.jupiter.api.Test;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeStreamLinkHandlerFactory;

import java.net.URL;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class SharedUrlTest {
    private static final String VIDEO = "https://music.youtube.com/watch?v=abcDEF_1234";
    private final YoutubeStreamLinkHandlerFactory streams =
            YoutubeStreamLinkHandlerFactory.getInstance();

    @Test
    void malformedParametersDoNotCrashLinkHandling() throws Exception {
        assertFalse(streams.acceptUrl("https://youtube.com/watch?v"));
        assertFalse(streams.acceptUrl("https://youtube.com/watch?v=%xy"));
        assertFalse(streams.acceptUrl("https://youtube.com:invalid/watch?v=abcDEF_1234"));
        assertEquals("abcDEF_1234", streams.getId(
                "https://youtube.com/watch?%invalid=value&v=abcDEF_1234"));
    }

    @Test
    void preservesEmptyValuesAndDecodesOnlyOnce() throws Exception {
        final URL url = Utils.stringToURL("https://example.org/?flag&a=&%62=a%26b=c+%2520&b=2");
        assertNull(Utils.getQueryValue(url, "flag"));
        assertEquals("", Utils.getQueryValue(url, "a"));
        assertEquals("a&b=c %20", Utils.getQueryValue(url, "b"));
    }

    @Test
    void googleRedirectWorksWithUrlFirstOrAfterOtherParameters() throws Exception {
        final String target = VIDEO + "&t=30";
        final String param = "url=" + Utils.encodeUrlUtf8(target);
        assertEquals(target, Utils.followGoogleRedirectIfNeeded(
                "https://www.google.com/url?" + param + "&source=web"));
        assertEquals(target, Utils.followGoogleRedirectIfNeeded(
                "https://www.google.co.uk/url?source=web&" + param));
        for (String other : new String[]{"https://example.org/url?x=1&" + param,
                "https://google.com.example.org/url?source=web&" + param,
                "https://www.google.com/url?url=", "https://www.google.com/url?url=%"}) {
            assertEquals(other, Utils.followGoogleRedirectIfNeeded(other));
        }
    }

    @Test
    void youtubeMusicHostIsIndependentOfDeviceLocale() throws Exception {
        final Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            assertEquals("abcDEF_1234", streams.getId(VIDEO));
        } finally {
            Locale.setDefault(original);
        }
    }
}
