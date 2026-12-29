package com.cyt.albumdream;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * albums.json in the app's own folder (Android/data/com.cyt.albumdream/files): the saved albums (share link, on or
 * off, pictures switched off), seconds per picture and shuffle. The setup page and the TV screen write it.
 * The first version kept three fixed links and an "active" number; parse() still reads that and converts it.
 */
final class Config {
    static final int MAX_ALBUMS = 150;
    static final int MAX_EXCLUDED = 5000;

    static final class Album {
        final String id;
        final String url;
        boolean enabled = true;
        /** Picture keys (see key()) switched off in this album. */
        final Set<String> excluded = new LinkedHashSet<>();

        Album(String url) {
            this.url = url;
            this.id = idOf(url);
        }
    }

    final List<Album> albums = new ArrayList<>();
    int seconds = 20;
    boolean shuffle = true;
    /** How often the albums' lists are re-read from Google Photos: 1, 2 or 4 hours. */
    int refreshHours = 2;
    static final int[] REFRESH_HOURS = {1, 2, 4};

    static int cleanHours(int h) {
        for (int x : REFRESH_HOURS) if (x == h) return h;
        return 2;
    }

    /** Why the last add() refused. */
    String lastError = "";

    static File dir(Context c) {
        File d = c.getExternalFilesDir(null);
        if (d == null) d = c.getFilesDir();
        return d;
    }

    static File file(Context c) {
        return new File(dir(c), "albums.json");
    }

    static Config load(Context c) {
        File f = file(c);
        if (!f.isFile() || f.length() > 2 * 1024 * 1024) return new Config();
        try (InputStream in = new FileInputStream(f)) {
            return parse(readAll(in));
        } catch (Exception e) {
            return new Config();
        }
    }

    static Config parse(String json) {
        Config cfg = new Config();
        try {
            JSONObject o = new JSONObject(json);
            JSONArray a = o.optJSONArray("albums");
            int legacyActive = o.optInt("active", 0);
            for (int i = 0; a != null && i < a.length() && cfg.albums.size() < MAX_ALBUMS; i++) {
                Object item = a.get(i);
                if (item instanceof String) {                     // first version: three links and "active"
                    String link = ((String) item).trim();
                    if (!AlbumParser.isAllowedLink(link) || cfg.find(idOf(link)) != null) continue;
                    Album al = new Album(link);
                    al.enabled = legacyActive == 0 || legacyActive == i + 1;
                    cfg.albums.add(al);
                } else if (item instanceof JSONObject) {
                    JSONObject j = (JSONObject) item;
                    String link = j.optString("url", "").trim();
                    if (!AlbumParser.isAllowedLink(link) || cfg.find(idOf(link)) != null) continue;
                    Album al = new Album(link);
                    al.enabled = j.optBoolean("enabled", true);
                    JSONArray ex = j.optJSONArray("excluded");
                    for (int k = 0; ex != null && k < ex.length() && al.excluded.size() < MAX_EXCLUDED; k++) {
                        String key = ex.optString(k, "");
                        if (key.matches("[0-9a-f]{20}")) al.excluded.add(key);
                    }
                    cfg.albums.add(al);
                }
            }
            cfg.seconds = Math.max(5, Math.min(3600, o.optInt("seconds", 20)));
            cfg.shuffle = o.optBoolean("shuffle", true);
            cfg.refreshHours = cleanHours(o.optInt("refreshHours", 2));
        } catch (Exception ignored) {
            // A broken file is the same as no file: nothing configured.
        }
        return cfg;
    }

    String toJson() {
        try {
            JSONObject o = new JSONObject();
            JSONArray a = new JSONArray();
            for (Album al : albums) {
                JSONObject j = new JSONObject();
                j.put("url", al.url);
                j.put("enabled", al.enabled);
                j.put("excluded", new JSONArray(al.excluded));
                a.put(j);
            }
            o.put("albums", a);
            o.put("seconds", seconds);
            o.put("shuffle", shuffle);
            o.put("refreshHours", refreshHours);
            return o.toString(2);
        } catch (Exception e) {
            return "{}";
        }
    }

    void save(Context c) throws IOException {
        File tmp = new File(dir(c), "albums.json.tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(toJson().getBytes(StandardCharsets.UTF_8));
        }
        if (!tmp.renameTo(file(c))) {
            file(c).delete();
            if (!tmp.renameTo(file(c))) throw new IOException("could not replace albums.json");
        }
    }

    interface Edit { void apply(Config c); }

    /** Load, change and save under one lock, so the TV screen and the phone page never overwrite each other. */
    static synchronized Config update(Context c, Edit e) throws IOException {
        Config cfg = load(c);
        e.apply(cfg);
        cfg.save(c);
        return cfg;
    }

    boolean any() {
        return !albums.isEmpty();
    }

    Album find(String id) {
        for (Album a : albums) if (a.id.equals(id)) return a;
        return null;
    }

    /** Adds an album; null when the link is refused, already saved, or the list is full (reason in lastError). */
    Album add(String link) {
        link = link == null ? "" : link.trim();
        if (!AlbumParser.isAllowedLink(link)) {
            lastError = "That is not a Google Photos share link. Copy it from Google Photos (Share, Create link) and paste "
                + "it whole; it starts with https://photos.app.goo.gl/ or https://photos.google.com/.";
            return null;
        }
        if (find(idOf(link)) != null) { lastError = "That album is already in the list."; return null; }
        if (albums.size() >= MAX_ALBUMS) { lastError = "The list is full (" + MAX_ALBUMS + " albums)."; return null; }
        Album a = new Album(link);
        albums.add(a);
        return a;
    }

    boolean remove(String id) {
        Album a = find(id);
        return a != null && albums.remove(a);
    }

    /** A short stable name for a link: the album's folder and the key of its entry. */
    static String idOf(String url) {
        return sha1hex(url, 6);
    }

    /** A short stable name for a picture (its address base): cache file names and switching pictures off. */
    static String key(String base) {
        return sha1hex(base, 10);
    }

    private static String sha1hex(String s, int bytes) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < bytes; i++) sb.append(String.format("%02x", d[i]));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        return bo.toString("UTF-8");
    }
}
