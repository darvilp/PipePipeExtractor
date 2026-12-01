package org.schabi.newpipe.extractor.services.bilibili.linkHandler;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;

import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.exceptions.ParsingException;
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException;
import org.schabi.newpipe.extractor.linkhandler.LinkHandlerFactory;
import org.schabi.newpipe.extractor.services.bilibili.utils;
import org.schabi.newpipe.extractor.utils.Utils;

import static org.schabi.newpipe.extractor.services.bilibili.BilibiliService.LIVE_BASE_URL;

/*
General form of stream link url: https://m.bilibili.com/video/<ID> (mobile) and https://www.bilibili.com/video/<ID> (PC)
*/
public class BilibiliStreamLinkHandlerFactory extends LinkHandlerFactory {

    public static final String baseUrl = "https://www.bilibili.com/video/";
    private static final Downloader downloader = NewPipe.getDownloader();

    @Override
    public String getId(String url) throws ParsingException {
        if (url.contains("b23.tv")) {
            try {
                final Response response = downloader.execute(Request.newBuilder()
                        .get(url)
                        .followRedirects(false)
                        .build());
                url = response.getHeader("Location");
                if (url == null) {
                    throw new ParsingException("Could not resolve bilibili short link.");
                }
            } catch (IOException | ReCaptchaException e) {
                throw new RuntimeException(e);
            }
        }

        final URI uri;
        try {
            uri = new URI(url);
        } catch (URISyntaxException e) {
            throw new ParsingException("Invalid BiliBili video URL", e);
        }

        final String path = uri.getRawPath();
        if (path == null) {
            throw new ParsingException("Not a bilibili video link.");
        }
        final String[] segments = path.split("/");
        final String lastSegment = segments.length == 0 ? "" : segments[segments.length - 1];
        final String query = uri.getRawQuery();
        final String bvid = Utils.getQueryValue(query, "bvid");
        final String aid = Utils.getQueryValue(query, "aid");
        String id;
        if (lastSegment.startsWith("BV")) {
            id = lastSegment;
        } else if (!Utils.isNullOrEmpty(bvid)) {
            id = bvid;
        } else if (lastSegment.startsWith("av") || aid != null) {
            final String avId = lastSegment.startsWith("av") ? lastSegment.substring(2) : aid;
            try {
                id = utils.av2bv(Long.parseLong(avId));
            } catch (NumberFormatException e) {
                throw new ParsingException("Invalid BiliBili video ID", e);
            }
        } else if (LIVE_BASE_URL.equals(uri.getHost()) || path.startsWith(LIVE_BASE_URL + "/")
                || path.contains("bangumi/play/")) {
            id = lastSegment;
        } else {
            throw new ParsingException("Not a bilibili video link.");
        }

        if (id.startsWith("BV")) {
            final String part = Utils.getQueryValue(query, "p");
            id += "?p=" + (Utils.isNullOrEmpty(part) ? "1" : part);
        }
        String timestamp = Utils.getQueryValue(query, "t");
        final String fragment = uri.getFragment();
        if (timestamp == null && fragment != null && fragment.startsWith("timestamp=")) {
            timestamp = fragment.substring("timestamp=".length());
        }
        return Utils.isNullOrEmpty(timestamp) || "0".equals(timestamp)
                ? id : id + "#timestamp=" + timestamp;
    }

    @Override
    public String getUrl(final String id) {
        if (id.startsWith("BV")) {
            return "https://www.bilibili.com/video/" + id;
        } else if (id.startsWith("ss") || id.startsWith("ep")) {
            return "https://www.bilibili.com/bangumi/play/" + id;
        } else return "https://live.bilibili.com/" + id;
    }

    @Override
    public boolean onAcceptUrl(final String url) throws ParsingException {
        try {
            if (url.contains("b23.tv")) {
                return true;
            }
            getId(url);
            return true;
        } catch (ParsingException e) {
            return false;
        }
    }
}
