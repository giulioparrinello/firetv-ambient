package dev.ambient.launcher;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Shortcuts to the Fire TV settings.
 *
 * On Fire OS 7 the main settings page lives inside the Amazon home (with its ads).
 * These four sections are separate activities and open directly; the others (display and
 * sound, account, preferences) need a permission reserved to Amazon, so they go through
 * the full page.
 */
public class SettingsHubActivity extends Activity {
    private static final String PKG = "com.amazon.tv.settings.v2";

    private int dp(float v) { return Ui.dp(this, v); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xB3000000);
        root.setOnClickListener(v -> finish());

        LinearLayout panel = Ui.vertical(this);
        panel.setBackground(Ui.panel(this));
        panel.setPadding(dp(36), dp(28), dp(36), dp(28));
        panel.setClipChildren(false);
        panel.setClipToPadding(false);
        panel.setClickable(true);
        root.addView(panel, new FrameLayout.LayoutParams(dp(760), -2, Gravity.CENTER));

        panel.addView(Ui.text(this, L.t("Settings"), 30, Ui.WHITE, Ui.LIGHT));
        panel.addView(Ui.divider(this), lpm(Ui.lp(-1, 1), 0, 16, 0, 20));

        LinearLayout row1 = row();
        TextView first = Ui.chip(this, L.t("Network"), v -> open("tv.network.NetworkActivity"));
        row1.addView(first);
        row1.addView(Ui.chip(this, L.t("Apps"), v -> open("tv.applications.ApplicationsActivity")), gap());
        row1.addView(Ui.chip(this, L.t("Remotes and Bluetooth"),
                v -> open("tv.controllers_bluetooth_devices.ControllersAndBluetoothActivity")), gap());
        row1.addView(Ui.chip(this, L.t("My Fire TV"), v -> open("tv.device.DeviceActivity")), gap());
        panel.addView(row1);

        panel.addView(Ui.label(this, "Ambient"), lpm(Ui.wrap(), 0, 24, 0, 10));
        LinearLayout rowA = row();
        rowA.addView(Ui.chip(this, L.t("Clock font"), v -> {
            startActivity(new Intent(this, FontActivity.class));
            finish();
        }));
        panel.addView(rowA);

        panel.addView(Ui.label(this, L.t("Display and sound, account, preferences")), lpm(Ui.wrap(), 0, 24, 0, 10));
        LinearLayout row2 = row();
        row2.addView(Ui.chip(this, L.t("All settings"), v -> {
            GuardService.openAmazonSettings(this);
            finish();
        }));
        TextView note = Ui.text(this, L.t("These open in Amazon's page: Ambient leaves it alone for 10 minutes."),
                13, Ui.TEXT_FAINT, Ui.REGULAR);
        note.setGravity(Gravity.CENTER_VERTICAL);
        row2.addView(note, lpm(Ui.lp(0, -1, 1f), 16, 0, 0, 0));
        panel.addView(row2, Ui.lp(-1, -2));

        setContentView(root);
        first.requestFocus();
    }

    private LinearLayout row() {
        LinearLayout r = Ui.horizontal(this);
        r.setClipChildren(false);
        r.setClipToPadding(false);
        return r;
    }

    private LinearLayout.LayoutParams gap() {
        return lpm(Ui.wrap(), 10, 0, 0, 0);
    }

    private LinearLayout.LayoutParams lpm(LinearLayout.LayoutParams lp, int l, int t, int r, int b) {
        lp.setMargins(dp(l), dp(t), dp(r), dp(b));
        return lp;
    }

    private void open(String cls) {
        try {
            startActivity(new Intent().setClassName(PKG, PKG + "." + cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
        } catch (Exception e) {
            Toast.makeText(this, L.t("This section doesn't open on this model"), Toast.LENGTH_SHORT).show();
        }
    }
}
