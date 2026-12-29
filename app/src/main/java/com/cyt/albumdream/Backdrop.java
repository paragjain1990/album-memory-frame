package com.cyt.albumdream;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * The picture behind the TV screen and the phone page: one of the bundled backgrounds, and a new one each time
 * the app is opened. The TV and the phone page always show the same one (the phone page asks the TV for it).
 */
final class Backdrop {
    /** Named directly, so the release build's resource shrinker keeps all of them. */
    private static final int[] PICTURES = {
        R.drawable.bg_0, R.drawable.bg_1, R.drawable.bg_2, R.drawable.bg_3, R.drawable.bg_4, R.drawable.bg_5, R.drawable.bg_6};
    static final int COUNT = PICTURES.length;
    private static final String PREFS = "play", KEY = "bg";

    private Backdrop() {}

    /** The picture after number i, wrapping round (and fixing a stored number that is out of range). */
    static int next(int i, int count) {
        return Math.floorMod(i + 1, count);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Which picture is showing now. */
    static int index(Context c) {
        return Math.floorMod(prefs(c).getInt(KEY, 0), COUNT);
    }

    /** Called when someone opens the app: the next picture becomes the current one. */
    static synchronized void advance(Context c) {
        prefs(c).edit().putInt(KEY, next(index(c), COUNT)).apply();
    }

    /** The current picture, decoded at 16-bit colour to stay small on a 1 GB TV; null if it cannot be read. */
    static Bitmap current(Context c) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeResource(c.getResources(), PICTURES[index(c)], o);
        } catch (Throwable t) {
            return null;
        }
    }

    /** The current picture as JPEG bytes, for the phone page. */
    static byte[] currentJpeg(Context c) throws Exception {
        try (InputStream in = c.getResources().openRawResource(PICTURES[index(c)])) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }
}
