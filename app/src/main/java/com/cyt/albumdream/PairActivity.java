package com.cyt.albumdream;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shown on the TV when a phone (or another TV) asks to connect: the 4-digit code to type there. Back cancels. */
public class PairActivity extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView code, sub;
    private float d;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            String pin = Hub.pin();
            if (pin == null) { finish(); return; }
            code.setText(pin.substring(0, 2) + " " + pin.substring(2));
            h.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        d = getResources().getDisplayMetrics().density;
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.argb(235, 8, 8, 10));
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(40), dp(30), dp(40), dp(30));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{Color.rgb(0x2A, 0x2A, 0x2E), Color.rgb(0x16, 0x16, 0x18)});
        g.setStroke(dp(1), 0x33FFFFFF);
        g.setCornerRadius(dp(20));
        card.setBackground(g);
        card.addView(text("A phone wants to connect", 24, true, Color.WHITE));
        card.addView(text("Type this code on the phone:", 17, false, Color.rgb(190, 195, 205)));
        code = text("", 72, true, Color.WHITE);
        code.setLetterSpacing(0.15f);
        code.setPadding(0, dp(14), 0, dp(14));
        card.addView(code);
        sub = text("If you did not ask for this, press Back. The code works for 2 minutes.", 14, false, Color.rgb(150, 155, 165));
        card.addView(sub);
        root.addView(card, new FrameLayout.LayoutParams(dp(560), -2, Gravity.CENTER));
        setContentView(root);
    }

    @Override protected void onResume() { super.onResume(); h.post(tick); }
    @Override protected void onPause() { h.removeCallbacks(tick); super.onPause(); }

    @Override
    public void onBackPressed() {
        Hub.cancelPin();
        super.onBackPressed();
    }

    private int dp(int v) { return Math.round(v * d); }

    private TextView text(String s, int sp, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        return t;
    }
}
