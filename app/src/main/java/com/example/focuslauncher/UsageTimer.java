package com.example.focuslauncher;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Process;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Classifies games/social apps and totals their foreground time for today. */
final class UsageTimer {
    private UsageTimer() {}

    static final int NONE = 0;
    static final int GAME = 1;
    static final int SOCIAL = 2;
    private static final double GRACE_MULTIPLIER = 1.05;

    private static final Map<String, Integer> categoryCache = new ConcurrentHashMap<>();

    private static final String[] SOCIAL_KEYS = {
            "facebook", "instagram", "whatsapp", "snapchat", "tiktok", "twitter",
            "reddit", "discord", "telegram", "messenger", "threads", "linkedin",
            "pinterest", "tumblr", "bereal", "signal", "wechat", "line"
    };
    private static final String[] GAME_KEYS = {
            "game", "pubg", "freefire", "minecraft", "roblox", "clash", "candy",
            "amongus", "fortnite", "genshin", "callofduty", "brawlstars", "subway",
            "stumble", "asphalt", "clashofclans", "8ball"
    };

    static int categoryOf(Context context, String packageName) {
        Integer cached = categoryCache.get(packageName);
        if (cached != null) return cached;

        int category = NONE;
        try {
            PackageManager pm = context.getPackageManager();
            ApplicationInfo info = pm.getApplicationInfo(packageName, 0);
            if (info.category == ApplicationInfo.CATEGORY_GAME) category = GAME;
            else if (info.category == ApplicationInfo.CATEGORY_SOCIAL) category = SOCIAL;

            if (category == NONE) {
                String haystack = (packageName + " " + pm.getApplicationLabel(info)).toLowerCase(Locale.getDefault());
                if (containsAny(haystack, GAME_KEYS)) category = GAME;
                else if (containsAny(haystack, SOCIAL_KEYS)) category = SOCIAL;
            }
        } catch (PackageManager.NameNotFoundException ignored) {
            String haystack = packageName.toLowerCase(Locale.getDefault());
            if (containsAny(haystack, GAME_KEYS)) category = GAME;
            else if (containsAny(haystack, SOCIAL_KEYS)) category = SOCIAL;
        }
        categoryCache.put(packageName, category);
        return category;
    }

    static boolean isTracked(Context context, String packageName) {
        return categoryOf(context, packageName) != NONE;
    }

    private static boolean containsAny(String haystack, String[] keys) {
        for (String key : keys) if (haystack.contains(key)) return true;
        return false;
    }

    static boolean hasUsageAccess(Context context) {
        try {
            AppOpsManager appOps = (AppOpsManager) context.getSystemService(Context.APP_OPS_SERVICE);
            if (appOps != null) {
                int mode = appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                        Process.myUid(), context.getPackageName());
                if (mode == AppOpsManager.MODE_ALLOWED) return true;
            }
        } catch (Exception ignored) {
            // Fall through to a query-based check.
        }
        UsageStatsManager usm = (UsageStatsManager) context.getSystemService(Context.USAGE_STATS_SERVICE);
        if (usm == null) return false;
        long now = System.currentTimeMillis();
        List<UsageStats> stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 24 * 60 * 60 * 1000L, now);
        return stats != null && !stats.isEmpty();
    }

    static long todayUsageMillis(Context context) {
        UsageStatsManager usm = (UsageStatsManager) context.getSystemService(Context.USAGE_STATS_SERVICE);
        if (usm == null) return 0L;

        Calendar start = Calendar.getInstance();
        start.set(Calendar.HOUR_OF_DAY, 0);
        start.set(Calendar.MINUTE, 0);
        start.set(Calendar.SECOND, 0);
        start.set(Calendar.MILLISECOND, 0);

        long startMillis = start.getTimeInMillis();
        long now = System.currentTimeMillis();

        // Usage events give near-real-time foreground periods, which keeps lockout timely.
        UsageEvents events = usm.queryEvents(startMillis, now);
        if (events != null) {
            UsageEvents.Event event = new UsageEvents.Event();
            String current = null;
            long currentStart = 0L;
            long total = 0L;
            while (events.hasNextEvent()) {
                events.getNextEvent(event);
                int type = event.getEventType();
                if (type == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                    if (current != null && isTracked(context, current)) {
                        total += Math.max(0L, event.getTimeStamp() - currentStart);
                    }
                    current = event.getPackageName();
                    currentStart = event.getTimeStamp();
                } else if (type == UsageEvents.Event.MOVE_TO_BACKGROUND) {
                    if (current != null && current.equals(event.getPackageName())) {
                        if (isTracked(context, current)) {
                            total += Math.max(0L, event.getTimeStamp() - currentStart);
                        }
                        current = null;
                    }
                }
            }
            if (current != null && isTracked(context, current)) {
                total += Math.max(0L, now - currentStart);
            }
            return total;
        }

        // Fallback for devices that expose only aggregate stats.
        long total = 0L;
        List<UsageStats> stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startMillis, now);
        if (stats != null) {
            for (UsageStats stat : stats) {
                if (isTracked(context, stat.getPackageName())) {
                    total += Math.max(0L, stat.getTotalTimeInForeground());
                }
            }
        }
        return total;
    }

    static long todayLimitMillis(Prefs prefs) {
        return prefs.getTimerLimitMinutes() * 60_000L;
    }

    static boolean isBlocked(Context context, Prefs prefs, String packageName) {
        if (!prefs.isTimerEnabled() || !isTracked(context, packageName)) return false;
        long limit = todayLimitMillis(prefs);
        if (limit <= 0) return false;
        return todayUsageMillis(context) >= (long) (limit * GRACE_MULTIPLIER);
    }

    /** 0-100+ percentage of the daily allocation used. */
    static int percentUsed(Context context, Prefs prefs) {
        long limit = todayLimitMillis(prefs);
        if (limit <= 0) return 0;
        return (int) Math.round(todayUsageMillis(context) * 100.0 / limit);
    }

    static String formatDuration(long millis) {
        long totalMinutes = millis / 60_000L;
        long hours = totalMinutes / 60;
        long minutes = totalMinutes % 60;
        if (hours > 0) return String.format(Locale.getDefault(), "%dh %02dm", hours, minutes);
        return String.format(Locale.getDefault(), "%dm", minutes);
    }
}
