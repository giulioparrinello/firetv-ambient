package dev.ambient.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Opens Ambient right after boot (the service then keeps the Amazon home away). */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) return;
        Sleep.restore(c);
        if (!Prefs.replaceHome(c)) return;
        GuardService.goHome(c, false);
    }
}
