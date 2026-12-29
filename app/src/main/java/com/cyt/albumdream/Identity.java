package com.cyt.albumdream;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.SecureRandom;
import java.util.Locale;

/**
 * Who this TV is and who it trusts: its id and name, the keys of the phones paired with it (at most 20, oldest
 * dropped), and the other TVs it has paired with (id, name, last address, the key that TV gave us).
 */
final class Identity {
    static final int MAX_PHONES = 20;
    static final int MAX_NAME = 30;
    private static final SecureRandom RANDOM = new SecureRandom();

    private Identity() { }

    private static SharedPreferences p(Context c) {
        return c.getApplicationContext().getSharedPreferences("hub", Context.MODE_PRIVATE);
    }

    static String randomHex(int bytes) {
        byte[] b = new byte[bytes];
        RANDOM.nextBytes(b);
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format(Locale.ROOT, "%02x", x));
        return sb.toString();
    }

    static synchronized String id(Context c) {
        String s = p(c).getString("id", null);
        if (s == null) {
            s = randomHex(4);
            p(c).edit().putString("id", s).apply();
        }
        return s;
    }

    static String name(Context c) {
        String n = p(c).getString("name", "");
        return n.isEmpty() ? "TV " + id(c).substring(0, 4) : n;
    }

    static String cleanName(String s) {
        if (s == null) return "";
        s = s.replaceAll("[\\p{Cntrl}<>\"'&]", "").trim();
        return s.length() > MAX_NAME ? s.substring(0, MAX_NAME).trim() : s;
    }

    static void setName(Context c, String name) {
        p(c).edit().putString("name", cleanName(name)).apply();
    }

    // ---- phones ----

    private static JSONArray keys(Context c) {
        try { return new JSONArray(p(c).getString("keys", "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    static synchronized String newKey(Context c) {
        String k = randomHex(16);
        JSONArray old = keys(c), now = new JSONArray();
        int from = Math.max(0, old.length() - (MAX_PHONES - 1));
        for (int i = from; i < old.length(); i++) now.put(old.optString(i));
        now.put(k);
        p(c).edit().putString("keys", now.toString()).apply();
        return k;
    }

    static synchronized boolean validKey(Context c, String k) {
        if (k == null || !k.matches("[0-9a-f]{32}")) return false;
        JSONArray a = keys(c);
        boolean ok = false;
        for (int i = 0; i < a.length(); i++) {
            // compare every entry, so timing does not show which one matched
            ok |= java.security.MessageDigest.isEqual(a.optString(i).getBytes(), k.getBytes());
        }
        return ok;
    }

    static int phoneCount(Context c) { return keys(c).length(); }

    static void forgetPhones(Context c) { p(c).edit().remove("keys").apply(); }

    // ---- other TVs ----

    static synchronized JSONObject peers(Context c) {
        try { return new JSONObject(p(c).getString("peers", "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    static JSONObject peer(Context c, String id) { return peers(c).optJSONObject(id); }

    static synchronized void savePeer(Context c, String id, String name, String host, int port, String key) {
        try {
            JSONObject all = peers(c);
            JSONObject o = all.optJSONObject(id);
            if (o == null) o = new JSONObject();
            if (name != null) o.put("name", name);
            if (host != null) { o.put("host", host); o.put("port", port); }
            if (key != null) o.put("key", key);
            all.put(id, o);
            p(c).edit().putString("peers", all.toString()).apply();
        } catch (Exception ignored) { }
    }

    static synchronized void forgetPeer(Context c, String id) {
        JSONObject all = peers(c);
        all.remove(id);
        p(c).edit().putString("peers", all.toString()).apply();
    }
}
