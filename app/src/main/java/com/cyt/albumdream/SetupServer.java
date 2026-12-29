package com.cyt.albumdream;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A tiny web server for managing the albums from a phone, always on (Hub starts it) while the TV is on the home
 * network. The phone page (res/raw/setup.html) adds, removes and switches albums and pictures, and can manage the
 * other paired TVs through this one.
 *
 * Who may use it:
 *  - A phone is paired once, either by the QR code on the TV (a one-time token valid only while the QR screen is
 *    open) or by a 4-digit code the TV shows on screen. Pairing hands the phone a random key in a cookie
 *    (HttpOnly, SameSite=Strict); the TV keeps up to 20 keys, and "Forget phones" on the TV clears them.
 *  - Every API call needs the key and a custom header (so another web page cannot send it from a browser), or the
 *    one-time token header.
 *  - Only private-network and loopback clients are served, requests are small and time out, and links are checked
 *    by AlbumParser.isAllowedLink before they are saved. It is plain HTTP on the local network, like a printer's
 *    setup page.
 *  - To manage another TV, this one forwards the call to it using the key that TV gave us when the two were paired.
 */
final class SetupServer {
    interface Listener { void onChanged(); }

    private static final int MAX_SMALL = 4 * 1024;
    private static final int MAX_HEAD = 16 * 1024;
    private static final int MAX_BODY = 512 * 1024;
    private static final long PIN_MS = 120_000;

    private final Context ctx;
    private final Listener listener;
    private final ExecutorService pool = Executors.newFixedThreadPool(6);
    private final SecureRandom random = new SecureRandom();
    private volatile boolean running;
    private volatile String token;
    private ServerSocket server;

    private String pin;
    private long pinUntil, lastPinRequest;
    private int pinTries;

    SetupServer(Context ctx, Listener listener) {
        this.ctx = ctx.getApplicationContext();
        this.listener = listener;
    }

    String openToken() { token = Identity.randomHex(16); return token; }
    void closeToken() { token = null; }

    synchronized String pin() { return pin != null && System.currentTimeMillis() < pinUntil ? pin : null; }
    synchronized void cancelPin() { pin = null; }

    /** Starts listening (port 8080 to 8089, or any free port) and returns the port. */
    int start() throws IOException {
        for (int p = 8080; p < 8090 && server == null; p++) {
            try { server = new ServerSocket(p); } catch (IOException busy) { /* try the next */ }
        }
        if (server == null) server = new ServerSocket(0);
        running = true;
        final ServerSocket ss = server;
        Thread t = new Thread(() -> {
            while (running) {
                try {
                    final Socket s = ss.accept();
                    pool.execute(() -> handle(s));
                } catch (IOException e) {
                    if (!running) return;
                }
            }
        }, "album-setup-accept");
        t.setDaemon(true);
        t.start();
        return ss.getLocalPort();
    }

    void stop() {
        running = false;
        try { if (server != null) server.close(); } catch (IOException ignored) { }
        pool.shutdownNow();
    }

    // ---- request handling ----

    private void handle(Socket s) {
        try (Socket sock = s) {
            sock.setSoTimeout(8000);
            if (!privateClient(sock.getInetAddress())) { text(sock, 403, "Local network only."); return; }
            Request r = read(sock.getInputStream());
            if (r == null) { text(sock, 400, "Bad request."); return; }
            Map<String, String> q = form(r.query);
            boolean keyed = Identity.validKey(ctx, keyOf(r));

            if (r.method.equals("GET") && r.path.equals("/")) {
                if (tokenOk(q.get("t"))) page(sock, cookie(Identity.newKey(ctx)));
                else if (keyed) page(sock, "");
                else rawPage(sock, R.raw.pair);
            } else if (r.method.equals("GET") && r.path.equals("/manifest.json")) {
                manifest(sock);
            } else if (r.method.equals("GET") && r.path.equals("/bg.jpg")) {
                background(sock);
            } else if (r.method.equals("GET") && r.path.matches("/icon-(192|512)\\.png")) {
                icon(sock, r.path.contains("512") ? 512 : 192);
            } else if (r.path.startsWith("/api/pair/")) {
                if (!r.method.equals("POST") || !r.loadBody(MAX_SMALL)) { json(sock, 400, error("Bad request.")); return; }
                pair(sock, r);
            } else if (r.path.startsWith("/api/")) {
                boolean authed = (keyed && "1".equals(r.headers.get("x-req"))) || tokenOk(r.headers.get("x-token"));
                if (!authed) { json(sock, 403, error("Not paired with this TV.")); return; }
                if (!r.loadBody(MAX_BODY)) { json(sock, 400, error("Too large.")); return; }
                String tv = q.get("tv");
                if (tv != null && !tv.isEmpty() && !tv.equals(Identity.id(ctx))) proxy(sock, r, tv);
                else api(sock, r, q);
            } else {
                text(sock, 404, "Not found.");
            }
        } catch (Exception ignored) {
            // A dropped or malformed connection: nothing to answer.
        }
    }

    private static String keyOf(Request r) {
        String k = r.headers.get("x-key");
        if (k != null) return k;
        String c = r.headers.get("cookie");
        if (c == null) return null;
        for (String part : c.split(";")) {
            part = part.trim();
            if (part.startsWith("k=")) return part.substring(2);
        }
        return null;
    }

    private static String cookie(String key) {
        return "Set-Cookie: k=" + key + "; Max-Age=31536000; Path=/; HttpOnly; SameSite=Strict\r\n";
    }

    // ---- pairing by code ----

    private void pair(Socket sock, Request r) throws Exception {
        JSONObject b;
        try { b = r.body.isEmpty() ? new JSONObject() : new JSONObject(r.body); }
        catch (Exception e) { json(sock, 400, error("Bad request.")); return; }
        long now = System.currentTimeMillis();
        if (r.path.equals("/api/pair/request")) {
            synchronized (this) {
                if (now - lastPinRequest < 5000) { json(sock, 429, error("Wait a few seconds and try again.")); return; }
                lastPinRequest = now;
                pin = String.format(Locale.ROOT, "%04d", random.nextInt(10000));
                pinUntil = now + PIN_MS;
                pinTries = 0;
            }
            try {
                Intent i = new Intent(ctx, PairActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                ctx.startActivity(i);
            } catch (Exception ignored) { }
            json(sock, 200, new JSONObject().put("ok", true).put("name", Identity.name(ctx)));
        } else if (r.path.equals("/api/pair/confirm")) {
            String code = b.optString("code", "");
            String key = null;
            String err = null;
            synchronized (this) {
                if (pin == null || now > pinUntil) err = "The code has expired. Ask for a new one.";
                else if (!MessageDigest.isEqual(pin.getBytes(), code.getBytes())) {
                    if (++pinTries >= 3) pin = null;
                    err = "Wrong code.";
                } else {
                    pin = null;
                    key = Identity.newKey(ctx);
                }
            }
            if (err != null) { json(sock, 400, error(err)); return; }
            write(sock, "200 OK", "application/json; charset=utf-8",
                new JSONObject().put("ok", true).put("key", key).put("name", Identity.name(ctx)).put("id", Identity.id(ctx)).toString(), cookie(key));
        } else {
            json(sock, 404, error("Not found."));
        }
    }

    // ---- API on this TV ----

    private void api(Socket sock, Request r, Map<String, String> q) throws Exception {
        if (r.method.equals("GET")) {
            switch (r.path) {
                case "/api/state": json(sock, 200, state()); return;
                case "/api/album": json(sock, 200, albumDetail(q.get("id"))); return;
                case "/api/tvs": json(sock, 200, tvs()); return;
                case "/api/export": json(sock, 200, export()); return;
                default: json(sock, 404, error("Not found.")); return;
            }
        }
        if (!r.method.equals("POST")) { json(sock, 400, error("Bad request.")); return; }

        JSONObject b;
        try { b = r.body.isEmpty() ? new JSONObject() : new JSONObject(r.body); }
        catch (Exception e) { json(sock, 400, error("Bad request.")); return; }

        final String[] err = {null};
        switch (r.path) {
            case "/api/add": {
                final String url = b.optString("url", "");
                final Config.Album[] added = {null};
                Config.update(ctx, c -> {
                    added[0] = c.add(url);
                    if (added[0] == null) err[0] = c.lastError;
                });
                if (err[0] == null && added[0] != null) {
                    final Config.Album a = added[0];
                    new Thread(() -> { Library.refresh(ctx, a, true); listener.onChanged(); }, "album-add-fetch").start();
                }
                break;
            }
            case "/api/remove": {
                final String id = b.optString("id", "");
                final boolean[] gone = {false};
                Config.update(ctx, c -> gone[0] = c.remove(id));
                if (gone[0]) Library.delete(ctx, id);
                break;
            }
            case "/api/album": {
                final String id = b.optString("id", "");
                final boolean on = b.optBoolean("enabled", true);
                Config.update(ctx, c -> { Config.Album a = c.find(id); if (a != null) a.enabled = on; });
                break;
            }
            case "/api/photo": {
                final String id = b.optString("id", "");
                final String key = b.optString("key", "");
                final boolean on = b.optBoolean("enabled", true);
                if (!key.matches("[0-9a-f]{20}")) { err[0] = "Bad picture."; break; }
                Config.update(ctx, c -> {
                    Config.Album a = c.find(id);
                    if (a == null) return;
                    if (on) a.excluded.remove(key);
                    else if (a.excluded.size() < Config.MAX_EXCLUDED) a.excluded.add(key);
                });
                break;
            }
            case "/api/photos": {                      // all pictures of an album on, or all off
                final String id = b.optString("id", "");
                final boolean on = b.optBoolean("enabled", true);
                final List<String> bases = Library.items(ctx, id);
                Config.update(ctx, c -> {
                    Config.Album a = c.find(id);
                    if (a == null) return;
                    a.excluded.clear();
                    if (!on) for (String base : bases) if (a.excluded.size() < Config.MAX_EXCLUDED) a.excluded.add(Config.key(base));
                });
                break;
            }
            case "/api/settings": {
                final int secs = b.optInt("seconds", 20);
                final boolean shuf = b.optBoolean("shuffle", true);
                final boolean hasHours = b.has("refreshHours");
                final int hours = Config.cleanHours(b.optInt("refreshHours", 2));
                Config.update(ctx, c -> { c.seconds = Math.max(5, Math.min(3600, secs)); c.shuffle = shuf; if (hasHours) c.refreshHours = hours; });
                break;
            }
            case "/api/refresh": {
                new Thread(() -> { Library.refreshAll(ctx, Config.load(ctx), true); listener.onChanged(); }, "album-refresh").start();
                break;
            }
            case "/api/name": {
                String n = Identity.cleanName(b.optString("name", ""));
                if (n.isEmpty()) { err[0] = "Give the TV a name."; break; }
                Identity.setName(ctx, n);
                Hub.announce();
                break;
            }
            case "/api/import": {
                importAlbums(b);
                break;
            }
            case "/api/tv/pair-request": {
                Hub.Found f = Hub.found.get(b.optString("tv", ""));
                if (f == null) { err[0] = "That TV is not on the network right now."; break; }
                int[] st = {0};
                String res = http("POST", "http://" + f.host + ":" + f.port + "/api/pair/request", "{}", null, st);
                if (st[0] != 200) err[0] = errorOf(res, "That TV did not answer.");
                break;
            }
            case "/api/tv/pair-confirm": {
                Hub.Found f = Hub.found.get(b.optString("tv", ""));
                if (f == null) { err[0] = "That TV is not on the network right now."; break; }
                int[] st = {0};
                String res = http("POST", "http://" + f.host + ":" + f.port + "/api/pair/confirm",
                    new JSONObject().put("code", b.optString("code", "")).toString(), null, st);
                if (st[0] != 200) { err[0] = errorOf(res, "That TV did not answer."); break; }
                JSONObject ok = new JSONObject(res);
                Identity.savePeer(ctx, f.id, f.name, f.host, f.port, ok.optString("key", ""));
                break;
            }
            case "/api/tv/forget": {
                Identity.forgetPeer(ctx, b.optString("tv", ""));
                break;
            }
            default:
                json(sock, 404, error("Not found."));
                return;
        }
        listener.onChanged();
        if (err[0] != null) { json(sock, 400, error(err[0])); return; }
        if (r.path.startsWith("/api/tv/")) json(sock, 200, tvs()); else json(sock, 200, state());
    }

    private void importAlbums(JSONObject b) throws Exception {
        final JSONArray arr = b.optJSONArray("albums");
        if (arr == null) return;
        final List<String> removed = new java.util.ArrayList<>();
        final int secs = b.optInt("seconds", 0);
        final boolean hasShuffle = b.has("shuffle");
        final boolean shuf = b.optBoolean("shuffle", true);
        final boolean hasHours = b.has("refreshHours");
        final int hours = Config.cleanHours(b.optInt("refreshHours", 2));
        Config.update(ctx, c -> {
            Set<String> keep = new HashSet<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject j = arr.optJSONObject(i);
                if (j == null) continue;
                String url = j.optString("url", "");
                Config.Album a = c.find(Config.idOf(url));
                if (a == null) a = c.add(url);
                if (a == null) continue;
                a.enabled = j.optBoolean("enabled", true);
                a.excluded.clear();
                JSONArray ex = j.optJSONArray("excluded");
                for (int k = 0; ex != null && k < ex.length() && a.excluded.size() < Config.MAX_EXCLUDED; k++) {
                    String key = ex.optString(k);
                    if (key.matches("[0-9a-f]{20}")) a.excluded.add(key);
                }
                keep.add(a.id);
            }
            for (Config.Album a : new java.util.ArrayList<>(c.albums)) {
                if (!keep.contains(a.id)) { c.remove(a.id); removed.add(a.id); }
            }
            if (secs >= 5) c.seconds = Math.min(3600, secs);
            if (hasShuffle) c.shuffle = shuf;
            if (hasHours) c.refreshHours = hours;
        });
        for (String id : removed) Library.delete(ctx, id);
        new Thread(() -> { Library.refreshAll(ctx, Config.load(ctx), false); listener.onChanged(); }, "album-import-fetch").start();
    }

    JSONObject export() throws Exception {
        Config c = Config.load(ctx);
        JSONArray arr = new JSONArray();
        for (Config.Album a : c.albums) {
            arr.put(new JSONObject().put("url", a.url).put("enabled", a.enabled).put("excluded", new JSONArray(a.excluded)));
        }
        return new JSONObject().put("albums", arr).put("seconds", c.seconds).put("shuffle", c.shuffle).put("refreshHours", c.refreshHours);
    }

    JSONObject tvs() throws Exception {
        JSONArray arr = new JSONArray();
        arr.put(new JSONObject().put("id", Identity.id(ctx)).put("name", Identity.name(ctx)).put("self", true).put("paired", true).put("online", true));
        JSONObject peers = Identity.peers(ctx);
        java.util.Iterator<String> it = peers.keys();
        while (it.hasNext()) {
            String id = it.next();
            JSONObject p = peers.getJSONObject(id);
            Hub.Found f = Hub.found.get(id);
            arr.put(new JSONObject().put("id", id).put("name", f != null ? f.name : p.optString("name", "TV " + id.substring(0, 4)))
                .put("self", false).put("paired", true).put("online", f != null));
        }
        for (Hub.Found f : Hub.found.values()) {
            if (peers.has(f.id)) continue;
            arr.put(new JSONObject().put("id", f.id).put("name", f.name).put("self", false).put("paired", false).put("online", true));
        }
        return new JSONObject().put("tvs", arr).put("me", Identity.id(ctx));
    }

    JSONObject state() throws Exception {
        Config c = Config.load(ctx);
        JSONObject o = new JSONObject();
        JSONArray arr = new JSONArray();
        for (Config.Album a : c.albums) {
            JSONObject m = Library.meta(ctx, a.id);
            JSONObject j = new JSONObject();
            j.put("id", a.id);
            j.put("title", m.optString("title", ""));
            j.put("enabled", a.enabled);
            j.put("count", m.optInt("count", 0));
            j.put("off", a.excluded.size());
            j.put("cover", m.optString("cover", ""));
            String status = Library.fetching.contains(a.id) ? "fetching" : Library.errors.containsKey(a.id) ? "error"
                : m.optInt("count", 0) > 0 ? "ok" : "fetching";
            j.put("status", status);
            if (Library.errors.containsKey(a.id)) j.put("error", Library.errors.get(a.id));
            arr.put(j);
        }
        o.put("albums", arr);
        o.put("seconds", c.seconds);
        o.put("shuffle", c.shuffle);
        o.put("refreshHours", c.refreshHours);
        o.put("max", Config.MAX_ALBUMS);
        o.put("id", Identity.id(ctx));
        o.put("name", Identity.name(ctx));
        return o;
    }

    JSONObject albumDetail(String id) throws Exception {
        Config c = Config.load(ctx);
        Config.Album a = id == null ? null : c.find(id);
        JSONObject o = new JSONObject();
        if (a == null) return error("No such album.");
        JSONArray items = new JSONArray();
        for (String base : Library.items(ctx, id)) {
            JSONObject it = new JSONObject();
            String key = Config.key(base);
            it.put("k", key);
            it.put("b", base);
            it.put("on", !a.excluded.contains(key));
            items.put(it);
        }
        o.put("title", Library.meta(ctx, id).optString("title", ""));
        o.put("items", items);
        return o;
    }

    private static JSONObject error(String msg) {
        try { return new JSONObject().put("error", msg); } catch (Exception e) { return new JSONObject(); }
    }

    private static String errorOf(String body, String fallback) {
        try { return new JSONObject(body).optString("error", fallback); } catch (Exception e) { return fallback; }
    }

    // ---- other TVs ----

    /** Sends the call on to another paired TV with the key that TV gave us, and relays the answer. */
    private void proxy(Socket sock, Request r, String tvId) throws Exception {
        JSONObject peer = Identity.peer(ctx, tvId);
        String path = r.path;
        if (peer == null || peer.optString("key", "").isEmpty()) { json(sock, 404, error("That TV is not paired.")); return; }
        if (path.startsWith("/api/pair") || path.startsWith("/api/tv/")) { json(sock, 400, error("Bad request.")); return; }
        String host = peer.optString("host", "");
        if (!host.matches("\\d{1,3}(\\.\\d{1,3}){3}") || !privateClient(InetAddress.getByName(host))) {
            json(sock, 502, error("That TV is not reachable.")); return;
        }
        StringBuilder qs = new StringBuilder();
        for (String part : r.query.split("&")) {
            if (part.isEmpty() || part.startsWith("tv=")) continue;
            qs.append(qs.length() == 0 ? "?" : "&").append(part);
        }
        int[] st = {0};
        String res;
        try {
            res = http(r.method, "http://" + host + ":" + peer.optInt("port", 8080) + path + qs,
                r.method.equals("POST") ? r.body : null, peer.getString("key"), st);
        } catch (IOException offline) {
            json(sock, 502, error("That TV is not reachable.")); return;
        }
        write(sock, statusLine(st[0]), "application/json; charset=utf-8", res, "");
    }

    private static String http(String method, String url, String body, String key, int[] status) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(3000);
        c.setReadTimeout(20000);
        c.setRequestMethod(method);
        c.setRequestProperty("X-Req", "1");
        if (key != null) c.setRequestProperty("X-Key", key);
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
        }
        status[0] = c.getResponseCode();
        InputStream in = status[0] >= 400 ? c.getErrorStream() : c.getInputStream();
        if (in == null) return "{}";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0 && out.size() < 2 * 1024 * 1024) out.write(buf, 0, n);
        return out.toString("UTF-8");
    }

    // ---- pages ----

    private void page(Socket sock, String extra) throws Exception {
        String nonce = Identity.randomHex(12);
        String html;
        try (InputStream in = ctx.getResources().openRawResource(R.raw.setup)) { html = Config.readAll(in); }
        html = html.replace("{{NONCE}}", nonce).replace("{{TVNAME}}", esc(Identity.name(ctx)));
        write(sock, "200 OK", "text/html; charset=utf-8", html, extra + csp(nonce));
    }

    private void rawPage(Socket sock, int res) throws Exception {
        String nonce = Identity.randomHex(12);
        String html;
        try (InputStream in = ctx.getResources().openRawResource(res)) { html = Config.readAll(in); }
        html = html.replace("{{NONCE}}", nonce).replace("{{TVNAME}}", esc(Identity.name(ctx)));
        write(sock, "200 OK", "text/html; charset=utf-8", html, csp(nonce));
    }

    private static String csp(String nonce) {
        return "Content-Security-Policy: default-src 'none'; img-src 'self' https://lh3.googleusercontent.com data:; "
            + "style-src 'unsafe-inline'; script-src 'nonce-" + nonce + "'; connect-src 'self'; manifest-src 'self'; "
            + "form-action 'none'; base-uri 'none'; frame-ancestors 'none'\r\n";
    }

    private void manifest(Socket sock) throws Exception {
        String name = Identity.name(ctx);
        JSONObject m = new JSONObject()
            .put("name", "Album Memory Frame: " + name).put("short_name", name.length() > 12 ? name.substring(0, 12) : name)
            .put("start_url", "/").put("scope", "/").put("display", "standalone")
            .put("background_color", "#15171c").put("theme_color", "#1d2027")
            .put("icons", new JSONArray()
                .put(new JSONObject().put("src", "/icon-192.png").put("sizes", "192x192").put("type", "image/png"))
                .put(new JSONObject().put("src", "/icon-512.png").put("sizes", "512x512").put("type", "image/png")));
        write(sock, "200 OK", "application/manifest+json; charset=utf-8", m.toString(), "");
    }

    /** The TV's current background picture, so the phone page matches the TV. Not private: it is only a landscape. */
    private void background(Socket sock) throws Exception {
        byte[] b = Backdrop.currentJpeg(ctx);
        String head = "HTTP/1.1 200 OK\r\nContent-Type: image/jpeg\r\nContent-Length: " + b.length
            + "\r\nConnection: close\r\nCache-Control: no-cache\r\nX-Content-Type-Options: nosniff\r\n\r\n";
        OutputStream os = sock.getOutputStream();
        os.write(head.getBytes(StandardCharsets.ISO_8859_1));
        os.write(b);
        os.flush();
    }

    private void icon(Socket sock, int size) throws Exception {
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bmp);
        cv.drawColor(Color.rgb(30, 34, 46));
        Drawable d = ctx.getDrawable(R.drawable.icon);
        d.setBounds(0, 0, size, size);        // full square: the phone rounds or masks it itself
        d.draw(cv);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
        byte[] b = out.toByteArray();
        String head = "HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: " + b.length
            + "\r\nConnection: close\r\nCache-Control: max-age=3600\r\nX-Content-Type-Options: nosniff\r\n\r\n";
        OutputStream os = sock.getOutputStream();
        os.write(head.getBytes(StandardCharsets.ISO_8859_1));
        os.write(b);
        os.flush();
    }

    // ---- low-level HTTP ----

    private static final class Request {
        String method, path, query = "";
        String body = "";
        int len;
        InputStream in;
        final Map<String, String> headers = new HashMap<>();

        /** Reads the body if it is no larger than max (so a stranger cannot make us read a lot). */
        boolean loadBody(int max) throws IOException {
            if (len > max) return false;
            byte[] b = new byte[len];
            int got = 0;
            while (got < len) {
                int n = in.read(b, got, len - got);
                if (n < 0) return false;
                got += n;
            }
            body = new String(b, StandardCharsets.UTF_8);
            return true;
        }
    }

    private static Request read(InputStream raw) throws IOException {
        BufferedInputStream in = new BufferedInputStream(raw, 4096);
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        int state = 0, b;
        while (state < 4 && (b = in.read()) >= 0) {
            head.write(b);
            if (head.size() > MAX_HEAD) return null;
            state = (b == '\r' && (state == 0 || state == 2)) ? state + 1 : (b == '\n' && (state == 1 || state == 3)) ? state + 1 : 0;
        }
        if (state < 4) return null;
        String[] lines = head.toString("ISO-8859-1").split("\r\n");
        String[] first = lines[0].split(" ");
        if (first.length < 2) return null;
        Request r = new Request();
        r.method = first[0];
        if (!r.method.equals("GET") && !r.method.equals("POST")) return null;
        String target = first[1];
        int qm = target.indexOf('?');
        r.path = qm < 0 ? target : target.substring(0, qm);
        if (qm >= 0) r.query = target.substring(qm + 1);
        for (int i = 1; i < lines.length; i++) {
            int c = lines[i].indexOf(':');
            if (c <= 0) continue;
            String name = lines[i].substring(0, c).trim().toLowerCase(Locale.ROOT);
            String val = lines[i].substring(c + 1).trim();
            r.headers.put(name, val);
            if (name.equals("content-length")) {
                try { r.len = Integer.parseInt(val); } catch (NumberFormatException e) { return null; }
            }
        }
        if (r.len < 0) return null;
        r.in = in;
        return r;
    }

    static Map<String, String> form(String s) {
        Map<String, String> m = new HashMap<>();
        if (s == null || s.isEmpty()) return m;
        for (String part : s.split("&")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            try {
                m.put(URLDecoder.decode(part.substring(0, eq), "UTF-8"), URLDecoder.decode(part.substring(eq + 1), "UTF-8"));
            } catch (Exception ignored) { }
        }
        return m;
    }

    private boolean tokenOk(String given) {
        String t = token;
        if (given == null || t == null) return false;
        return MessageDigest.isEqual(given.getBytes(StandardCharsets.UTF_8), t.getBytes(StandardCharsets.UTF_8));
    }

    /** Loopback, link-local, 10/8, 172.16/12, 192.168/16 and IPv6 unique-local: a home network, not the internet. */
    static boolean privateClient(InetAddress a) {
        if (a == null) return false;
        if (a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress()) return true;
        byte[] b = a.getAddress();
        return b.length == 16 && (b[0] & 0xfe) == 0xfc;
    }

    static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }

    private static String statusLine(int code) {
        switch (code) {
            case 200: return "200 OK";
            case 400: return "400 Bad Request";
            case 403: return "403 Forbidden";
            case 404: return "404 Not Found";
            case 429: return "429 Too Many Requests";
            case 502: return "502 Bad Gateway";
            default: return code + " Error";
        }
    }

    private static void text(Socket s, int code, String body) throws IOException {
        write(s, statusLine(code), "text/plain; charset=utf-8", body, "");
    }

    private static void json(Socket s, int code, JSONObject o) throws IOException {
        write(s, statusLine(code), "application/json; charset=utf-8", o.toString(), "");
    }

    private static void write(Socket s, String status, String type, String body, String extra) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        OutputStream out = s.getOutputStream();
        String head = "HTTP/1.1 " + status + "\r\nContent-Type: " + type + "\r\nContent-Length: " + b.length
            + "\r\nConnection: close\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nX-Frame-Options: DENY"
            + "\r\nX-Content-Type-Options: nosniff\r\n" + extra + "\r\n";
        out.write(head.getBytes(StandardCharsets.ISO_8859_1));
        out.write(b);
        out.flush();
    }
}
