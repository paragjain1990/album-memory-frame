package com.cyt.albumdream;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What the TV knows about each saved album, without the pictures: files/albums/<id>/meta.json (title, picture
 * addresses, when fetched) and cover.jpg (a small thumbnail for the TV grid). A few KB per album. The pictures
 * themselves are fetched one by one as they are shown (PhotoCache).
 * A failed refresh keeps what was stored, so an offline TV still has its lists.
 */
final class Library {
    /** How old an album's list may be before it is re-read: the "Auto-refresh" setting, 1, 2 or 4 hours. */
    static long staleMs(Context c) {
        return Config.load(c).refreshHours * 3600L * 1000;
    }
    static final int MAX_ITEMS = 2000;

    /** Albums being fetched now, and the last error per album: shown on the setup page and the TV. */
    static final Set<String> fetching = ConcurrentHashMap.newKeySet();
    static final Map<String, String> errors = new ConcurrentHashMap<>();
    private static final Object LOCK = new Object();

    private Library() {}

    static File albumDir(Context c, String id) {
        File d = new File(new File(Config.dir(c), "albums"), id);
        d.mkdirs();
        return d;
    }

    static File cover(Context c, String id) {
        return new File(albumDir(c, id), "cover.jpg");
    }

    static JSONObject meta(Context c, String id) {
        File f = new File(albumDir(c, id), "meta.json");
        try (InputStream in = new FileInputStream(f)) {
            return new JSONObject(Config.readAll(in));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /** The picture list lives in its own file, so reading every album's title for the TV grid stays cheap. */
    static List<String> items(Context c, String id) {
        List<String> out = new ArrayList<>();
        JSONArray a = null;
        try (InputStream in = new FileInputStream(new File(albumDir(c, id), "items.json"))) {
            a = new JSONArray(Config.readAll(in));
        } catch (Exception ignored) { }
        for (int i = 0; a != null && i < a.length(); i++) out.add(a.optString(i));
        return out;
    }

    /** The first version kept whole albums in folders 1 to 3; the TV no longer holds albums, so those go. */
    static void cleanLegacy(Context c) {
        File root = new File(Config.dir(c), "albums");
        for (String n : new String[]{"1", "2", "3"}) {
            File d = new File(root, n);
            File[] fs = d.listFiles();
            if (fs != null) for (File f : fs) f.delete();
            d.delete();
        }
    }

    static void delete(Context c, String id) {
        File[] fs = albumDir(c, id).listFiles();
        if (fs != null) for (File f : fs) f.delete();
        albumDir(c, id).delete();
        errors.remove(id);
    }

    /** Fetches one album's page and stores its list, title and cover. Returns an error text, or null when it worked. */
    static String refresh(Context c, Config.Album a, boolean force) {
        synchronized (LOCK) {
            JSONObject old = meta(c, a.id);
            boolean fresh = System.currentTimeMillis() - old.optLong("fetched", 0) < staleMs(c) && old.optInt("count", 0) > 0;
            if (!force && fresh) return null;
            fetching.add(a.id);
            try {
                String html = Net.page(a.url);
                List<AlbumParser.Photo> photos = AlbumParser.photos(html);
                if (photos.isEmpty()) throw new Exception("no pictures found on the share page");
                JSONArray items = new JSONArray();
                for (AlbumParser.Photo p : photos) {
                    if (items.length() >= MAX_ITEMS) break;
                    items.put(p.base);
                }
                String first = photos.get(0).base;
                File cv = cover(c, a.id);
                if (!cv.isFile() || !first.equals(old.optString("cover"))) {
                    try { Net.picture(AlbumParser.sized(first, 480, 320) + "-c", cv, 2L * 1024 * 1024); } catch (Exception ignored) { }
                }
                JSONObject m = new JSONObject();
                m.put("title", AlbumParser.title(html));
                m.put("count", items.length());
                m.put("fetched", System.currentTimeMillis());
                m.put("cover", first);
                try (FileOutputStream out = new FileOutputStream(new File(albumDir(c, a.id), "items.json"))) {
                    out.write(items.toString().getBytes("UTF-8"));
                }
                try (FileOutputStream out = new FileOutputStream(new File(albumDir(c, a.id), "meta.json"))) {
                    out.write(m.toString().getBytes("UTF-8"));
                }
                errors.remove(a.id);
                return null;
            } catch (Exception e) {
                String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                errors.put(a.id, msg);
                return msg;
            } finally {
                fetching.remove(a.id);
            }
        }
    }

    /** Refreshes every album whose list is older than the auto-refresh time (or all, with force). */
    static void refreshAll(Context c, Config cfg, boolean force) {
        for (Config.Album a : cfg.albums) refresh(c, a, force);
    }

    /** The pictures to play: every enabled album's list, minus the pictures switched off. */
    static List<Playlist.Item> playlist(Context c, Config cfg) {
        java.util.Map<String, List<String>> by = new java.util.LinkedHashMap<>();
        for (Config.Album a : cfg.albums) if (a.enabled) by.put(a.id, items(c, a.id));
        return Playlist.build(cfg, by);
    }
}
