package dev.ambient.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Key remapping: press a key on the remote, choose what it should do.
 * Arrows, OK, Back, volume and power always keep their system behaviour.
 */
public class KeysActivity extends Activity implements GuardService.KeyListener {
    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView status, homeToggle;
    private LinearLayout list;
    private boolean dialogOpen;
    private List<Apps.Entry> apps = new ArrayList<>();

    private int dp(float v) { return Ui.dp(this, v); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xB3000000);

        LinearLayout panel = Ui.vertical(this);
        panel.setBackground(Ui.panel(this));
        panel.setClipChildren(false);
        panel.setClipToPadding(false);
        panel.setPadding(dp(36), dp(28), dp(36), dp(26));
        root.addView(panel, new FrameLayout.LayoutParams(dp(700), -2, Gravity.CENTER));

        panel.addView(Ui.text(this, L.t("Remote keys"), 30, Ui.WHITE, Ui.LIGHT));
        TextView info = Ui.text(this,
                L.t("Press a key on the remote and choose what it does. ")
                        + L.t("Arrows, OK, Back, volume and power keep working as usual."),
                14, Ui.TEXT_SOFT, Ui.REGULAR);
        info.setLineSpacing(dp(3), 1f);
        panel.addView(info, lpm(Ui.lp(-1, -2), 0, 8, 0, 0));

        status = Ui.text(this, "", 20, Ui.WHITE, Ui.LIGHT);
        status.setGravity(Gravity.CENTER);
        status.setBackground(Ui.round(this, 16, 0x14FFFFFF, 0x26FFFFFF, 1));
        status.setPadding(dp(16), dp(18), dp(16), dp(18));
        panel.addView(status, lpm(Ui.lp(-1, -2), 0, 18, 0, 0));

        panel.addView(Ui.label(this, L.t("Assigned")), lpm(Ui.wrap(), 0, 20, 0, 0));
        list = Ui.vertical(this);
        list.setClipChildren(false);
        panel.addView(list, lpm(Ui.lp(-1, -2), 0, 8, 0, 0));

        LinearLayout bottom = Ui.horizontal(this);
        bottom.setClipChildren(false);
        homeToggle = Ui.chip(this, "", v -> {
            Prefs.setReplaceHome(this, !Prefs.replaceHome(this));
            refresh();
        });
        bottom.addView(homeToggle);
        bottom.addView(new View(this), Ui.lp(0, 1, 1f));
        bottom.addView(Ui.chip(this, L.t("Close"), v -> finish()));
        panel.addView(bottom, lpm(Ui.lp(-1, -2), 0, 20, 0, 0));

        setContentView(root);
        homeToggle.requestFocus();

        final Context app = getApplicationContext();
        new Thread(() -> {
            final List<Apps.Entry> l = Apps.load(app);
            h.post(() -> apps = l);
        }, "apps").start();
        refresh();
    }

    private LinearLayout.LayoutParams lpm(LinearLayout.LayoutParams lp, int l, int t, int r, int b) {
        lp.setMargins(dp(l), dp(t), dp(r), dp(b));
        return lp;
    }

    @Override protected void onResume() {
        super.onResume();
        listen(true);
    }

    @Override protected void onPause() {
        listen(false);
        super.onPause();
    }

    private void listen(boolean on) {
        GuardService.listener = on && !dialogOpen ? this : null;
        if (GuardService.instance == null) {
            status.setText(L.t("Service is off: run install.ps1 on your PC"));
            status.setTextColor(Ui.AMBER);
        } else if (on) {
            status.setText(L.t("Listening: press a key on the remote"));
            status.setTextColor(Ui.WHITE);
        }
    }

    private void refresh() {
        homeToggle.setText(Prefs.replaceHome(this) ? L.t("Home key: Ambient") : L.t("Home key: Amazon"));
        list.removeAllViews();
        Map<Integer, String> map = Prefs.keyMap(this);
        if (map.isEmpty()) {
            list.addView(Ui.text(this, L.t("No keys assigned."), 14, Ui.TEXT_FAINT, Ui.REGULAR));
            return;
        }
        for (Map.Entry<Integer, String> e : map.entrySet()) {
            final int code = e.getKey();
            TextView row = Ui.chip(this, keyName(code) + "   →   " + GuardService.describe(this, e.getValue()),
                    v -> choose(code));
            row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            list.addView(row, lpm(Ui.lp(-1, -2), 0, 0, 0, 8));
        }
    }

    /** Called by the service when you press a key. */
    @Override public void onKey(int keyCode) {
        if (dialogOpen) return;
        status.setText(L.t("You pressed: ") + keyName(keyCode));
        choose(keyCode);
    }

    /** If the service is off, at least show the keys that reach the app. */
    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (GuardService.instance == null && !GuardService.isReserved(keyCode) && keyCode != KeyEvent.KEYCODE_MENU) {
            status.setText(L.t("Received ") + keyName(keyCode) + " (" + keyCode + L.t("), but it can't be remapped while the service is off"));
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void choose(final int code) {
        final List<String> labels = new ArrayList<>();
        final List<String> actions = new ArrayList<>();
        labels.add(L.t("None (normal behaviour)"));
        actions.add(null);
        labels.add(L.t("Open Ambient"));
        actions.add("home");
        labels.add(L.t("Status panel"));
        actions.add("status");
        labels.add("Standby");
        actions.add("sleep");
        for (Apps.Entry e : apps) {
            labels.add(L.t("Open ") + e.label);
            actions.add("app:" + e.pkg);
        }
        dialogOpen = true;
        GuardService.listener = null;
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(keyName(code))
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    Prefs.setKeyAction(this, code, actions.get(which));
                    refresh();
                })
                .setOnDismissListener(d -> {
                    dialogOpen = false;
                    listen(true);
                })
                .show();
    }

    static String keyName(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_MENU: return "Menu ☰";
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: return L.t("Play / Pause");
            case KeyEvent.KEYCODE_MEDIA_REWIND: return L.t("Rewind");
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: return L.t("Fast forward");
            case KeyEvent.KEYCODE_SETTINGS: return L.t("Settings");
            case KeyEvent.KEYCODE_TV: return "TV";
            case KeyEvent.KEYCODE_GUIDE: return L.t("Guide");
            case KeyEvent.KEYCODE_CAPTIONS: return L.t("Subtitles");
            case KeyEvent.KEYCODE_SEARCH: return L.t("Search");
            case KeyEvent.KEYCODE_PROG_RED: return L.t("Red");
            case KeyEvent.KEYCODE_PROG_GREEN: return L.t("Green");
            case KeyEvent.KEYCODE_PROG_YELLOW: return L.t("Yellow");
            case KeyEvent.KEYCODE_PROG_BLUE: return L.t("Blue");
            default:
                String s = KeyEvent.keyCodeToString(code);
                return s.startsWith("KEYCODE_") ? s.substring(8).replace('_', ' ') : L.t("Key ") + code;
        }
    }
}
