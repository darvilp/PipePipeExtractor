package org.schabi.newpipe.extractor.services.youtube;

import com.grack.nanojson.JsonArray;
import com.grack.nanojson.JsonObject;

import java.util.regex.Pattern;

/** Reads only YouTube's own disclosure UI. Titles, descriptions and AI summaries are untrusted. */
public final class YoutubeAiDisclosure {
    private static final Pattern AI_HELP = Pattern.compile(
            "(?:https?:)?//support\\.google\\.com/youtube/answer/(?:15447836|14328491)(?:[/?#].*)?");

    private YoutubeAiDisclosure() { }

    public static boolean fromWatchNext(final JsonObject next) {
        if (next == null) {
            return false;
        }
        final JsonArray panels = next.getArray("engagementPanels");
        for (int i = 0; i < panels.size(); i++) {
            final JsonArray items = panels.getObject(i).getObject("engagementPanelSectionListRenderer")
                    .getObject("content").getObject("structuredDescriptionContentRenderer")
                    .getArray("items");
            for (int j = 0; j < items.size(); j++) {
                if (isDisclosure(items.getObject(j).getObject("howThisWasMadeSectionViewModel"))) {
                    return true;
                }
            }
        }

        // Do not walk secondaryResults. Those badges belong to other videos.
        final JsonArray contents = next.getObject("contents").getObject("twoColumnWatchNextResults")
                .getObject("results").getObject("results").getArray("contents");
        for (int i = 0; i < contents.size(); i++) {
            if (hasBadge(contents.getObject(i).getObject("videoPrimaryInfoRenderer"))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isDisclosure(final JsonObject section) {
        if (section.isEmpty()) {
            return false;
        }
        final String header = section.getObject("bodyHeader").getString("content", "").trim();
        // The same renderer also describes dubbing and footage captured with a camera.
        if ("Auto-dubbed".equalsIgnoreCase(header) || "Captured with a camera".equalsIgnoreCase(header)) {
            return false;
        }
        final JsonObject body = section.getObject("bodyText");
        final JsonArray commands = body.getArray("commandRuns");
        for (int i = 0; i < commands.size(); i++) {
            final String url = commands.getObject(i).getObject("onTap").getObject("innertubeCommand")
                    .getObject("urlEndpoint").getString("url", "");
            if (AI_HELP.matcher(url).matches()) {
                return true; // The help article is stable across interface languages.
            }
        }
        return isAiLabel(header) || body.getString("content", "")
                .startsWith("Sounds or visuals were altered or fully generated");
    }

    private static boolean isAiLabel(final String label) {
        return "Made with AI".equalsIgnoreCase(label) || "AI-generated".equalsIgnoreCase(label)
                || "Altered or synthetic content".equalsIgnoreCase(label)
                || "AI: Content was made with AI".equalsIgnoreCase(label);
    }

    public static boolean hasBadge(final JsonObject video) {
        return hasBadge(video.getArray("badges"));
    }

    private static boolean hasBadge(final JsonArray badges) {
        for (int i = 0; i < badges.size(); i++) {
            final JsonObject entry = badges.getObject(i);
            if (isAiBadge(entry.getObject("metadataBadgeRenderer"))
                    || isAiBadge(entry.getObject("thumbnailBadgeViewModel"))
                    || isAiBadge(entry.getObject("badgeViewModel"))
                    || isAiBadge(entry.getObject("musicInlineBadgeRenderer"))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isAiBadge(final JsonObject badge) {
        if (badge.isEmpty()) {
            return false;
        }
        final String label = badge.getString("label", badge.getString("text", "")).trim();
        return "AI".equals(label) || isAiLabel(label)
                || isAiLabel(badge.getObject("accessibilityData").getString("label"))
                || isAiLabel(badge.getString("accessibilityText"));
    }

    public static boolean fromLockup(final JsonObject metadata, final JsonObject thumbnail) {
        if (hasBadge(metadata)) {
            return true;
        }
        final JsonArray rows = metadata.getObject("metadata").getObject("contentMetadataViewModel")
                .getArray("metadataRows");
        for (int i = 0; i < rows.size(); i++) {
            final JsonArray parts = rows.getObject(i).getArray("metadataParts");
            for (int j = 0; j < parts.size(); j++) {
                if (isAiBadge(parts.getObject(j).getObject("badge").getObject("badgeViewModel"))) {
                    return true;
                }
            }
        }
        final JsonArray overlays = thumbnail.getArray("overlays");
        for (int i = 0; i < overlays.size(); i++) {
            final JsonObject overlay = overlays.getObject(i);
            if (hasBadge(overlay.getObject("thumbnailOverlayBadgeViewModel").getArray("thumbnailBadges"))
                    || hasBadge(overlay.getObject("thumbnailBottomOverlayViewModel"))) {
                return true;
            }
        }
        return false;
    }
}
