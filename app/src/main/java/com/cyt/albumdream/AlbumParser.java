package com.cyt.albumdream;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure string work on a Google Photos shared-album page: which links are accepted, which picture addresses
 * the page holds, and the album's title. Google has no supported way to list a shared album, so this reads
 * the public share page and can stop working if Google changes it; Sync keeps the last good copy when it does.
 */
final class AlbumParser {

    private AlbumParser() {}

    /** Picture bases in a share page: https://lh3.googleusercontent.com/pw/<id>, sized by a "=w..-h.." suffix. */
    private static final Pattern PHOTO = Pattern.compile("https://lh3\\.googleusercontent\\.com/pw/[A-Za-z0-9_-]{20,}");
    private static final Pattern TITLE = Pattern.compile("<meta property=\"og:title\" content=\"([^\"]*)\"");

    /** Only https links on Google Photos' own hosts: nothing else is ever requested for an album link. */
    static boolean isAllowedLink(String link) {
        if (link == null) return false;
        try {
            URI u = new URI(link.trim());
            if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null) return false;
            String h = u.getHost().toLowerCase(Locale.ROOT);
            return h.equals("photos.app.goo.gl") || h.equals("photos.google.com");
        } catch (Exception e) {
            return false;
        }
    }

    /** True for a host a share link may redirect to. */
    static boolean isGoogleHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.ROOT);
        return h.equals("photos.google.com") || h.equals("photos.app.goo.gl") || h.equals("goo.gl");
    }

    /**
     * One entry of the album's item list in the page data: ["AF1Qip..id", ["https://lh3.../pw/..base", width, height, ...
     * Reading these (and not every picture address on the page) leaves out the cover's duplicate and thumbnails.
     */
    private static final Pattern ITEM = Pattern.compile(
        "\\[\"AF1Qip[A-Za-z0-9_-]+\",\\[\"(https://lh3\\.googleusercontent\\.com/pw/[A-Za-z0-9_-]{20,})\",(\\d+),(\\d+)");

    /** The distinct picture bases of the album, in album order. */
    static List<String> photoBases(String html) {
        List<Photo> p = photos(html);
        List<String> out = new ArrayList<>();
        for (Photo x : p) out.add(x.base);
        return out;
    }

    /** A picture's address base and its original size (0 when the page did not say). */
    static final class Photo {
        final String base;
        final int width, height;
        Photo(String base, int width, int height) { this.base = base; this.width = width; this.height = height; }
    }

    static List<Photo> photos(String html) {
        List<Photo> out = new ArrayList<>();
        if (html == null) return out;
        // Data inside the page's scripts escapes slashes and equals signs.
        String s = html.replace("\\/", "/").replace("\\u003d", "=").replace("\\u0026", "&");
        Set<String> seen = new LinkedHashSet<>();
        Matcher m = ITEM.matcher(s);
        while (m.find()) {
            if (!seen.add(m.group(1))) continue;
            out.add(new Photo(m.group(1), parseInt(m.group(2)), parseInt(m.group(3))));
        }
        if (!out.isEmpty()) return out;
        // Page layout changed: fall back to every picture address on the page.
        m = PHOTO.matcher(s);
        while (m.find()) if (seen.add(m.group())) out.add(new Photo(m.group(), 0, 0));
        return out;
    }

    private static int parseInt(String v) {
        try { return Integer.parseInt(v); } catch (NumberFormatException e) { return 0; }
    }

    static String title(String html) {
        if (html == null) return "";
        Matcher m = TITLE.matcher(html);
        if (!m.find()) return "";
        return m.group(1).replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").trim();
    }

    /** The address of a picture at a size: Google scales to fit inside w by h. */
    static String sized(String base, int w, int h) {
        return base + "=w" + w + "-h" + h;
    }
}
