package com.cyt.albumdream;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;

/**
 * Small drawn pictures for the first-run guide, one per step, in the app's glass colours. Drawn on a 440 x 240
 * canvas that is scaled to the view.
 */
final class GuideArt extends View {
    static final int STEPS = 7;
    private static final int W = 440, H = 240;
    private static final int[] TILE = {0xFF1D9E75, 0xFFEF9F27, 0xFF7F77DD, 0xFFD85A30, 0xFF378ADD, 0xFFD4537E};

    private int step;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    GuideArt(Context c) { super(c); }

    void setStep(int s) { step = s; invalidate(); }

    @Override
    protected void onDraw(Canvas c) {
        float s = Math.min(getWidth() / (float) W, getHeight() / (float) H);
        c.translate((getWidth() - W * s) / 2f, (getHeight() - H * s) / 2f);
        c.scale(s, s);
        switch (step) {
            case 0: welcome(c); break;
            case 1: albums(c); break;
            case 2: share(c); break;
            case 3: toTv(c); break;
            case 4: pick(c); break;
            case 5: play(c); break;
            default: options(c); break;
        }
    }

    // ---- pieces ----

    private void rr(Canvas c, float l, float t, float r, float b, float rad, int fill) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(fill);
        c.drawRoundRect(new RectF(l, t, r, b), rad, rad, p);
    }

    private void ring(Canvas c, float l, float t, float r, float b, float rad, int color, float w) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w);
        p.setColor(color);
        c.drawRoundRect(new RectF(l, t, r, b), rad, rad, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void dot(Canvas c, float x, float y, float r, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        c.drawCircle(x, y, r, p);
    }

    private void tick(Canvas c, float x, float y, float r) {
        dot(c, x, y, r, 0xFF34C759);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(r * 0.28f);
        p.setColor(Color.WHITE);
        p.setStrokeCap(Paint.Cap.ROUND);
        Path t = new Path();
        t.moveTo(x - r * 0.4f, y);
        t.lineTo(x - r * 0.1f, y + r * 0.35f);
        t.lineTo(x + r * 0.45f, y - r * 0.35f);
        c.drawPath(t, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void phone(Canvas c, float l, float t, float r, float b) {
        rr(c, l, t, r, b, 18, 0xFF2A2A2E);
        ring(c, l, t, r, b, 18, 0xFFB8BCC7, 3);
        rr(c, (l + r) / 2 - 14, t + 7, (l + r) / 2 + 14, t + 11, 2, 0xFF55596A);
    }

    private void photo(Canvas c, float l, float t, float r, float b, float rad) {
        rr(c, l, t, r, b, rad, 0xFF1B1E29);
        float w = r - l, h = b - t;
        dot(c, l + w * 0.72f, t + h * 0.3f, Math.min(w, h) * 0.09f, 0xFFF28C28);
        Path m = new Path();
        m.moveTo(l, b - rad * 0.3f);
        m.lineTo(l + w * 0.3f, t + h * 0.45f);
        m.lineTo(l + w * 0.5f, t + h * 0.7f);
        m.lineTo(l + w * 0.65f, t + h * 0.55f);
        m.lineTo(r, b - rad * 0.3f);
        m.close();
        p.setColor(0xFF3A3D4E);
        c.drawPath(m, p);
    }

    private void sparkle(Canvas c, float x, float y, float s) {
        Path q = new Path();
        float b = s * 0.35f;
        q.moveTo(x, y - s); q.lineTo(x + b, y - b); q.lineTo(x + s, y); q.lineTo(x + b, y + b);
        q.lineTo(x, y + s); q.lineTo(x - b, y + b); q.lineTo(x - s, y); q.lineTo(x - b, y - b); q.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFF5C242);
        c.drawPath(q, p);
    }

    private void icon(Canvas c, int res, float l, float t, float size, int tint) {
        Drawable d = getContext().getDrawable(res).mutate();
        d.setTint(tint);
        d.setBounds((int) l, (int) t, (int) (l + size), (int) (t + size));
        d.draw(c);
    }

    private void tv(Canvas c, float l, float t, float r, float b) {
        rr(c, l, t, r, b, 12, 0xFF11131A);
        ring(c, l, t, r, b, 12, 0xFFECEEF3, 5);
        rr(c, (l + r) / 2 - 24, b + 4, (l + r) / 2 + 24, b + 10, 3, 0xFFECEEF3);
        rr(c, (l + r) / 2 - 50, b + 10, (l + r) / 2 + 50, b + 16, 3, 0xFFECEEF3);
    }

    // ---- steps ----

    private void welcome(Canvas c) {
        Drawable d = getContext().getDrawable(R.drawable.icon).mutate();
        d.setBounds(150, 20, 290, 160);
        c.save();
        Path clip = new Path();
        clip.addRoundRect(new RectF(150, 20, 290, 160), 32, 32, Path.Direction.CW);
        c.clipPath(clip);
        d.draw(c);
        c.restore();
        sparkle(c, 90, 60, 14);
        sparkle(c, 360, 40, 9);
        sparkle(c, 340, 170, 12);
        rr(c, 120, 190, 320, 196, 3, 0x33FFFFFF);
        rr(c, 150, 206, 290, 212, 3, 0x22FFFFFF);
    }

    /** 1: albums in Google Photos. */
    private void albums(Canvas c) {
        phone(c, 150, 8, 290, 232);
        for (int i = 0; i < 4; i++) {
            float x = 164 + (i % 2) * 62, y = 34 + (i / 2) * 84;
            rr(c, x, y, x + 54, y + 54, 8, TILE[i]);
            rr(c, x, y + 60, x + 40, y + 65, 2, 0x88FFFFFF);
        }
        ring(c, 160, 30, 224, 94, 11, Color.WHITE, 3);
        rr(c, 224, 104, 282, 128, 12, 0xFF34C759);
        rr(c, 236, 113, 270, 119, 3, Color.WHITE);
        sparkle(c, 330, 70, 14);
        sparkle(c, 112, 150, 10);
    }

    /** 2: Share, Create link, Copy link. */
    private void share(Canvas c) {
        phone(c, 150, 8, 290, 232);
        rr(c, 160, 40, 280, 100, 8, 0xFF3A3D4E);
        photo(c, 164, 44, 276, 96, 6);
        rr(c, 156, 112, 284, 228, 14, 0xFF1C1C1E);
        rr(c, 168, 124, 220, 130, 3, 0xFF8A8F9C);
        rr(c, 168, 146, 270, 172, 10, 0xFF34C759);
        ring(c, 176, 152, 194, 166, 7, Color.WHITE, 3);
        ring(c, 186, 152, 204, 166, 7, Color.WHITE, 3);
        rr(c, 212, 156, 258, 162, 3, Color.WHITE);
        rr(c, 168, 184, 250, 190, 3, 0xFF55596A);
        rr(c, 168, 202, 232, 208, 3, 0xFF55596A);
        for (int i = 0; i < 3; i++) dot(c, 330 + i * 14, 120, 4, 0xFFF5C242);
        sparkle(c, 340, 70, 12);
    }

    /** 3: QR code on the TV, phone scans. */
    private void toTv(Canvas c) {
        tv(c, 200, 24, 420, 168);
        rr(c, 266, 36, 354, 156, 6, Color.WHITE);
        qr(c, 276, 52, 68);
        phone(c, 30, 40, 120, 220);
        rr(c, 44, 82, 106, 144, 6, 0xFF1B1E29);
        float[][] corner = {{50, 88}, {100, 88}, {50, 138}, {100, 138}};
        p.setColor(0xFF34C759);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        for (int i = 0; i < 4; i++) {
            float x = corner[i][0], y = corner[i][1], dx = i % 2 == 0 ? 8 : -8, dy = i < 2 ? 8 : -8;
            c.drawLine(x, y, x + dx, y, p);
            c.drawLine(x, y, x, y + dy, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF8A8F9C);
        for (int i = 0; i < 4; i++) c.drawCircle(140 + i * 14, 120, i == 3 ? 4 : 2.5f, p);
    }

    private void qr(Canvas c, float x, float y, float size) {
        float u = size / 9f;
        int[][] pts = {{3, 0}, {5, 1}, {4, 2}, {3, 3}, {6, 3}, {0, 4}, {2, 4}, {4, 4}, {5, 5}, {3, 6}, {6, 6}, {4, 7}, {8, 4}, {7, 8}, {2, 7}, {1, 8}, {8, 7}, {6, 5}, {4, 8}};
        p.setColor(Color.BLACK);
        for (int[] q : pts) c.drawRect(x + q[0] * u, y + q[1] * u, x + (q[0] + 1) * u, y + (q[1] + 1) * u, p);
        for (int[] f : new int[][]{{0, 0}, {6, 0}, {0, 6}}) {
            c.drawRect(x + f[0] * u, y + f[1] * u, x + (f[0] + 3) * u, y + (f[1] + 3) * u, p);
            p.setColor(Color.WHITE);
            c.drawRect(x + (f[0] + 0.5f) * u, y + (f[1] + 0.5f) * u, x + (f[0] + 2.5f) * u, y + (f[1] + 2.5f) * u, p);
            p.setColor(Color.BLACK);
            c.drawRect(x + (f[0] + 1) * u, y + (f[1] + 1) * u, x + (f[0] + 2) * u, y + (f[1] + 2) * u, p);
        }
    }

    /** 4: tick the albums that play. */
    private void pick(Canvas c) {
        for (int i = 0; i < 6; i++) {
            float x = 36 + (i % 3) * 132, y = 22 + (i / 3) * 106;
            rr(c, x, y, x + 120, y + 94, 14, TILE[i]);
            rr(c, x + 8, y + 74, x + 70, y + 79, 2, 0x99FFFFFF);
            boolean on = i == 0 || i == 1 || i == 4;
            if (on) tick(c, x + 20, y + 20, 13);
            else rr(c, x, y, x + 120, y + 94, 14, 0x99000000);
        }
        ring(c, 32, 18, 160, 120, 17, Color.WHITE, 4);
    }

    /** 5: the picture plays on the TV. */
    private void play(Canvas c) {
        tv(c, 70, 18, 370, 188);
        photo(c, 76, 24, 364, 182, 8);
        sparkle(c, 330, 150, 14);
        rr(c, 130, 214, 310, 220, 3, 0x33FFFFFF);
        rr(c, 130, 214, 230, 220, 3, 0xFF34C759);
        icon(c, R.drawable.ic_play, 190, 82, 60, 0xCCFFFFFF);
    }

    /** 6: idle time, seconds, random. */
    private void options(Canvas c) {
        int[] icons = {R.drawable.ic_timer, R.drawable.ic_picture, R.drawable.ic_shuffle};
        for (int i = 0; i < 3; i++) {
            float x = 24 + i * 138;
            rr(c, x, 30, x + 124, 74, 22, 0x33FFFFFF);
            ring(c, x, 30, x + 124, 74, 22, 0x55FFFFFF, 2);
            icon(c, icons[i], x + 14, 41, 22, Color.WHITE);
            rr(c, x + 46, 49, x + 108, 55, 3, Color.WHITE);
        }
        rr(c, 24, 88, 148, 228, 18, 0xFF1C1C1E);
        ring(c, 24, 88, 148, 228, 18, 0x44FFFFFF, 2);
        for (int i = 0; i < 4; i++) {
            float y = 100 + i * 30;
            if (i == 2) rr(c, 32, y - 6, 140, y + 20, 10, 0xFFF5F5F7);
            rr(c, 46, y + 4, 90, y + 10, 3, i == 2 ? 0xFF111111 : 0xFFB8BCC7);
            if (i == 2) dot(c, 124, y + 7, 4, 0xFF34C759);
        }
        sparkle(c, 330, 150, 16);
        sparkle(c, 390, 100, 9);
        rr(c, 200, 120, 400, 126, 3, 0x22FFFFFF);
        rr(c, 200, 140, 360, 146, 3, 0x22FFFFFF);
        rr(c, 200, 160, 300, 166, 3, 0x22FFFFFF);
    }
}
