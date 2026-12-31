package com.cyt.albumdream;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Outline;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.view.ViewOutlineProvider;
import android.widget.Toast;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import org.json.JSONObject;

import java.io.File;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The TV side: a grid of the saved albums (cover, title, a tick when the album plays), a + tile and an Edit button
 * that both open a QR code for the phone page, plus the shuffle and seconds buttons. OK on an album switches it on or
 * off. The phone page does the adding, removing and picking single pictures.
 */
public class SettingsActivity extends Activity {
    private static final int COLUMNS = 4;

    private float d;
    private LinearLayout gridHolder;
    private Pill shuffleBtn, secondsBtn, idleBtn, editBtn;
    private boolean selectMode;
    private FrameLayout menu;
    private View menuAnchor;
    private FrameLayout rootView;
    private TextView hint;

    private static final int[] SECONDS = {8, 10, 20, 30, 60, 300, 600};
    private static final int[] IDLE_MIN = {1, 2, 5, 10, 15, 20};
    private FrameLayout overlay;
    private ImageView qrView;
    private TextView qrText;
    private Pill nameBtn, phonesBtn, autoBtn;
    private ImageView backdrop;
    private ScrollView sv;
    private int backdropShown = -1;
    private TextView titleView;
    private final List<View> tiles = new ArrayList<>();
    private final Runnable onHubChanged = () -> runOnUiThread(() -> {
        if (overlay == null || overlay.getVisibility() == View.VISIBLE || menu.getVisibility() == View.VISIBLE) return;
        render(tiles.indexOf(getCurrentFocus()));   // keep the focus where it was
    });
    private Config cfg;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Backdrop.advance(this);
        d = getResources().getDisplayMetrics().density;
        Library.cleanLegacy(this);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(12, 12, 14));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(40), dp(24), dp(40), dp(24));

        titleView = text("Album Memory Frame", 26, true);
        TextView title = titleView;
        col.addView(title);
        hint = text("", 16, false);
        hint.setTextColor(Color.rgb(170, 175, 185));
        col.addView(hint);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(0, dp(14), 0, dp(10));
        editBtn = pill(R.drawable.ic_edit, "Edit");
        editBtn.setOnClickListener(v -> { selectMode = !selectMode; render(-1); editBtn.requestFocus(); });
        Pill phone = pill(R.drawable.ic_settings, "Phone");
        phone.setOnClickListener(v -> openPhoneSetup());
        shuffleBtn = pill(R.drawable.ic_shuffle, "");
        shuffleBtn.setOnClickListener(v -> {
            update(c -> c.shuffle = !c.shuffle);
            renderBar();
        });
        secondsBtn = pill(R.drawable.ic_picture, "");
        secondsBtn.setOnClickListener(v -> {
            String[] names = new String[SECONDS.length];
            int sel = -1;
            for (int i = 0; i < SECONDS.length; i++) {
                names[i] = secondsLabel(SECONDS[i]);
                if (SECONDS[i] == cfg.seconds) sel = i;
            }
            openMenu(secondsBtn, names, sel, i -> { update(c -> c.seconds = SECONDS[i]); renderBar(); });
        });
        idleBtn = pill(R.drawable.ic_timer, "");
        idleBtn.setOnClickListener(v -> {
            String[] names = new String[IDLE_MIN.length];
            int cur = idleMinutes(), sel = -1;
            for (int i = 0; i < IDLE_MIN.length; i++) {
                names[i] = IDLE_MIN[i] + " min";
                if (IDLE_MIN[i] == cur) sel = i;
            }
            openMenu(idleBtn, names, sel, i -> setIdleMinutes(IDLE_MIN[i]));
        });
        Pill refresh = pill(R.drawable.ic_refresh, "");
        refresh.label.setVisibility(View.GONE);
        refresh.setPadding(dp(14), 0, dp(14), 0);
        refresh.setOnClickListener(v -> {
            hint.setText("Refreshing the albums...");
            new Thread(() -> {
                Library.refreshAll(this, Config.load(this), true);
                runOnUiThread(() -> render(-1));
            }).start();
        });
        Pill start = pill(R.drawable.ic_play, "Start now");
        start.setOnClickListener(v -> startNow());
        for (Pill x : new Pill[]{start, idleBtn, secondsBtn, shuffleBtn, editBtn, phone, refresh}) bar.addView(x);
        col.addView(bar);

        LinearLayout bar2 = new LinearLayout(this);
        bar2.setOrientation(LinearLayout.HORIZONTAL);
        bar2.setPadding(0, 0, 0, dp(6));
        nameBtn = pill(R.drawable.ic_input, "");
        nameBtn.setOnClickListener(v -> askName());
        phonesBtn = pill(R.drawable.ic_lock, "");
        phonesBtn.setOnClickListener(v -> {
            if (Identity.phoneCount(this) == 0) { Toast.makeText(this, "No phones are paired.", Toast.LENGTH_SHORT).show(); return; }
            openMenu(phonesBtn, new String[]{"Keep phones", "Forget all phones"}, 0, i -> {
                if (i == 1) { Identity.forgetPhones(this); renderBar(); }
            });
        });
        Pill guideBtn = pill(R.drawable.ic_help, "Guide");
        guideBtn.setOnClickListener(v -> showGuide(getSharedPreferences("play", MODE_PRIVATE).getInt("guide_step", 0)));
        autoBtn = pill(R.drawable.ic_refresh, "");
        autoBtn.setOnClickListener(v -> {
            String[] names = new String[Config.REFRESH_HOURS.length];
            int sel = -1;
            for (int i = 0; i < names.length; i++) {
                names[i] = Config.REFRESH_HOURS[i] + (Config.REFRESH_HOURS[i] == 1 ? " hour" : " hours");
                if (Config.REFRESH_HOURS[i] == cfg.refreshHours) sel = i;
            }
            openMenu(autoBtn, names, sel, i -> { update(c -> c.refreshHours = Config.REFRESH_HOURS[i]); renderBar(); });
        });
        bar2.addView(nameBtn);
        bar2.addView(autoBtn);
        bar2.addView(phonesBtn);
        bar2.addView(guideBtn);
        col.addView(bar2);

        gridHolder = new LinearLayout(this);
        gridHolder.setOrientation(LinearLayout.VERTICAL);
        col.addView(gridHolder);

        sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.addView(col);
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));

        overlay = buildOverlay();
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        guide = buildGuide();
        root.addView(guide, new FrameLayout.LayoutParams(-1, -1));
        menu = new FrameLayout(this);
        menu.setVisibility(View.GONE);
        menu.setClickable(true);
        menu.setOnClickListener(v -> closeMenu());
        root.addView(menu, new FrameLayout.LayoutParams(-1, -1));
        rootView = root;
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{Color.rgb(30, 34, 46), Color.rgb(10, 10, 13)}));
        // Today's picture behind everything, dimmed so the buttons and album names stay easy to read.
        backdrop = new ImageView(this);
        backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(backdrop, 0, new FrameLayout.LayoutParams(-1, -1));
        View scrim = new View(this);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0x70000000, 0xAA000000}));
        root.addView(scrim, 1, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        cfg = Config.load(this);
        render(-1);
    }

    @Override
    protected void onPause() {
        Hub.listeners.remove(onHubChanged);
        super.onPause();
    }

    /** Coming back to the app from another one counts as opening it again: a new picture. */
    @Override
    protected void onRestart() {
        super.onRestart();
        Backdrop.advance(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyBackdrop();
        HubService.start(this);                 // the phone page stays reachable in the background
        Hub.ensure(this);
        Hub.listeners.add(onHubChanged);
        if (overlay.getVisibility() != View.VISIBLE) render(-1);
        // First time: the guide opens by itself (the Guide button brings it back later).
        if (!getSharedPreferences("play", MODE_PRIVATE).getBoolean("guide_seen", false)
            && guide.getVisibility() != View.VISIBLE && overlay.getVisibility() != View.VISIBLE) {
            showGuide(0);
        }
        // Albums that were never fetched (or are stale) load in the background; the grid updates when done.
        new Thread(() -> {
            Library.refreshAll(this, Config.load(this), false);
            runOnUiThread(() -> { if (overlay.getVisibility() != View.VISIBLE) render(-1); });
        }).start();
    }

    @Override
    protected void onStop() {
        closePhoneSetup();
        super.onStop();
    }

    @Override
    public void onBackPressed() {
        if (menu.getVisibility() == View.VISIBLE) closeMenu();
        else if (guide.getVisibility() == View.VISIBLE) closeGuide(false);
        else if (overlay.getVisibility() == View.VISIBLE) closePhoneSetup();
        else super.onBackPressed();
    }

    // ---- grid ----

    /**
     * While the guide, the QR card or a dropdown is on screen, the screen behind it must not take the focus: the
     * remote's arrows would otherwise slip out of the card onto buttons nobody can see.
     */
    private void syncFocus() {
        boolean front = (guide != null && guide.getVisibility() == View.VISIBLE)
            || (overlay != null && overlay.getVisibility() == View.VISIBLE)
            || (menu != null && menu.getVisibility() == View.VISIBLE);
        if (sv != null) sv.setDescendantFocusability(front ? ViewGroup.FOCUS_BLOCK_DESCENDANTS : ViewGroup.FOCUS_AFTER_DESCENDANTS);
    }

    /** Shows the current background picture (a new one each time the app is opened). */
    private void applyBackdrop() {
        int now = Backdrop.index(this);
        if (now == backdropShown) return;
        android.graphics.Bitmap bm = Backdrop.current(this);
        if (bm != null) { backdrop.setImageBitmap(bm); backdropShown = now; }
    }

    private void update(Config.Edit e) {
        try { cfg = Config.update(this, e); } catch (Exception ignored) { cfg = Config.load(this); }
    }

    private void renderBar() {
        shuffleBtn.set("Random: " + (cfg.shuffle ? "on" : "off"));
        secondsBtn.set("Every " + secondsLabel(cfg.seconds));
        idleBtn.set("Idle " + idleMinutes() + " min");
        autoBtn.set("Auto-refresh " + cfg.refreshHours + " h");
        editBtn.set(selectMode ? "Done" : "Edit");
        nameBtn.set("TV name: " + Identity.name(this));
        titleView.setText("Album Memory Frame \u00B7 " + Identity.name(this));
        int n = Identity.phoneCount(this);
        phonesBtn.set(n + (n == 1 ? " phone paired" : " phones paired"));
    }

    private static String secondsLabel(int s) {
        return s >= 60 && s % 60 == 0 ? s / 60 + " min" : s + " sec";
    }

    // ---- idle time and start now ----

    /** The TV starts the screensaver after the system "screen off" idle time. */
    private int idleMinutes() {
        try {
            return Math.max(1, Math.round(Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT) / 60000f));
        } catch (Exception e) {
            return 5;
        }
    }

    private void setIdleMinutes(int min) {
        if (Settings.System.canWrite(this)) {
            try {
                Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, min * 60000);
            } catch (Exception e) {
                Toast.makeText(this, "Could not change the idle time.", Toast.LENGTH_LONG).show();
            }
        } else {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                hint.setText("Allow this app to change system settings (adb shell appops set " + getPackageName() + " WRITE_SETTINGS allow), then pick again.");
            }
        }
        renderBar();
    }

    /** Name this TV ("Living room"): a text box with the TV's on-screen keyboard. */
    private void askName() {
        final android.widget.EditText in = new android.widget.EditText(this);
        in.setSingleLine(true);
        in.setText(Identity.name(this));
        in.setSelectAllOnFocus(true);
        new android.app.AlertDialog.Builder(this)
            .setTitle("Name this TV")
            .setMessage("Shown on your phone, so you can tell your TVs apart.")
            .setView(in)
            .setPositiveButton("Save", (dlg, w) -> {
                String n = Identity.cleanName(in.getText().toString());
                if (!n.isEmpty()) { Identity.setName(this, n); Hub.announce(); }
                renderBar();
                render(-1);
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void startNow() {
        // "Start now" runs whichever screensaver the TV has selected. If that is not this app, say so and open the
        // TV's own screensaver settings, rather than starting someone else's screensaver.
        String cur = Settings.Secure.getString(getContentResolver(), "screensaver_components");
        if (cur == null || !cur.contains(getPackageName())) {
            Toast.makeText(this, "Choose Album Memory Frame as this TV's screensaver first.", Toast.LENGTH_LONG).show();
            try { startActivity(new Intent(Settings.ACTION_DREAM_SETTINGS)); } catch (Exception ignored) { }
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName("com.android.systemui", "com.android.systemui.Somnambulator")));
        } catch (Exception e) {
            Toast.makeText(this, "This TV does not let apps start the screensaver. Use the TV's own settings.", Toast.LENGTH_LONG).show();
        }
    }

    // ---- glass dropdown (same look as the launcher's Inputs list) ----

    private interface Pick { void on(int index); }

    private void openMenu(View anchor, String[] names, int selected, final Pick pick) {
        menuAnchor = anchor;
        menu.removeAllViews();
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(glassPanel());
        panel.setPadding(dp(6), dp(6), dp(6), dp(6));
        panel.setElevation(dp(12));
        View first = null;
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), 0, dp(12), 0);
            row.setBackground(rowBg());
            row.setFocusable(true);
            row.setClickable(true);
            TextView t = text(names[i], 15, false);
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            t.setTextColor(pillText());
            t.setDuplicateParentStateEnabled(true);
            row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            View dot = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(i == selected ? Color.rgb(52, 199, 89) : Color.TRANSPARENT);
            dot.setBackground(g);
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(dp(8), dp(8));
            dl.leftMargin = dp(24);
            row.addView(dot, dl);
            row.setOnClickListener(v -> { closeMenu(); pick.on(idx); });
            panel.addView(row, new LinearLayout.LayoutParams(-1, dp(44)));
            if (i == selected || (first == null && selected < 0)) first = row;
        }
        int[] loc = new int[2], rl = new int[2];
        anchor.getLocationInWindow(loc);
        rootView.getLocationInWindow(rl);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.max(dp(200), anchor.getWidth()), -2);
        lp.leftMargin = loc[0] - rl[0];
        lp.topMargin = loc[1] - rl[1] + anchor.getHeight() + dp(6);
        menu.addView(panel, lp);
        menu.setVisibility(View.VISIBLE);
        syncFocus();
        if (first != null) first.requestFocus();
    }

    private void closeMenu() {
        menu.setVisibility(View.GONE);
        syncFocus();
        menu.removeAllViews();
        if (menuAnchor != null) menuAnchor.requestFocus();
    }

    private GradientDrawable glassPanel() {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{Color.rgb(0x2A, 0x2A, 0x2E), Color.rgb(0x16, 0x16, 0x18)});
        g.setStroke(dp(1), 0x33FFFFFF);
        g.setCornerRadius(dp(20));
        return g;
    }

    private StateListDrawable rowBg() {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable f = new GradientDrawable();
        f.setColor(0xF5FFFFFF);
        f.setCornerRadius(dp(13));
        s.addState(new int[]{android.R.attr.state_focused}, f);
        GradientDrawable n = new GradientDrawable();
        n.setColor(Color.TRANSPARENT);
        n.setCornerRadius(dp(13));
        s.addState(new int[0], n);
        return s;
    }

    private ColorStateList pillText() {
        return new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}},
            new int[]{0xFF111111, 0xFFFFFFFF});
    }

    /** A glass pill button: icon and label, frosted at rest, white while focused (like the launcher's top-bar pills). */
    private class Pill extends LinearLayout {
        final TextView label;
        Pill(int iconRes, String s) {
            super(SettingsActivity.this);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(16), 0, dp(18), 0);
            setFocusable(true);
            setClickable(true);
            StateListDrawable bg = new StateListDrawable();
            GradientDrawable f = new GradientDrawable();
            f.setColor(0xF5FFFFFF);
            f.setCornerRadius(dp(21));
            bg.addState(new int[]{android.R.attr.state_focused}, f);
            GradientDrawable n = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x2EFFFFFF, 0x14FFFFFF});
            n.setStroke(dp(1), 0x38FFFFFF);
            n.setCornerRadius(dp(21));
            bg.addState(new int[0], n);
            setBackground(bg);
            if (iconRes != 0) {
                ImageView ic = new ImageView(SettingsActivity.this);
                ic.setImageResource(iconRes);
                ic.setImageTintList(pillText());
                ic.setDuplicateParentStateEnabled(true);
                addView(ic, new LayoutParams(dp(20), dp(20)));
            }
            label = text(s, 15, false);
            label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            label.setTextColor(pillText());
            label.setDuplicateParentStateEnabled(true);
            label.setSingleLine(true);
            LayoutParams ll = new LayoutParams(-2, -2);
            ll.leftMargin = iconRes != 0 ? dp(8) : 0;
            addView(label, ll);
            LayoutParams lp = new LayoutParams(-2, dp(42));
            lp.rightMargin = dp(10);
            setLayoutParams(lp);
        }
        void set(String s) { label.setText(s); }
    }

    private Pill pill(int iconRes, String s) { return new Pill(iconRes, s); }

    private void render(int focusIndex) {
        cfg = Config.load(this);
        renderBar();
        gridHolder.removeAllViews();
        tiles.clear();
        int enabled = 0;
        for (Config.Album a : cfg.albums) if (a.enabled) enabled++;
        hint.setText(cfg.albums.isEmpty()
            ? "No albums yet. Choose + to add one from your phone."
            : selectMode
                ? "Select: OK switches an album on or off for the screensaver. Choose Done when finished."
                : enabled + " of " + cfg.albums.size() + " albums are ticked. OK on an album plays it now. Edit lets you tick albums.");

        List<Object> cells = new ArrayList<>();
        if (cfg.albums.size() < Config.MAX_ALBUMS) cells.add("+");   // always first: top left
        cells.addAll(cfg.albums);
        LinearLayout row = null;
        for (int i = 0; i < cells.size(); i++) {
            if (i % COLUMNS == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                gridHolder.addView(row);
            }
            View t = cells.get(i) instanceof Config.Album ? albumTile((Config.Album) cells.get(i), i) : plusTile();
            tiles.add(t);
            row.addView(t);
        }
        if (focusIndex >= 0 && focusIndex < tiles.size()) tiles.get(focusIndex).requestFocus();
        else if (!tiles.isEmpty() && overlay.getVisibility() != View.VISIBLE && !(getCurrentFocus() instanceof Pill)) tiles.get(0).requestFocus();
    }

    private View albumTile(final Config.Album a, final int index) {
        JSONObject m = Library.meta(this, a.id);
        FrameLayout t = frame();
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setBackgroundColor(Color.rgb(44, 48, 58));
        Bitmap cv = smallBitmap(Library.cover(this, a.id));
        if (cv != null) img.setImageBitmap(cv);
        img.setAlpha(a.enabled ? 1f : 0.3f);
        t.addView(img, new FrameLayout.LayoutParams(-1, -1));

        String name = m.optString("title", "");
        String sub;
        if (Library.errors.containsKey(a.id)) sub = "could not load";
        else if (m.optInt("count", 0) == 0) sub = "fetching...";
        else sub = m.optInt("count") - a.excluded.size() + " pictures";
        if (name.isEmpty()) name = Library.errors.containsKey(a.id) ? "Album" : "Loading...";
        TextView cap = text(name + "\n" + sub, 14, true);
        cap.setMaxLines(2);
        cap.setPadding(dp(8), dp(14), dp(8), dp(6));
        cap.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{Color.TRANSPARENT, Color.argb(220, 0, 0, 0)}));
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        t.addView(cap, cl);

        TextView tick = text(a.enabled ? "\u2713" : "", 18, true);
        tick.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(a.enabled ? Color.rgb(47, 158, 95) : Color.argb(140, 0, 0, 0));
        g.setStroke(dp(2), a.enabled ? Color.rgb(47, 158, 95) : Color.WHITE);
        tick.setBackground(g);
        t.addView(tick, new FrameLayout.LayoutParams(dp(30), dp(30), Gravity.TOP | Gravity.START));
        ((FrameLayout.LayoutParams) tick.getLayoutParams()).setMargins(dp(8), dp(8), 0, 0);

        t.setOnClickListener(v -> {
            if (selectMode) {
                update(c -> { Config.Album x = c.find(a.id); if (x != null) x.enabled = !x.enabled; });
                render(index);
            } else {
                getSharedPreferences("play", MODE_PRIVATE).edit()
                    .putString("solo", a.id).putLong("until", System.currentTimeMillis() + 15000).apply();
                startNow();
            }
        });
        return t;
    }

    private View plusTile() {
        FrameLayout t = frame();
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x2EFFFFFF, 0x14FFFFFF});
        bg.setStroke(dp(1), 0x38FFFFFF);
        t.setBackground(bg);
        ImageView plus = new ImageView(this);
        plus.setImageResource(R.drawable.ic_add);
        t.addView(plus, new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER));
        ((FrameLayout.LayoutParams) plus.getLayoutParams()).bottomMargin = dp(14);
        TextView lab = text("Add album", 15, false);
        lab.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        lab.setGravity(Gravity.CENTER);
        t.addView(lab, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        ((FrameLayout.LayoutParams) lab.getLayoutParams()).bottomMargin = dp(16);
        t.setOnClickListener(v -> openPhoneSetup());
        return t;
    }

    /** A focusable tile: grows and gets a white outline while it has focus. */
    private FrameLayout frame() {
        final FrameLayout t = new FrameLayout(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(265), dp(172));
        lp.setMargins(dp(6), dp(6), dp(6), dp(6));
        t.setLayoutParams(lp);
        t.setFocusable(true);
        t.setClickable(true);
        final GradientDrawable outline = new GradientDrawable();
        outline.setColor(Color.TRANSPARENT);
        outline.setStroke(dp(4), Color.WHITE);
        outline.setCornerRadius(dp(18));
        t.setClipToOutline(true);
        t.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(18)); }
        });
        t.setOnFocusChangeListener((v, focus) -> {
            t.setForeground(focus ? outline : null);
            v.animate().scaleX(focus ? 1.05f : 1f).scaleY(focus ? 1.05f : 1f).setDuration(120).start();
            v.setTranslationZ(focus ? dp(8) : 0);   // draw above neighbours without changing the layout order
        });
        return t;
    }

    private Bitmap smallBitmap(File f) {
        if (!f.isFile()) return null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 2;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(f.getPath(), o);
        } catch (Throwable t) {
            return null;
        }
    }

    // ---- first-run guide: seven steps, each with a picture and, where the TV can do it, a real "Try it" ----

    private static final String[] G_TITLE = {
        "Welcome",
        "1  Make an album in Google Photos",
        "2  Share it with a link",
        "3  Send the link to the TV",
        "4  Choose what plays",
        "5  Watch it play",
        "6  Make it yours"};
    private static final String[] G_BODY = {
        "Turn your TV into a memory frame. Share Google Photos albums with a link, scan a QR code once, and your pictures play as the screensaver. This short guide shows how, one step at a time.",
        "On your phone, open Google Photos, select some pictures and choose Add to, Album, New album. Put in the pictures you want to see on the TV. You can make as many albums as you like.",
        "Open the album, tap Share, then Create link, then Copy link. Anyone with the link can see the album, so share it only with people you trust. You can turn the link off in Google Photos at any time.",
        "Choose the Add album tile on this screen. Scan the QR code with your phone camera (same Wi-Fi), paste the link and tap Add. The phone is then paired for good: use the browser menu, Add to Home screen, to open the page in one tap.",
        "Choose Edit, then press OK on an album to tick it or untick it. On the phone page, open an album and choose Edit to switch single pictures off. Ticked albums are the ones the screensaver plays.",
        "Press OK on any album to play just that album now, or choose Start now to play every ticked album. The TV keeps only the next few pictures, and plays its last pictures if the internet is down.",
        "Idle is how long the TV waits before the screensaver starts. Every is the seconds per picture. Random shuffles the order. Give each TV a name, so you can tell them apart in the phone page's TV list."};
    private static final String[] G_TRY = {null, null, null, "Show the QR code", "Turn on Edit", "Start now", "Open the Idle list"};

    private FrameLayout guide;
    private GuideArt guideArt;
    private TextView guideCount, guideTitle, guideBody;
    private LinearLayout guideDots;
    private Pill guideBack, guideTry, guideNext;
    private int guideStep;

    private FrameLayout buildGuide() {
        FrameLayout o = new FrameLayout(this);
        o.setBackgroundColor(Color.argb(240, 8, 8, 10));
        o.setVisibility(View.GONE);
        o.setClickable(true);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(36), dp(24), dp(36), dp(22));
        card.setBackground(glassPanel());
        guideArt = new GuideArt(this);
        card.addView(guideArt, new LinearLayout.LayoutParams(-1, dp(210)));
        guideCount = text("", 14, false);
        guideCount.setTextColor(Color.rgb(150, 155, 165));
        guideCount.setPadding(0, dp(8), 0, 0);
        card.addView(guideCount);
        guideTitle = text("", 26, true);
        card.addView(guideTitle);
        guideBody = text("", 17, false);
        guideBody.setTextColor(Color.rgb(200, 203, 212));
        guideBody.setLineSpacing(0, 1.15f);
        guideBody.setPadding(0, dp(6), 0, dp(10));
        guideBody.setMinLines(4);
        card.addView(guideBody);
        guideDots = new LinearLayout(this);
        guideDots.setOrientation(LinearLayout.HORIZONTAL);
        guideDots.setPadding(0, 0, 0, dp(12));
        card.addView(guideDots);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        Pill skip = pill(0, "Skip guide");
        skip.setOnClickListener(v -> closeGuide(false));
        guideBack = pill(0, "Back");
        guideBack.setOnClickListener(v -> showGuide(guideStep - 1));
        guideTry = pill(R.drawable.ic_play, "Try it");
        guideTry.setOnClickListener(v -> tryGuideStep());
        guideNext = pill(0, "Next");
        guideNext.setOnClickListener(v -> {
            if (guideStep >= GuideArt.STEPS - 1) closeGuide(true); else showGuide(guideStep + 1);
        });
        View spacer = new View(this);
        row.addView(skip);
        row.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        row.addView(guideBack);
        row.addView(guideTry);
        row.addView(guideNext);
        card.addView(row);
        o.addView(card, new FrameLayout.LayoutParams(dp(840), -2, Gravity.CENTER));
        return o;
    }

    private void showGuide(int step) {
        guideStep = Math.max(0, Math.min(GuideArt.STEPS - 1, step));
        guide.setVisibility(View.VISIBLE);
        syncFocus();
        guideArt.setStep(guideStep);
        guideCount.setText(guideStep == 0 ? "Album Memory Frame" : "Step " + guideStep + " of " + (GuideArt.STEPS - 1));
        guideTitle.setText(G_TITLE[guideStep]);
        guideBody.setText(G_BODY[guideStep]);
        guideDots.removeAllViews();
        for (int i = 0; i < GuideArt.STEPS; i++) {
            View dot = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(i == guideStep ? Color.WHITE : 0x44FFFFFF);
            dot.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(9), dp(9));
            lp.rightMargin = dp(8);
            guideDots.addView(dot, lp);
        }
        guideBack.setVisibility(guideStep == 0 ? View.GONE : View.VISIBLE);
        guideTry.setVisibility(G_TRY[guideStep] == null ? View.GONE : View.VISIBLE);
        if (G_TRY[guideStep] != null) guideTry.set(G_TRY[guideStep]);
        guideNext.set(guideStep == 0 ? "Start" : guideStep == GuideArt.STEPS - 1 ? "Done" : "Next");
        getSharedPreferences("play", MODE_PRIVATE).edit().putBoolean("guide_seen", true).apply();
        guideNext.requestFocus();
    }

    /** Closes the guide; finished=true starts it from the top next time, otherwise it resumes here. */
    private void closeGuide(boolean finished) {
        guide.setVisibility(View.GONE);
        syncFocus();
        getSharedPreferences("play", MODE_PRIVATE).edit().putInt("guide_step", finished ? 0 : guideStep).apply();
        render(-1);
    }

    /** Each step's demo is the real feature; the guide steps aside, and the Guide button brings it back at the next step. */
    private void tryGuideStep() {
        int step = guideStep;
        closeGuide(false);
        getSharedPreferences("play", MODE_PRIVATE).edit().putInt("guide_step", Math.min(step + 1, GuideArt.STEPS - 1)).apply();
        switch (step) {
            case 3: openPhoneSetup(); break;
            case 4:
                selectMode = true;
                render(-1);
                hint.setText("Select: press OK on an album to tick it or untick it. Choose Done when finished. Then choose Guide for the next step.");
                break;
            case 5: startNow(); break;
            case 6: idleBtn.performClick(); break;
            default: break;
        }
    }

    // ---- QR code overlay ----

    private FrameLayout buildOverlay() {
        FrameLayout o = new FrameLayout(this);
        o.setBackgroundColor(Color.argb(235, 8, 8, 10));
        o.setVisibility(View.GONE);
        o.setFocusable(true);
        o.setClickable(true);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView head = text("Add and edit albums on your phone", 26, true);
        head.setGravity(Gravity.CENTER);
        card.addView(head);
        TextView steps = text("Phone on the same Wi-Fi: scan this code.", 18, false);
        steps.setGravity(Gravity.CENTER);
        steps.setPadding(0, dp(6), 0, dp(14));
        card.addView(steps);
        qrView = new ImageView(this);
        card.addView(qrView, new LinearLayout.LayoutParams(dp(300), dp(300)));
        qrText = text("", 14, false);
        qrText.setTextColor(Color.rgb(170, 175, 185));
        qrText.setGravity(Gravity.CENTER);
        qrText.setPadding(0, dp(12), 0, 0);
        card.addView(qrText);
        o.addView(card, new FrameLayout.LayoutParams(dp(560), -2, Gravity.CENTER));
        return o;
    }

    private void openPhoneSetup() {
        if (overlay.getVisibility() == View.VISIBLE) return;
        String ip = localIp();
        overlay.setVisibility(View.VISIBLE);
        syncFocus();
        overlay.requestFocus();
        if (ip == null) {
            qrView.setImageBitmap(null);
            qrText.setText("The TV has no home-network address. Connect it to Wi-Fi or Ethernet.\nPress Back to close.");
            return;
        }
        try {
            String tok = Hub.openToken(this);
            if (tok == null) { qrText.setText("Could not start the setup page. Try again."); return; }
            String url = "http://" + ip + ":" + Hub.port() + "/?t=" + tok;
            qrView.setImageBitmap(qr(url, 300 * (int) Math.max(1, Math.round(d))));
            qrText.setText(url + "\nScanning pairs your phone for good. This code works only while this screen is open. Press Back to close.");
        } catch (Exception e) {
            qrText.setText("Could not start the setup page: " + e.getMessage());
        }
    }

    private void closePhoneSetup() {
        Hub.closeToken();
        if (overlay != null && overlay.getVisibility() == View.VISIBLE) {
            overlay.setVisibility(View.GONE);
            syncFocus();
            render(-1);
        }
    }

    /** The TV's address on the home network: Wi-Fi or Ethernet, IPv4, private. */
    private static String localIp() {
        try {
            for (NetworkInterface nif : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nif.isUp() || nif.isLoopback()) continue;
                for (InetAddress a : Collections.list(nif.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress();
                }
            }
        } catch (Exception ignored) { }
        return null;
    }

    private static Bitmap qr(String text, int size) throws Exception {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.MARGIN, 2);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints);
        int[] px = new int[size * size];
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) px[y * size + x] = m.get(x, y) ? Color.BLACK : Color.WHITE;
        return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888);
    }

    // ---- small helpers ----

    private int dp(int v) { return Math.round(v * d); }

    private TextView text(String s, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(Color.WHITE);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    private Button button(String s) {
        Button bt = new Button(this);
        bt.setText(s);
        bt.setAllCaps(false);
        bt.setTextSize(16);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = dp(12);
        bt.setLayoutParams(lp);
        bt.setFocusable(true);
        return bt;
    }
}
