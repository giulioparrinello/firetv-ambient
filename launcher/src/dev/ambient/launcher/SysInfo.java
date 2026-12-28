package dev.ambient.launcher;

import android.app.ActivityManager;
import android.content.Context;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Environment;
import android.os.StatFs;
import android.os.SystemClock;
import android.provider.Settings;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.List;

/** Numbers for the status panel. Nothing here needs root. */
final class SysInfo {
    private SysInfo() {}

    static final class Proc {
        String name;   // process name, e.g. com.netflix.ninja or com.foo:service
        String pkg;    // part before the colon
        String oom;    // Android category from the LRU list: fore, vis, prcp, cch, prev, svcb...
        int pssMb;
    }

    static final class Snapshot {
        long availMb, totalMb;
        boolean lowMemory;
        long swapUsedMb = -1, swapTotalMb = -1;
        List<Proc> procs;          // null if the DUMP permission is missing
        String ip;
        int rssi = Integer.MIN_VALUE, linkMbps;
        boolean adb;
        String adbPort;
        long uptimeMs;
        long storageFreeMb, storageTotalMb;
        String firmware;
    }

    static long[] memory(Context c) {
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        return new long[]{mi.availMem >> 20, mi.totalMem >> 20, mi.lowMemory ? 1 : 0};
    }

    static Snapshot snapshot(Context c, boolean withProcs) {
        Snapshot s = new Snapshot();
        long[] m = memory(c);
        s.availMb = m[0];
        s.totalMb = m[1];
        s.lowMemory = m[2] == 1;
        if (withProcs) readMeminfo(s);
        s.ip = ip();
        WifiManager wm = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (wm != null) {
            WifiInfo wi = wm.getConnectionInfo();
            if (wi != null && wi.getNetworkId() != -1) {
                s.rssi = wi.getRssi();
                s.linkMbps = wi.getLinkSpeed();
            }
        }
        s.adb = Settings.Global.getInt(c.getContentResolver(), Settings.Global.ADB_ENABLED, 0) == 1;
        s.adbPort = prop("service.adb.tcp.port");
        s.uptimeMs = SystemClock.elapsedRealtime();
        try {
            StatFs fs = new StatFs(Environment.getDataDirectory().getPath());
            s.storageFreeMb = fs.getAvailableBytes() >> 20;
            s.storageTotalMb = fs.getTotalBytes() >> 20;
        } catch (Exception ignored) { }
        s.firmware = prop("ro.build.version.name");
        return s;
    }

    private static final Pattern REC = Pattern.compile("ProcessRecord\\{\\w+ (\\d+):([^/\\s]+)/");
    private static final Pattern PSS = Pattern.compile("lastPss=([0-9.,]+)\\s*([kKMG]?B)");
    private static final Pattern LRU = Pattern.compile("#\\s*\\d+:\\s+(\\S+)\\s.*?\\s(\\d+):([^/\\s]+)/");

    /**
     * Processes and memory from "dumpsys activity processes" (activity service: reachable by apps,
     * needs the DUMP permission granted over adb). The meminfo service is blocked by SELinux instead.
     */
    private static void readMeminfo(Snapshot s) {
        Map<Integer, Integer> pss = new HashMap<>();
        Map<Integer, String> names = new HashMap<>();
        Map<Integer, String> oom = new HashMap<>();
        Process p = null;
        try {
            p = Runtime.getRuntime().exec(new String[]{"dumpsys", "activity", "processes"});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line;
            int pid = -1;
            while ((line = r.readLine()) != null) {
                Matcher m = REC.matcher(line);
                if (m.find()) {
                    pid = Integer.parseInt(m.group(1));
                    names.put(pid, m.group(2));
                }
                m = PSS.matcher(line);
                if (pid > 0 && m.find()) {
                    pss.put(pid, toMb(m.group(1), m.group(2)));
                    pid = -1;
                    continue;
                }
                m = LRU.matcher(line);
                if (line.contains("trm:") && m.find()) {
                    oom.put(Integer.parseInt(m.group(2)), m.group(1));
                }
            }
            p.waitFor();
        } catch (Exception ignored) {
        } finally {
            if (p != null) p.destroy();
        }
        List<Proc> list = new ArrayList<>();
        for (Map.Entry<Integer, Integer> e : pss.entrySet()) {
            String name = names.get(e.getKey());
            if (name == null || name.equals("system")) continue;
            Proc x = new Proc();
            x.name = name;
            int colon = name.indexOf(':');
            x.pkg = colon > 0 ? name.substring(0, colon) : name;
            x.oom = oom.containsKey(e.getKey()) ? oom.get(e.getKey()) : "?";
            x.pssMb = e.getValue();
            list.add(x);
        }
        if (!list.isEmpty()) {
            Collections.sort(list, (a, b) -> b.pssMb - a.pssMb);
            s.procs = list;
        }
        readSwap(s);
    }

    private static int toMb(String num, String unit) {
        try {
            double v = Double.parseDouble(num.replace(',', '.'));
            switch (unit.toUpperCase(Locale.ROOT)) {
                case "GB": return (int) Math.round(v * 1024);
                case "MB": return (int) Math.round(v);
                case "KB": return (int) Math.round(v / 1024);
                default: return 0;
            }
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static void readSwap(Snapshot s) {
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/meminfo"))) {
            long total = -1, free = -1;
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("SwapTotal:")) total = kb(line);
                else if (line.startsWith("SwapFree:")) free = kb(line);
            }
            if (total > 0 && free >= 0) {
                s.swapTotalMb = total / 1024;
                s.swapUsedMb = (total - free) / 1024;
            }
        } catch (Exception ignored) { }
    }

    private static long kb(String line) {
        String[] f = line.trim().split("\\s+");
        return f.length >= 2 ? Long.parseLong(f[1]) : -1;
    }

    static String ip() {
        try {
            Enumeration<NetworkInterface> it = NetworkInterface.getNetworkInterfaces();
            if (it == null) return null;
            for (NetworkInterface ni : Collections.list(it)) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) return a.getHostAddress();
                }
            }
        } catch (Exception ignored) { }
        return null;
    }

    static String wifiQuality(int rssi) {
        if (rssi == Integer.MIN_VALUE) return L.t("wired");
        if (rssi >= -55) return L.t("Wi-Fi excellent");
        if (rssi >= -67) return L.t("Wi-Fi good");
        if (rssi >= -75) return L.t("Wi-Fi fair");
        return L.t("Wi-Fi weak");
    }

    static String uptime(long ms) {
        long min = ms / 60000, h = min / 60, d = h / 24;
        if (d > 0) return d + " g " + (h % 24) + " h";
        if (h > 0) return h + " h " + (min % 60) + " min";
        return min + " min";
    }

    static String prop(String key) {
        Process p = null;
        try {
            p = Runtime.getRuntime().exec(new String[]{"getprop", key});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String v = r.readLine();
            p.waitFor();
            return v == null ? "" : v.trim();
        } catch (Exception e) {
            return "";
        } finally {
            if (p != null) p.destroy();
        }
    }
}
