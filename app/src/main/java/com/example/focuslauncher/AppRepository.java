package com.example.focuslauncher;

import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Everything that talks to PackageManager: listing, labelling, icons, launching. */
final class AppRepository {
    private AppRepository() {}

    private static volatile List<AppInfo> cachedApps;
    private static final Map<String, Drawable> iconCache = new HashMap<>();

    /** Returns the last loaded app list instantly, or loads it once if there is no cache. */
    static List<AppInfo> cachedLaunchableApps(Context context) {
        List<AppInfo> apps = cachedApps;
        return apps != null ? apps : loadLaunchableApps(context);
    }

    /** Rebuilds the cache off the main thread, then runs onDone on the UI thread. */
    static void refreshInBackground(Context context, Runnable onDone) {
        final Context appContext = context.getApplicationContext();
        new Thread(() -> {
            List<AppInfo> apps = loadLaunchableApps(appContext);
            cachedApps = apps;
            if (onDone != null) new Handler(Looper.getMainLooper()).post(onDone);
        }, "focus-app-scan").start();
    }

    /** All apps that have a launcher icon, sorted A-Z, excluding this launcher itself. */
    static List<AppInfo> loadLaunchableApps(Context context) {
        PackageManager pm = context.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN);
        main.addCategory(Intent.CATEGORY_LAUNCHER);

        List<ResolveInfo> infos = pm.queryIntentActivities(main, 0);
        List<AppInfo> apps = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ResolveInfo ri : infos) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(context.getPackageName())) continue; // hide ourselves
            if (!seen.add(pkg)) continue;                       // one row per app
            apps.add(new AppInfo(pkg, ri.loadLabel(pm).toString()));
        }
        Collections.sort(apps, (a, b) -> a.label.compareToIgnoreCase(b.label));
        return apps;
    }

    /** App label for a package, or the package name if it can't be read. */
    static String labelOf(Context context, String packageName) {
        PackageManager pm = context.getPackageManager();
        try {
            return pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return packageName;
        }
    }

    /** App icon for a package, or null if the app is no longer installed. */
    static Drawable loadIcon(Context context, String packageName) {
        Drawable cached = iconCache.get(packageName);
        if (cached != null) return cached;
        try {
            Drawable icon = context.getPackageManager().getApplicationIcon(packageName);
            iconCache.put(packageName, icon);
            return icon;
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    /**
     * A fresh, unfiltered copy of the cached icon for one view. Views tint their own
     * drawable, so sharing the cached instance would let a colour filter stick to the
     * icon and follow it into other screens even after grayscale is turned off.
     */
    static Drawable loadIconCopy(Context context, String packageName) {
        Drawable cached = loadIcon(context, packageName);
        if (cached == null) return null;
        Drawable copy = cached.getConstantState() != null
                ? cached.getConstantState().newDrawable().mutate()
                : cached.mutate();
        copy.setColorFilter(null);
        return copy;
    }

    /**
     * Packages the system saw come to the foreground most recently, newest first.
     * Empty when Usage Access is unavailable, so callers can fall back.
     */
    static List<String> recentlyUsedApps(Context context) {
        UsageStatsManager usm = (UsageStatsManager) context.getSystemService(Context.USAGE_STATS_SERVICE);
        if (usm == null) return new ArrayList<>();

        long now = System.currentTimeMillis();
        Map<String, Long> lastUsed = new HashMap<>();
        try {
            UsageEvents events = usm.queryEvents(now - 24L * 60 * 60 * 1000, now);
            if (events != null) {
                UsageEvents.Event event = new UsageEvents.Event();
                while (events.hasNextEvent()) {
                    events.getNextEvent(event);
                    if (event.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                        lastUsed.put(event.getPackageName(), event.getTimeStamp());
                    }
                }
            }
        } catch (Exception ignored) {
            return new ArrayList<>();
        }

        List<Map.Entry<String, Long>> entries = new ArrayList<>(lastUsed.entrySet());
        Collections.sort(entries, (a, b) -> Long.compare(b.getValue(), a.getValue()));
        List<String> packages = new ArrayList<>();
        for (Map.Entry<String, Long> entry : entries) packages.add(entry.getKey());
        return packages;
    }

    /** Opens an app. Returns false if it has no launch intent (e.g. uninstalled). */
    static boolean launch(Context context, String packageName) {
        Intent intent = context.getPackageManager().getLaunchIntentForPackage(packageName);
        if (intent == null) return false;
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        context.startActivity(intent);
        return true;
    }

    /**
     * First-run helper: finds the phone's default dialer, SMS app, camera, maps app
     * and browser, so the home screen isn't empty. Order = tile order.
     */
    static List<String> guessDefaultApps(Context context) {
        PackageManager pm = context.getPackageManager();
        Intent[] probes = {
                new Intent(Intent.ACTION_DIAL, Uri.parse("tel:")),
                new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
                new Intent(MediaStore.ACTION_IMAGE_CAPTURE),
                new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=cafe")),
                new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com"))
        };

        List<String> packages = new ArrayList<>();
        for (Intent probe : probes) {
            String pkg = resolvePackage(pm, probe);
            if (pkg != null && !packages.contains(pkg) && !pkg.equals(context.getPackageName())) {
                packages.add(pkg);
            }
        }
        return packages;
    }

    /** Which package would handle this intent? Null if none (or it can't be launched). */
    private static String resolvePackage(PackageManager pm, Intent intent) {
        ResolveInfo best = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
        if (best == null || best.activityInfo == null) return null;

        String pkg = best.activityInfo.packageName;
        if ("android".equals(pkg)) {
            // The system picked its "choose an app" dialog; take the first real handler instead.
            List<ResolveInfo> all = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY);
            if (all.isEmpty()) return null;
            pkg = all.get(0).activityInfo.packageName;
        }
        return pm.getLaunchIntentForPackage(pkg) != null ? pkg : null;
    }
}
