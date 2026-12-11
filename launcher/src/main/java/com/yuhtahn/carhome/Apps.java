package com.yuhtahn.carhome;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Danh sách app, app ghim và app cho ô bên trái. */
final class Apps {
    static final String PREFS = "home";
    static final String PREF_PINNED = "pinned";
    static final String PREF_SLOT_PKG = "slot_pkg";

    static final String YT_MUSIC = "com.google.android.apps.youtube.music";
    static final String YOUTUBE = "com.google.android.youtube";

    /** App ghim mặc định, chỉ lấy những app có trên máy. */
    private static final String[] DEFAULT_PINNED = {
            "com.google.android.apps.maps",
            YOUTUBE,
            "vn.vietmap.live",
            "com.xforvolation.xforvolation",
            "com.yuhtahn.humihome.app",
            "com.carsyso.bluetooth",
            "com.yuhtahn.wheelkeys",
    };

    static final class App {
        final String pkg;
        final String label;
        final Drawable icon;

        App(String pkg, String label, Drawable icon) {
            this.pkg = pkg;
            this.label = label;
            this.icon = icon;
        }
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean installed(Context c, String pkg) {
        return c.getPackageManager().getLaunchIntentForPackage(pkg) != null;
    }

    /** App chạy trong ô: anh chọn, không thì YouTube Music, không có thì YouTube. */
    static String slotPackage(Context c) {
        String chosen = prefs(c).getString(PREF_SLOT_PKG, null);
        if (chosen != null && installed(c, chosen)) return chosen;
        if (installed(c, YT_MUSIC)) return YT_MUSIC;
        if (installed(c, YOUTUBE)) return YOUTUBE;
        return null;
    }

    static List<App> all(Context c) {
        PackageManager pm = c.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> infos = pm.queryIntentActivities(main, 0);
        List<App> out = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (ResolveInfo r : infos) {
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(c.getPackageName()) || seen.contains(pkg)) continue;
            seen.add(pkg);
            out.add(new App(pkg, r.loadLabel(pm).toString(), r.loadIcon(pm)));
        }
        Collator collator = Collator.getInstance(new Locale("vi"));
        out.sort((a, b) -> collator.compare(a.label, b.label));
        return out;
    }

    static App load(Context c, String pkg) {
        PackageManager pm = c.getPackageManager();
        try {
            return new App(pkg, pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString(),
                    pm.getApplicationIcon(pkg));
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    static List<String> pinned(Context c) {
        String s = prefs(c).getString(PREF_PINNED, null);
        List<String> list = new ArrayList<>();
        if (s == null) {
            for (String p : DEFAULT_PINNED) if (installed(c, p)) list.add(p);
            return list;
        }
        for (String p : s.split(",")) if (!p.isEmpty() && installed(c, p)) list.add(p);
        return list;
    }

    static void setPinned(Context c, List<String> pkgs) {
        prefs(c).edit().putString(PREF_PINNED, String.join(",", pkgs)).apply();
    }

    static boolean togglePin(Context c, String pkg) {
        List<String> list = new ArrayList<>(pinned(c));
        boolean nowPinned;
        if (list.remove(pkg)) {
            nowPinned = false;
        } else {
            list.add(pkg);
            nowPinned = true;
        }
        setPinned(c, list);
        return nowPinned;
    }

    static void launch(Context c, String pkg) {
        Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) return;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            c.startActivity(i);
        } catch (ActivityNotFoundException ignored) {
        }
    }

    static List<String> asList(String... s) {
        return new ArrayList<>(Arrays.asList(s));
    }

    private Apps() {}
}
