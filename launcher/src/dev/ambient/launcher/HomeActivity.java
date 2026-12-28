package dev.ambient.launcher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public class HomeActivity extends Activity {
    private static final int COLS = 4;
    private static final long WEATHER_EVERY = 30 * 60 * 1000L;

    private final Handler h = new Handler(Looper.getMainLooper());
    private AmbientView ambient;
    private TextView clock, date, weatherTemp, weatherSub, wordTitle, wordMeaning, ramText, netText, title;
    private WeatherIcon weatherIcon;
    private View weatherRow, clockCard, wordCard;
    private TextView timerChip;
    private View ramUsed, ramFree;
    private GridLayout grid;
    private LinearLayout hero;
    private TextView gridLabel;
    private ScrollView scroll;
    private final List<View> tiles = new ArrayList<>();
    private int focused = 0;
    private boolean weatherBusy;
    private boolean firstLoad = true;
    private View statsBox, chipSettings, chipKeys;
    private NowPlayingView nowPlaying;
    private FrameLayout bannerBox;
    private DiscView disc;
    private Media media;

    /**
     * Banner: with Spotify connected it reads the account over the Web API every 3 s (playing anywhere:
     * phone, PC, TV); without it, it falls back to the local media sessions.
     */
    private final Runnable mediaPoll = new Runnable() {
        @Override public void run() {
            if (SpotifyApi.configured(HomeActivity.this)) {
                final SpotifyApi api = SpotifyApi.get(HomeActivity.this);
                SpotifyApi.IO.execute(() -> {
                    SpotifyApi.State st = api.state();
                    h.post(() -> showSpotify(st));
                });
                h.postDelayed(this, 3000);
            } else {
                media.update(nowPlaying);
                h.postDelayed(this, 2000);
            }
        }
    };

    private android.graphics.Bitmap paletteFor;

    /** The background takes the colours of the cover art; without music it returns to its own. */
    private void coverColors(android.graphics.Bitmap art) {
        if (art == paletteFor) return;
        paletteFor = art;
        if (art == null) {
            ambient.setPalette(AmbientView.DEFAULT_COLORS);
            return;
        }
        SpotifyApi.IO.execute(() -> {
            int[] cols = CoverPalette.of(art, AmbientView.DEFAULT_COLORS);
            h.post(() -> { if (paletteFor == art) ambient.setPalette(cols); });
        });
    }

    private void showSpotify(SpotifyApi.State st) {
        if (st.limitedMs > 60_000) { // a long wait: what plays on the stick is better than a stale song
            media.update(nowPlaying);
            coverColors(null);
            return;
        }
        if (!st.ok) return; // no network or an error: keep the last state
        if (!st.active || st.title == null) {
            nowPlaying.showIdle(NowPlayingView.greeting(), L.t("Nothing playing"));
            coverColors(null);
            return;
        }
        coverColors(st.art);
        String sub = st.artist == null ? "" : st.artist;
        if (st.device != null) sub = sub.isEmpty() ? st.device : sub + "  ·  " + st.device;
        nowPlaying.showPlaying(st.title, sub, st.playing, st.art);
    }

    private final BroadcastReceiver tick = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            updateClock();
            maybeWeather();
        }
    };

    private final BroadcastReceiver packages = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            reload();
        }
    };

    /** Clock with its own timer: on Fire OS the system TIME_TICK sometimes arrives late. */
    private final Runnable minute = new Runnable() {
        @Override public void run() {
            updateClock();
            long now = System.currentTimeMillis();
            h.postDelayed(this, 60_000 - (now % 60_000) + 50);
        }
    };

    private final Runnable stats = new Runnable() {
        @Override public void run() {
            updateStats();
            h.postDelayed(this, 5000);
        }
    };

    private static HomeActivity live;

    /** Configuration changed over adb: rebuilds the home with the new language, modules and city. */
    static void rebuild() {
        if (live != null) live.recreate();
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        live = this;
        FrameLayout root = new FrameLayout(this);
        // no clipping at the edges: a focused button grows a little and was being cut on the left
        root.setClipChildren(false);
        root.setClipToPadding(false);
        ambient = new AmbientView(this);
        root.addView(ambient, new FrameLayout.LayoutParams(-1, -1));
        root.addView(buildContent(), new FrameLayout.LayoutParams(-1, -1));
        // bottom right corner: sleep timer + RAM/network
        LinearLayout corner = Ui.horizontal(this);
        corner.setGravity(Gravity.CENTER_VERTICAL);
        corner.setClipChildren(false);
        corner.setClipToPadding(false);
        timerChip = Ui.chip(this, "Timer", v -> startActivity(new Intent(this, SleepActivity.class)));
        timerChip.setId(View.generateViewId());
        timerChip.setCompoundDrawablePadding(dp(10));
        timerChip.setCompoundDrawablesRelativeWithIntrinsicBounds(new MoonDrawable(dp(16)), null, null, null);
        timerChip.setCompoundDrawableTintList(new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_focused}, {}}, new int[]{Ui.INK, Ui.TEXT}));
        corner.addView(timerChip, Ui.wrap());
        LinearLayout.LayoutParams sbl = Ui.lp(dp(250), -2);
        sbl.leftMargin = dp(12);
        corner.addView(statsBox, sbl);
        timerChip.setNextFocusRightId(statsBox.getId());
        statsBox.setNextFocusLeftId(timerChip.getId());
        FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        sl.rightMargin = dp(60);
        sl.bottomMargin = dp(26);
        root.addView(corner, sl);
        setContentView(root);

        IntentFilter pf = new IntentFilter();
        pf.addAction(Intent.ACTION_PACKAGE_ADDED);
        pf.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pf.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pf.addDataScheme("package");
        registerReceiver(packages, pf);
        media = new Media(this);
        reload();
    }

    private int dp(float v) { return Ui.dp(this, v); }

    private View buildContent() {
        LinearLayout row = Ui.horizontal(this);
        row.setPadding(dp(40), dp(34), dp(40), 0);
        row.setClipChildren(false);
        row.setClipToPadding(false);

        // ---------- left column: clock, weather, status ----------
        LinearLayout left = Ui.vertical(this);
        left.setClipChildren(false);
        left.setClipToPadding(false);
        left.setPadding(0, 0, 0, dp(26));
        row.addView(left, Ui.lp(dp(232), -1));

        // "now playing" banner in liquid-glass style, top left
        nowPlaying = new NowPlayingView(this);
        nowPlaying.showIdle(NowPlayingView.greeting(), L.t("Nothing playing"));
        nowPlaying.setFollowed(true);
        ambient.setFollower(nowPlaying);
        nowPlaying.setId(View.generateViewId());
        nowPlaying.setFocusable(true);
        nowPlaying.setClickable(true);
        nowPlaying.setOnClickListener(v -> startActivity(new Intent(this, PlayerActivity.class)));
        nowPlaying.setOnFocusChangeListener((v, has) -> {
            nowPlaying.setHighlighted(has);
            if (has) {
                setTitle("Spotify");
                ambient.setAccent(0xFF7C4DDB);
            }
        });
        // the disc spins on its own surface, above the pill (see DiscView).
        // No scaling on focus: the surface would not follow it, so the border lights up instead.
        bannerBox = new FrameLayout(this);
        bannerBox.addView(nowPlaying, new FrameLayout.LayoutParams(-1, -1));
        disc = new DiscView(this);
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(dp(48), dp(48));
        dl.leftMargin = dp(7);
        dl.topMargin = dp(7);
        bannerBox.addView(disc, dl);
        nowPlaying.attachDisc(disc);
        left.addView(bannerBox, margins(Ui.lp(-1, dp(62)), 0, 0, 0, 16));

        // clock card with minimal weather under the date; OK opens the full forecast
        final LinearLayout card = Ui.vertical(this);
        clockCard = card;
        card.setId(View.generateViewId());
        card.setPadding(dp(22), dp(16), dp(22), dp(16));
        card.setBackground(Ui.glass(this, 22));
        focusable(card, 22, 1.03f, v -> {
            if (Prefs.moduleOn(this, "weather")) startActivity(new Intent(this, WeatherActivity.class));
        });
        left.addView(card, Ui.lp(-1, -2));

        clock = Ui.text(this, "", 62, Ui.WHITE, Ui.THIN);
        clock.setIncludeFontPadding(false);
        clock.setMaxLines(1);
        // wide fonts (Unbounded, Mona Sans...) shrink by themselves to fit the card
        clock.setAutoSizeTextTypeUniformWithConfiguration(36, 62, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        card.addView(clock, Ui.lp(-1, dp(76)));
        applyClockFont();
        date = Ui.text(this, "", 16, Ui.TEXT_SOFT, Ui.LIGHT);
        card.addView(date, margins(Ui.wrap(), 0, 6, 0, 0));

        LinearLayout wr = Ui.horizontal(this);
        weatherRow = wr;
        wr.setGravity(Gravity.CENTER_VERTICAL);
        wr.setVisibility(View.GONE);
        weatherIcon = new WeatherIcon(this);
        wr.addView(weatherIcon, Ui.lp(dp(30), dp(30)));
        LinearLayout wcol = Ui.vertical(this);
        weatherTemp = Ui.text(this, "", 15, Ui.WHITE, Ui.REGULAR);
        weatherTemp.setSingleLine(true);
        weatherTemp.setEllipsize(TextUtils.TruncateAt.END);
        wcol.addView(weatherTemp);
        weatherSub = Ui.text(this, "", 11, Ui.TEXT_FAINT, Ui.REGULAR);
        weatherSub.setSingleLine(true);
        wcol.addView(weatherSub, margins(Ui.wrap(), 0, 1, 0, 0));
        wr.addView(wcol, margins(Ui.lp(0, -2, 1f), 10, 0, 0, 0));
        card.addView(wr, margins(Ui.lp(-1, -2), 0, 12, 0, 0));

        // word of the day: the word and its first meaning; OK opens the full card
        LinearLayout word = Ui.vertical(this);
        wordCard = word;
        word.setId(View.generateViewId());
        word.setPadding(dp(22), dp(13), dp(22), dp(14));
        word.setBackground(Ui.glass(this, 18));
        focusable(word, 18, 1.03f, v -> startActivity(new Intent(this, WordActivity.class)));
        TextView wl = Ui.label(this, L.t("Word of the day"));
        wl.setTextSize(9);
        word.addView(wl);
        wordTitle = Ui.text(this, "", 23, Ui.WHITE, Words.SERIF_ITALIC);
        wordTitle.setSingleLine(true);
        wordTitle.setEllipsize(TextUtils.TruncateAt.END);
        word.addView(wordTitle, margins(Ui.lp(-1, -2), 0, 3, 0, 0));
        wordMeaning = Ui.text(this, "", 12, Ui.TEXT_SOFT, Ui.LIGHT);
        wordMeaning.setMaxLines(2);
        wordMeaning.setEllipsize(TextUtils.TruncateAt.END);
        word.addView(wordMeaning, margins(Ui.lp(-1, -2), 0, 3, 0, 0));
        left.addView(word, margins(Ui.lp(-1, -2), 0, 12, 0, 0));

        left.addView(new View(this), Ui.lp(-1, 0, 1f));

        // memory and network: compact box at the bottom right, below the apps (OK = status panel)
        final LinearLayout stats = Ui.vertical(this);
        this.statsBox = stats;
        stats.setId(View.generateViewId());
        stats.setPadding(dp(14), dp(10), dp(14), dp(11));
        stats.setBackground(Ui.glass(this, 14));
        stats.setFocusable(true);
        stats.setClickable(true);
        stats.setOnClickListener(v -> openStatus());
        stats.setOnFocusChangeListener((v, has) -> {
            stats.setBackground(has ? Ui.glassFocused(this, 14) : Ui.glass(this, 14));
            v.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f).setDuration(160).start();
        });
        LinearLayout ramRow = Ui.horizontal(this);
        ramRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView ramLabel = Ui.label(this, "RAM");
        ramLabel.setTextSize(9);
        ramRow.addView(ramLabel, Ui.wrap());
        LinearLayout track = Ui.horizontal(this);
        track.setBackground(Ui.round(this, 2, 0x26FFFFFF, 0, 0));
        ramUsed = new View(this);
        ramFree = new View(this);
        track.addView(ramUsed, Ui.lp(0, -1, 0.5f));
        track.addView(ramFree, Ui.lp(0, -1, 0.5f));
        ramRow.addView(track, margins(Ui.lp(0, dp(3), 1f), 8, 0, 8, 0));
        ramText = Ui.text(this, "", 11, Ui.TEXT_SOFT, Ui.REGULAR);
        ramRow.addView(ramText, Ui.wrap());
        stats.addView(ramRow, Ui.lp(-1, -2));
        netText = Ui.text(this, "", 11, Ui.TEXT_FAINT, Ui.REGULAR);
        netText.setSingleLine(true);
        netText.setEllipsize(TextUtils.TruncateAt.END);
        stats.addView(netText, margins(Ui.lp(-1, -2), 0, 5, 0, 0));
        LinearLayout chips = Ui.horizontal(this);
        chips.setClipChildren(false);
        chipSettings = Ui.chip(this, L.t("Settings"), v -> openSettings());
        chipKeys = Ui.chip(this, L.t("Keys"), v -> startActivity(new Intent(this, KeysActivity.class)));
        chipSettings.setId(View.generateViewId());
        chipKeys.setId(View.generateViewId());
        chips.addView(chipSettings);
        chips.addView(chipKeys, margins(Ui.wrap(), 10, 0, 0, 0));
        // explicit remote paths: banner -> clock/weather -> word -> buttons
        nowPlaying.setNextFocusDownId(clockCard.getId());
        clockCard.setNextFocusUpId(nowPlaying.getId());
        wordCard.setNextFocusUpId(clockCard.getId());
        wordCard.setNextFocusDownId(chipSettings.getId());
        View above = Prefs.moduleOn(this, "words") ? wordCard : clockCard; // without the word, skip its card
        clockCard.setNextFocusDownId(above == wordCard ? wordCard.getId() : chipSettings.getId());
        chipSettings.setNextFocusUpId(above.getId());
        chipKeys.setNextFocusUpId(above.getId());
        left.addView(chips, Ui.wrap());

        // ---------- right column: the apps ----------
        LinearLayout right = Ui.vertical(this);
        row.addView(right, margins(Ui.lp(0, -1, 1f), 30, 0, 0, 0));

        title = Ui.text(this, " ", 30, Ui.WHITE, Ui.LIGHT);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(dp(12), 0, 0, 0);
        right.addView(title, margins(Ui.lp(-1, -2), 0, 10, 0, 0));

        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipToPadding(false);
        scroll.setPadding(dp(10), dp(12), dp(10), dp(96)); // room for the box at the bottom right
        right.addView(scroll, margins(Ui.lp(-1, 0, 1f), 0, 8, 0, 0));

        LinearLayout content = Ui.vertical(this);
        content.setClipChildren(false);
        content.setClipToPadding(false);
        scroll.addView(content, new FrameLayout.LayoutParams(-1, -2));

        // "featured" row: large cards (chosen in Prefs.pinned)
        hero = Ui.horizontal(this);
        hero.setClipChildren(false);
        hero.setClipToPadding(false);
        content.addView(hero, Ui.lp(-1, -2));

        gridLabel = Ui.label(this, L.t("All apps"));
        gridLabel.setPadding(dp(8), 0, 0, 0);
        content.addView(gridLabel, margins(Ui.wrap(), 0, 18, 0, 4));

        grid = new GridLayout(this);
        grid.setColumnCount(COLS);
        grid.setClipChildren(false);
        grid.setClipToPadding(false);
        content.addView(grid, Ui.lp(-1, -2));
        return row;
    }

    private LinearLayout.LayoutParams margins(LinearLayout.LayoutParams lp, int l, int t, int r, int b) {
        lp.setMargins(dp(l), dp(t), dp(r), dp(b));
        return lp;
    }

    // ---------- apps ----------

    private void reload() {
        final Context app = getApplicationContext();
        new Thread(() -> {
            final List<Apps.Entry> list = Apps.load(app);
            h.post(() -> populate(list));
        }, "apps").start();
    }

    private void populate(List<Apps.Entry> list) {
        boolean hadFocus = firstLoad || grid.hasFocus() || hero.hasFocus() || getCurrentFocus() == null;
        firstLoad = false;
        grid.removeAllViews();
        hero.removeAllViews();
        tiles.clear();

        // separates the pinned apps (in the chosen order) from the others
        List<Apps.Entry> pinned = new ArrayList<>();
        List<Apps.Entry> rest = new ArrayList<>(list);
        for (String pkg : Prefs.pinned(this)) {
            for (Apps.Entry e : list) {
                if (e.pkg.equals(pkg)) {
                    pinned.add(e);
                    rest.remove(e);
                }
            }
        }
        // large cards as long as they fit in one row: 3 -> 184 dp, 4 -> 135 dp
        int heroW = pinned.isEmpty() ? 184 : Math.min(184, (596 - pinned.size() * 14) / pinned.size());
        int heroH = heroW * 9 / 16;
        for (int i = 0; i < pinned.size(); i++) {
            View t = tile(pinned.get(i), tiles.size(), heroW, heroH);
            LinearLayout.LayoutParams lp = Ui.lp(dp(heroW), dp(heroH));
            lp.setMargins(dp(7), dp(7), dp(7), dp(7));
            tiles.add(t);
            hero.addView(t, lp);
        }
        hero.setVisibility(pinned.isEmpty() ? View.GONE : View.VISIBLE);
        gridLabel.setVisibility(pinned.isEmpty() ? View.GONE : View.VISIBLE);
        int gridStart = tiles.size();
        for (Apps.Entry e : rest) {
            View t = tile(e, tiles.size(), 134, 75);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = dp(134);
            lp.height = dp(75);
            lp.setMargins(dp(7), dp(7), dp(7), dp(7));
            t.setLayoutParams(lp);
            tiles.add(t);
            grid.addView(t);
        }
        if (tiles.isEmpty()) {
            title.setText(L.t("No apps"));
            return;
        }
        int firstId = View.generateViewId();
        tiles.get(0).setId(firstId);
        nowPlaying.setNextFocusRightId(firstId);
        clockCard.setNextFocusRightId(firstId);
        wordCard.setNextFocusRightId(firstId);
        // from the first column, left always goes to the card
        for (int i = gridStart; i < tiles.size(); i += COLS) tiles.get(i).setNextFocusLeftId(clockCard.getId());
        if (gridStart > 0) tiles.get(0).setNextFocusLeftId(nowPlaying.getId());
        // down from apps with nothing below -> RAM/network box; up from there returns to the last app
        boolean onlyHero = gridStart >= tiles.size();
        for (int i = onlyHero ? 0 : gridStart; i < tiles.size(); i++) {
            // the ScrollView handles the down key itself and does not see the box (outside the scroll):
            // we intercept the key on the card itself, which gets it before the ScrollView
            boolean bottom = onlyHero || i + COLS >= tiles.size();
            tiles.get(i).setOnKeyListener(bottom ? (v, code, ev) -> {
                if (code != KeyEvent.KEYCODE_DPAD_DOWN) return false;
                if (ev.getAction() == KeyEvent.ACTION_DOWN) statsBox.requestFocus();
                return true;
            } : null);
        }
        View last = tiles.get(tiles.size() - 1);
        if (last.getId() == View.NO_ID) last.setId(View.generateViewId());
        statsBox.setNextFocusUpId(last.getId());
        timerChip.setNextFocusUpId(last.getId());
        timerChip.setNextFocusLeftId(chipKeys.getId());
        chipKeys.setNextFocusRightId(timerChip.getId());
        if (hadFocus) {
            focused = Math.min(focused, tiles.size() - 1);
            tiles.get(focused).requestFocus();
        }
    }

    private View tile(final Apps.Entry e, final int index, int wDp, int hDp) {
        final FrameLayout f = new FrameLayout(this);
        final float zoom = wDp > 150 ? 1.07f : 1.1f;

        GradientDrawable bg = Ui.round(this, 10, e.banner != null ? 0xFF15182A : mix(e.color, 0xFF0B0E1A, 0.55f), 0, 0);
        f.setBackground(bg);
        f.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        f.setClipToOutline(true);

        if (e.banner != null) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(e.banner);
            f.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        } else {
            LinearLayout col = Ui.vertical(this);
            col.setGravity(Gravity.CENTER);
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(e.icon);
            col.addView(iv, Ui.lp(dp(hDp * 0.45f), dp(hDp * 0.45f)));
            TextView tv = Ui.text(this, e.label, 11, Ui.TEXT, Ui.REGULAR);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setPadding(dp(8), dp(4), dp(8), 0);
            col.addView(tv, Ui.wrap());
            f.addView(col, new FrameLayout.LayoutParams(-1, -1));
        }

        final GradientDrawable ring = Ui.round(this, 10, 0x00000000, 0xF2FFFFFF, 2);
        f.setFocusable(true);
        f.setClickable(true);
        f.setOnClickListener(v -> {
            v.animate().scaleX(1.02f).scaleY(1.02f).setDuration(90)
                    .withEndAction(() -> v.animate().scaleX(zoom).scaleY(zoom).setDuration(90).start()).start();
            Apps.launch(this, e.pkg);
        });
        f.setOnFocusChangeListener((v, has) -> {
            v.animate().scaleX(has ? zoom : 1f).scaleY(has ? zoom : 1f)
                    .translationZ(has ? dp(14) : 0).setDuration(170).start();
            f.setForeground(has ? ring : null);
            if (has) {
                focused = index;
                setTitle(e.label);
                ambient.setAccent(e.color);
            }
        });
        return f;
    }

    private void setTitle(String s) {
        title.setText(s);
        title.setAlpha(0.35f);
        title.animate().alpha(1f).setDuration(220).start();
    }

    private static int mix(int a, int b, float t) {
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return 0xFF000000
                | (Math.round(ar + (br - ar) * t) << 16)
                | (Math.round(ag + (bg - ag) * t) << 8)
                | Math.round(ab + (bb - ab) * t);
    }

    // ---------- clock, weather, status ----------

    private void updateClock() {
        Date now = new Date();
        clock.setText(new SimpleDateFormat("HH:mm", L.locale()).format(now));
        String d = new SimpleDateFormat("EEEE d MMMM", L.locale()).format(now);
        date.setText(d.isEmpty() ? d : Character.toUpperCase(d.charAt(0)) + d.substring(1));
        updateWord();
        updateTimer();
    }

    private void updateTimer() {
        long at = Sleep.at(this);
        timerChip.setText(at > 0 ? L.t("Off at ") + Sleep.clock(at) : "Timer");
    }

    private void updateWord() {
        if (!Prefs.moduleOn(this, "words")) {
            wordCard.setVisibility(View.GONE);
            return;
        }
        long day = Words.today();
        Words.Entry e = Words.forDay(this, day);
        if (e == null) {
            wordCard.setVisibility(View.GONE);
            return;
        }
        wordCard.setVisibility(View.VISIBLE);
        wordTitle.setText(e.word);
        wordMeaning.setText(e.meanings.isEmpty() ? "" : e.meanings.get(0));
    }

    /** Glass card that takes focus: lit border and slight enlargement. */
    private void focusable(final View v, final float radius, final float zoom, View.OnClickListener click) {
        v.setFocusable(true);
        v.setClickable(true);
        v.setOnClickListener(click);
        v.setOnFocusChangeListener((x, has) -> {
            x.setBackground(has ? Ui.glassFocused(this, radius) : Ui.glass(this, radius));
            x.animate().scaleX(has ? zoom : 1f).scaleY(has ? zoom : 1f).setDuration(160).start();
        });
    }

    private void updateStats() {
        long[] m = SysInfo.memory(this);
        long avail = m[0], total = Math.max(1, m[1]);
        float used = 1f - avail / (float) total;
        boolean low = m[2] == 1 || avail < total * 0.15f;
        ((LinearLayout.LayoutParams) ramUsed.getLayoutParams()).weight = used;
        ((LinearLayout.LayoutParams) ramFree.getLayoutParams()).weight = 1f - used;
        ramUsed.setBackground(Ui.round(this, 3, low ? Ui.AMBER : 0xE6FFFFFF, 0, 0));
        ramUsed.requestLayout();
        ramText.setText(Ui.mb(avail) + L.t(" free"));
        ramText.setTextColor(low ? Ui.AMBER : Ui.TEXT_SOFT);

        String ip = SysInfo.ip();
        android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        int rssi = Integer.MIN_VALUE;
        if (wm != null && wm.getConnectionInfo() != null && wm.getConnectionInfo().getNetworkId() != -1) {
            rssi = wm.getConnectionInfo().getRssi();
        }
        netText.setText(ip == null ? L.t("Not connected") : SysInfo.wifiQuality(rssi) + "  ·  " + ip);
    }

    private void maybeWeather() {
        if (!Prefs.moduleOn(this, "weather")) {
            weatherRow.setVisibility(View.GONE);
            return;
        }
        String lat = Prefs.lat(this), lon = Prefs.lon(this);
        showWeather(Weather.parse(Prefs.weatherJson(this)));
        if (weatherBusy || System.currentTimeMillis() - Prefs.weatherTs(this) < WEATHER_EVERY) return;
        weatherBusy = true;
        final Context app = getApplicationContext();
        new Thread(() -> {
            String json = Weather.fetchJson(lat, lon);
            if (json != null) Prefs.setWeather(app, json, System.currentTimeMillis());
            h.post(() -> {
                weatherBusy = false;
                if (json != null) showWeather(Weather.parse(json));
            });
        }, "weather").start();
    }

    private void showWeather(Weather.Forecast f) {
        if (f == null) return;
        weatherIcon.set(Weather.iconCode(f), f.day);
        weatherTemp.setText(f.temp + "°  " + Weather.describe(f.code));
        if (f.rainAt != null) {
            weatherSub.setText(L.t("Rain around ") + f.rainAt + "  ·  " + f.rainPop + "%");
            weatherSub.setTextColor(0xFF9CCBFF);
        } else {
            weatherSub.setText(Prefs.city(this) + "  ·  " + f.max + "° / " + f.min + "°");
            weatherSub.setTextColor(Ui.TEXT_FAINT);
        }
        weatherRow.setVisibility(View.VISIBLE);
    }

    // ---------- actions ----------

    private void openStatus() {
        startActivity(new Intent(this, StatusActivity.class));
    }

    private void openSettings() {
        try {
            // on Fire OS ACTION_SETTINGS ends in an empty handler: we use our own panel
            startActivity(new Intent(this, SettingsHubActivity.class));
        } catch (Exception ignored) { }
    }

    // ---------- life cycle ----------

    @Override protected void onStart() {
        super.onStart();
        Prefs.setAmazonUntil(this, 0);
        applyClockFont();
        registerReceiver(tick, new IntentFilter(Intent.ACTION_TIME_TICK));
        h.removeCallbacks(minute);
        h.post(minute);
        maybeWeather();
        h.removeCallbacks(stats);
        h.post(stats);
        ambient.resume();
        nowPlaying.resume();
        disc.start();
        h.removeCallbacks(mediaPoll);
        h.post(mediaPoll);
    }

    @Override protected void onResume() {
        super.onResume();
        applyClockFont(); // changed from the Settings panel, which sits above the home
        updateTimer();    // set or cancelled from the timer screen
    }

    @Override protected void onStop() {
        super.onStop();
        try { unregisterReceiver(tick); } catch (Exception ignored) { }
        h.removeCallbacks(stats);
        h.removeCallbacks(minute);
        ambient.pause();
        nowPlaying.pause();
        disc.stop();
        h.removeCallbacks(mediaPoll);
    }

    private String clockFont;

    private void applyClockFont() {
        String f = ClockFonts.current(this);
        if (f.equals(clockFont)) return;
        clockFont = f;
        clock.setTypeface(ClockFonts.load(this, f));
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        applyClockFont();
        // Home pressed while already here: back to the first app
        if (!tiles.isEmpty() && hasWindowFocus()) {
            scroll.smoothScrollTo(0, 0);
            tiles.get(0).requestFocus();
        }
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            openStatus();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override public void onBackPressed() {
        // the home does not close: Back does nothing
    }

    @Override protected void onDestroy() {
        if (live == this) live = null;
        try { unregisterReceiver(packages); } catch (Exception ignored) { }
        super.onDestroy();
    }

}
