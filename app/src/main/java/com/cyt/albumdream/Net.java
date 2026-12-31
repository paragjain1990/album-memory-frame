package com.cyt.albumdream;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** The only two network requests the app makes: a Google Photos share page, and a picture from Google's image host. */
final class Net {
    private static final int PAGE_LIMIT = 8 * 1024 * 1024;
    private static final String UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36";

    private Net() {}

    private static HttpURLConnection open(String url, int readMs) throws Exception {
        HttpURLConnection cn = (HttpURLConnection) new URL(url).openConnection();
        cn.setConnectTimeout(10000);
        cn.setReadTimeout(readMs);
        cn.setRequestProperty("User-Agent", UA);
        cn.setRequestProperty("Accept-Language", "en");
        return cn;
    }

    /** The share page's HTML. Only Google Photos share links are requested, and a redirect elsewhere is refused. */
    static String page(String link) throws Exception {
        if (!AlbumParser.isAllowedLink(link)) throw new Exception("not a Google Photos share link");
        HttpURLConnection cn = open(link, 30000);
        try {
            int rc = cn.getResponseCode();
            if (rc == 404 || rc == 410) throw new Exception("This link no longer works. The album may be deleted or no longer shared.");
            if (rc != 200) throw new Exception("HTTP " + rc);
            if (!AlbumParser.isGoogleHost(cn.getURL().getHost())) throw new Exception("redirected off Google Photos");
            try (InputStream in = cn.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    bo.write(buf, 0, n);
                    if (bo.size() > PAGE_LIMIT) throw new Exception("page too large");
                }
                return bo.toString("UTF-8");
            }
        } finally {
            cn.disconnect();
        }
    }

    /** Downloads a picture to dest through a .part file, so a broken download never leaves a half file behind. */
    static void picture(String url, File dest, long maxBytes) throws Exception {
        if (!url.startsWith("https://lh3.googleusercontent.com/pw/")) throw new Exception("not a Google Photos picture address");
        HttpURLConnection cn = open(url, 20000);
        File part = new File(dest.getPath() + ".part");
        try {
            if (cn.getResponseCode() != 200) throw new Exception("HTTP " + cn.getResponseCode());
            try (InputStream in = cn.getInputStream(); FileOutputStream out = new FileOutputStream(part)) {
                byte[] buf = new byte[16384];
                int n;
                long total = 0;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > maxBytes) throw new Exception("picture too large");
                    out.write(buf, 0, n);
                }
            }
            if (part.length() == 0) throw new Exception("empty picture");
            dest.delete();
            if (!part.renameTo(dest)) throw new Exception("rename failed");
        } finally {
            cn.disconnect();
            if (part.exists()) part.delete();
        }
    }
}
