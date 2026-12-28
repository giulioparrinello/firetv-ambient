package dev.ambient.launcher;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Status panel: memory, processes, system, network. Opens above any app. */
public class StatusActivity extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private volatile boolean alive;
    private volatile SysInfo.Snapshot last;

    private TextView memBig, memSub, sysText, netText, feedback;
    private View memUsed, memFree;
    private LinearLayout procList;

    private int dp(float v) { return Ui.dp(this, v); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xB3000000);
        root.setOnClickListener(v -> finish());

        LinearLayout panel = Ui.vertical(this);
        panel.setBackground(Ui.panel(this));
        panel.setPadding(dp(36), dp(28), dp(36), dp(26));
        panel.setClickable(true);
        panel.setClipChildren(false);
        panel.setClipToPadding(false);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(dp(860), -2, Gravity.CENTER);
        root.addView(panel, plp);

        LinearLayout head = Ui.horizontal(this);
        head.setGravity(Gravity.BOTTOM);
        head.addView(Ui.text(this, L.t("Status"), 30, Ui.WHITE, Ui.LIGHT));
        head.addView(new View(this), Ui.lp(0, 1, 1f));
        TextView hint = Ui.text(this, L.t("Back to close"), 12, Ui.TEXT_FAINT, Ui.REGULAR);
        head.addView(hint);
        panel.addView(head);
        panel.addView(Ui.divider(this), lpm(Ui.lp(-1, 1), 0, 16, 0, 18));

        LinearLayout cols = Ui.horizontal(this);
        panel.addView(cols, Ui.lp(-1, -2));

        // memory
        LinearLayout mem = Ui.vertical(this);
        cols.addView(mem, Ui.lp(0, -2, 1.25f));
        mem.addView(Ui.label(this, L.t("Memory")));
        memBig = Ui.text(this, "", 40, Ui.WHITE, Ui.THIN);
        mem.addView(memBig, lpm(Ui.wrap(), 0, 4, 0, 0));
        LinearLayout track = Ui.horizontal(this);
        track.setBackground(Ui.round(this, 3, 0x26FFFFFF, 0, 0));
        memUsed = new View(this);
        memFree = new View(this);
        track.addView(memUsed, Ui.lp(0, -1, 0.5f));
        track.addView(memFree, Ui.lp(0, -1, 0.5f));
        mem.addView(track, lpm(Ui.lp(dp(250), dp(5)), 0, 6, 0, 0));
        memSub = Ui.text(this, "", 13, Ui.TEXT_SOFT, Ui.REGULAR);
        mem.addView(memSub, lpm(Ui.wrap(), 0, 8, 0, 0));
        mem.addView(Ui.label(this, L.t("Used by")), lpm(Ui.wrap(), 0, 16, 0, 0));
        procList = Ui.vertical(this);
        mem.addView(procList, lpm(Ui.lp(dp(270), -2), 0, 6, 0, 0));

        // system
        LinearLayout sys = Ui.vertical(this);
        cols.addView(sys, lpm(Ui.lp(0, -2, 1f), 24, 0, 0, 0));
        sys.addView(Ui.label(this, L.t("System")));
        sysText = Ui.text(this, "", 14, Ui.TEXT, Ui.REGULAR);
        sysText.setLineSpacing(dp(5), 1f);
        sys.addView(sysText, lpm(Ui.wrap(), 0, 8, 0, 0));

        // network
        LinearLayout net = Ui.vertical(this);
        cols.addView(net, lpm(Ui.lp(0, -2, 1f), 24, 0, 0, 0));
        net.addView(Ui.label(this, L.t("Network")));
        netText = Ui.text(this, "", 14, Ui.TEXT, Ui.REGULAR);
        netText.setLineSpacing(dp(5), 1f);
        net.addView(netText, lpm(Ui.wrap(), 0, 8, 0, 0));

        panel.addView(Ui.divider(this), lpm(Ui.lp(-1, 1), 0, 20, 0, 18));

        LinearLayout actions = Ui.horizontal(this);
        actions.setClipChildren(false);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        TextView free = Ui.chip(this, L.t("Free memory"), v -> freeMemory());
        actions.addView(free);
        actions.addView(Ui.chip(this, L.t("Amazon home"), v -> {
            GuardService.openAmazonHome(this);
            finish();
        }), lpm(Ui.wrap(), 10, 0, 0, 0));
        actions.addView(Ui.chip(this, "Standby", v -> {
            finish();
            h.postDelayed(() -> GuardService.sleep(getApplicationContext()), 250);
        }), lpm(Ui.wrap(), 10, 0, 0, 0));
        feedback = Ui.text(this, "", 14, Ui.TEXT_SOFT, Ui.REGULAR);
        feedback.setGravity(Gravity.END);
        actions.addView(feedback, lpm(Ui.lp(0, -2, 1f), 16, 0, 0, 0));
        panel.addView(actions, Ui.lp(-1, -2));

        setContentView(root);
        free.requestFocus();
        render(SysInfo.snapshot(this, false));
    }

    private LinearLayout.LayoutParams lpm(LinearLayout.LayoutParams lp, int l, int t, int r, int b) {
        lp.setMargins(dp(l), dp(t), dp(r), dp(b));
        return lp;
    }

    @Override protected void onStart() {
        super.onStart();
        alive = true;
        final Context app = getApplicationContext();
        new Thread(() -> {
            while (alive) {
                final SysInfo.Snapshot s = SysInfo.snapshot(app, true);
                last = s;
                h.post(() -> { if (alive) render(s); });
                SystemClock.sleep(4000);
            }
        }, "status").start();
    }

    @Override protected void onStop() {
        alive = false;
        super.onStop();
    }

    private void render(SysInfo.Snapshot s) {
        long total = Math.max(1, s.totalMb);
        float used = 1f - s.availMb / (float) total;
        boolean low = s.lowMemory || s.availMb < total * 0.15f;
        memBig.setText(Ui.mb(s.availMb) + L.t(" free"));
        memBig.setTextColor(low ? Ui.AMBER : Ui.WHITE);
        ((LinearLayout.LayoutParams) memUsed.getLayoutParams()).weight = used;
        ((LinearLayout.LayoutParams) memFree.getLayoutParams()).weight = 1f - used;
        memUsed.setBackground(Ui.round(this, 3, low ? Ui.AMBER : 0xE6FFFFFF, 0, 0));
        memUsed.requestLayout();
        String sub = L.t("of ") + Ui.mb(total);
        if (s.swapTotalMb > 0) sub += "  ·  swap " + s.swapUsedMb + " / " + s.swapTotalMb + " MB";
        memSub.setText(sub);

        if (s.procs != null) {
            procList.removeAllViews();
            int n = 0;
            for (SysInfo.Proc p : s.procs) {
                if (n >= 7) break;
                procList.addView(procRow(p));
                n++;
            }
        } else {
            procList.removeAllViews();
            TextView t = Ui.text(this, last == null ? L.t("Loading…")
                    : L.t("List unavailable: run install.ps1 to grant permissions."),
                    13, Ui.TEXT_FAINT, Ui.REGULAR);
            procList.addView(t);
        }

        StringBuilder sys = new StringBuilder();
        sys.append(android.os.Build.MODEL).append('\n');
        if (!s.firmware.isEmpty()) sys.append(s.firmware.replaceAll("\\s*\\(.*\\)", "")).append('\n');
        sys.append(L.t("On for ")).append(SysInfo.uptime(s.uptimeMs)).append('\n');
        sys.append(L.t("Free space ")).append(Ui.mb(s.storageFreeMb)).append(L.t(" of ")).append(Ui.mb(s.storageTotalMb));
        sysText.setText(sys);

        StringBuilder net = new StringBuilder();
        net.append(s.ip == null ? L.t("Not connected") : s.ip).append('\n');
        if (s.rssi != Integer.MIN_VALUE) {
            net.append(SysInfo.wifiQuality(s.rssi)).append(" (").append(s.rssi).append(" dBm)").append('\n');
            net.append(L.t("Link ")).append(s.linkMbps).append(" Mbps").append('\n');
        }
        String port = TextUtils.isEmpty(s.adbPort) || "-1".equals(s.adbPort) ? "" : L.t(" on port ") + s.adbPort;
        net.append(s.adb ? L.t("ADB debugging on") + port : L.t("ADB debugging off"));
        netText.setText(net);
    }

    private View procRow(SysInfo.Proc p) {
        LinearLayout row = Ui.horizontal(this);
        String name = Apps.label(this, p.pkg);
        if (p.name.contains(":")) name += L.t(" (service)");
        TextView n = Ui.text(this, name, 13, isBackground(p) ? Ui.TEXT_FAINT : Ui.TEXT, Ui.REGULAR);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(n, Ui.lp(0, -2, 1f));
        row.addView(Ui.text(this, p.pssMb + " MB", 13, Ui.TEXT_SOFT, Ui.REGULAR));
        row.setPadding(0, dp(2), 0, dp(2));
        return row;
    }

    private static boolean isBackground(SysInfo.Proc p) {
        return p.oom.startsWith("cch") || p.oom.equals("prev") || p.oom.startsWith("svcb") || p.oom.equals("home");
    }

    /**
     * Asks Android to close background apps. killBackgroundProcesses only touches processes that
     * Android itself considers expendable: foreground apps are left alone.
     */
    private void freeMemory() {
        feedback.setText(L.t("Freeing…"));
        final Context app = getApplicationContext();
        final SysInfo.Snapshot snap = last;
        new Thread(() -> {
            long before = SysInfo.memory(app)[0];
            ActivityManager am = (ActivityManager) app.getSystemService(ACTIVITY_SERVICE);
            Set<String> pkgs = new LinkedHashSet<>();
            if (snap != null && snap.procs != null) {
                for (SysInfo.Proc p : snap.procs) pkgs.add(p.pkg);
            }
            List<Apps.Entry> apps = Apps.load(app);
            for (Apps.Entry e : apps) pkgs.add(e.pkg);
            pkgs.add("com.amazon.firebat");
            pkgs.add("com.amazon.venezia");
            pkgs.add(GuardService.AMAZON);
            pkgs.remove(getPackageName());
            pkgs.remove("system");
            int n = 0;
            for (String p : new ArrayList<>(pkgs)) {
                try {
                    am.killBackgroundProcesses(p);
                    n++;
                } catch (Exception ignored) { }
            }
            SystemClock.sleep(1500);
            long after = SysInfo.memory(app)[0];
            final long gained = after - before;
            h.post(() -> feedback.setText(gained > 4 ? L.t("Freed ") + gained + " MB" : L.t("Nothing to free")));
        }, "free").start();
    }
}
