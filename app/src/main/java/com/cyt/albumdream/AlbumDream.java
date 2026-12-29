package com.cyt.albumdream;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.service.dreams.DreamService;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The system screensaver. It plays the enabled pictures of the saved albums, in random or album order, with a
 * crossfade and a slow zoom, until any key wakes the TV.
 *
 * The TV never holds the albums: a handful of pictures are fetched ahead (PhotoCache, at most 10 files). With no
 * internet it plays what is cached; with internet it also refreshes the albums' lists, so new pictures join.
 * All state changes run on the single "work" thread; the "pre" thread only downloads ahead.
 */
public class AlbumDream extends DreamService {
    private static final int FADE_MS = 1500;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final ExecutorService pre = Executors.newSingleThreadExecutor();
    private final Random rnd = new Random();

    private FrameLayout root;
    private final ImageView[] views = new ImageView[2];
    private TextView message;
    private int front = 0;
    private volatile boolean running;
    private int screenW, screenH;

    // work-thread state
    private Config cfg = new Config();
    private PhotoCache cache;
    private List<Playlist.Item> queue = new ArrayList<>();
    private int pos = 0;
    private Playlist.Item last;
    private File lastFile;
    private boolean rebuild = true;

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        for (int i = 0; i < 2; i++) {
            ImageView v = new ImageView(this);
            v.setScaleType(ImageView.ScaleType.CENTER_CROP);
            v.setAlpha(0f);
            root.addView(v, new FrameLayout.LayoutParams(-1, -1));
            views[i] = v;
        }
        message = new TextView(this);
        message.setTextColor(Color.argb(160, 255, 255, 255));
        message.setTextSize(24);
        message.setTypeface(Typeface.DEFAULT_BOLD);
        message.setGravity(Gravity.CENTER);
        message.setVisibility(View.GONE);
        root.addView(message, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        DisplayMetrics dm = getResources().getDisplayMetrics();
        screenW = dm.widthPixels;
        screenH = dm.heightPixels;
        int w = Math.max(1280, Math.min(3840, Math.max(screenW, screenH)));
        cache = new PhotoCache(new File(getCacheDir(), "photos"), w, w * 9 / 16);
        running = true;
        // "Play this album" from the app: one-shot, so the next start (idle timeout) plays the ticked albums again.
        android.content.SharedPreferences sp = getSharedPreferences("play", MODE_PRIVATE);
        long until = sp.getLong("until", 0);
        soloId = until > System.currentTimeMillis() ? sp.getString("solo", null) : null;
        sp.edit().remove("solo").remove("until").apply();
        // With internet: bring the album lists up to date, then rebuild the playlist so new pictures join.
        pre.execute(() -> {
            try { Library.refreshAll(AlbumDream.this, Config.load(AlbumDream.this), false); } catch (Exception ignored) { }
            try { work.execute(() -> rebuild = true); } catch (Exception shutDown) { }
        });
        work.execute(this::step);
    }

    @Override
    public void onDreamingStopped() {
        stop();
        super.onDreamingStopped();
    }

    @Override
    public void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    private void stop() {
        running = false;
        main.removeCallbacksAndMessages(null);
        work.shutdownNow();
        pre.shutdownNow();
    }

    // ---- work thread ----

    private volatile String soloId;

    private Playlist.Item next() {
        if (rebuild || pos >= queue.size()) {
            cfg = Config.load(this);
            if (soloId != null) {                 // started from the app for one album: only that one plays
                for (Config.Album a : cfg.albums) a.enabled = a.id.equals(soloId);
            }
            queue =Playlist.order(Library.playlist(this, cfg), cfg.shuffle, rnd, last);
            pos = 0;
            rebuild = false;
        }
        return pos < queue.size() ? queue.get(pos++) : null;
    }

    private void step() {
        if (!running) return;
        Playlist.Item it = next();
        File f = null;
        if (it != null) {
            try {
                f = cache.get(it.base);        // cached, or downloaded now
                last = it;
            } catch (Exception offline) {
                f = null;
            }
        }
        if (f == null) f = anyCached();        // offline (or nothing enabled): play what is on the TV
        Bitmap bmp = f == null ? null : decode(f);
        if (f != null && bmp == null) f.delete();
        if (f != null && bmp != null) { cache.touch(f); lastFile = f; }

        final Bitmap shown = bmp;
        final boolean any = it != null || f != null;
        final boolean configured = cfg.any();
        final long delay = (shown == null ? (any ? 300 : 15000) : Math.max(5, cfg.seconds) * 1000L);
        try {
            main.post(() -> {
                if (!running) return;
                if (shown != null) {
                    message.setVisibility(View.GONE);
                    present(shown);
                } else if (!any) {
                    message.setText(configured
                        ? "No pictures to show.\nCheck the albums are switched on, and that the TV is online."
                        : "No albums yet.\nOpen \"Album Memory Frame\" on this TV and press +.");
                    message.setVisibility(View.VISIBLE);
                    work.execute(() -> rebuild = true);
                }
                main.postDelayed(() -> { if (running) work.execute(this::step); }, delay);
            });
        } catch (Exception shutDown) {
            return;
        }
        if (shown != null) prefetch();
    }

    /** Downloads the next AHEAD pictures in the background, then drops the oldest files beyond KEEP. */
    private void prefetch() {
        final List<Playlist.Item> upcoming = new ArrayList<>();
        for (int i = 0; i < PhotoCache.AHEAD && pos + i < queue.size(); i++) upcoming.add(queue.get(pos + i));
        final Set<String> protect = new HashSet<>();
        for (Playlist.Item u : upcoming) protect.add(cache.fileFor(u.base).getName());
        if (lastFile != null) protect.add(lastFile.getName());
        try {
            pre.execute(() -> {
                for (Playlist.Item u : upcoming) {
                    if (!running) return;
                    try { cache.get(u.base); } catch (Exception offline) { break; }
                }
                cache.trim(protect);
            });
        } catch (Exception shutDown) {
            // The dream ended while this was queued.
        }
    }

    /** A random cached picture other than the one just shown, for when the TV is offline. */
    private File anyCached() {
        List<File> fs = cache.cached();
        if (fs.size() > 1 && lastFile != null) fs.removeIf(x -> x.equals(lastFile));
        return fs.isEmpty() ? null : fs.get(rnd.nextInt(fs.size()));
    }

    // ---- main thread ----

    private void present(Bitmap bmp) {
        final ImageView in = views[1 - front];
        final ImageView out = views[front];
        in.animate().cancel();
        in.setImageBitmap(bmp);
        // Fill the screen, unless that would cut a tall (portrait) picture to a thin strip: then show it whole.
        float shape = (float) bmp.getWidth() / bmp.getHeight();
        float screen = (float) screenW / screenH;
        in.setScaleType(shape < screen * 0.8f ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP);
        in.setScaleX(1f);
        in.setScaleY(1f);
        in.setAlpha(0f);
        in.bringToFront();
        in.animate().alpha(1f).setDuration(FADE_MS).start();
        // A slow push-in for the whole time the picture is up.
        in.animate().scaleX(1.08f).scaleY(1.08f)
            .setDuration(Math.max(5, cfg.seconds) * 1000L + FADE_MS).start();
        out.animate().alpha(0f).setDuration(FADE_MS).start();
        front = 1 - front;
    }

    /** Decodes at about the screen's size so a 4K file does not cost a 4K bitmap. */
    private Bitmap decode(File f) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            int sample = 1;
            while (o.outWidth / (sample * 2) >= screenW && o.outHeight / (sample * 2) >= screenH) sample *= 2;
            BitmapFactory.Options d = new BitmapFactory.Options();
            d.inSampleSize = sample;
            return BitmapFactory.decodeFile(f.getPath(), d);
        } catch (Throwable t) {
            return null;
        }
    }
}
