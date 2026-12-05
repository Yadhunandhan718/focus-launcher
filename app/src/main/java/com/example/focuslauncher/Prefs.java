package com.example.focuslauncher;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Persistent launcher configuration: approved apps and independently arranged pages. */
final class Prefs {
    private static final String FILE = "launcher_prefs";
    private static final String KEY_GRAYSCALE = "grayscale";
    private static final String KEY_DARK_MODE = "dark_mode";
    private static final String KEY_SHOW_DATE = "show_date";
    private static final String KEY_SHOW_CLOCK = "show_clock";
    private static final String KEY_24_HOUR = "24_hour";
    private static final String KEY_SEARCH_CENTERED = "search_centered";
    private static final String KEY_TIMER_ENABLED = "timer_enabled";
    private static final String KEY_TIMER_LIMIT_MIN = "timer_limit_min";
    private static final String KEY_ASKED_HOME = "asked_home";
    private static final String KEY_SETUP = "setup_complete";
    private static final String KEY_ALLOWED = "allowed_apps";
    private static final String KEY_PAGE_COUNT = "page_count";
    private static final String KEY_PAGE_NAME = "page_name_";
    private static final String KEY_SLOT = "page_";
    private static final String KEY_USAGE = "usage_";
    private static final String KEY_LAST_LAUNCH = "last_launch_";
    private final SharedPreferences sp;

    Prefs(Context context) { sp = context.getSharedPreferences(FILE, Context.MODE_PRIVATE); }

    boolean isSetupComplete() { return sp.getBoolean(KEY_SETUP, false); }
    Set<String> getAllowedApps() { return new HashSet<>(sp.getStringSet(KEY_ALLOWED, new HashSet<>())); }
    boolean isAllowed(String pkg) { return getAllowedApps().contains(pkg); }
    void completeSetup(Set<String> packages) {
        SharedPreferences.Editor e = sp.edit().putStringSet(KEY_ALLOWED, new HashSet<>(packages)).putBoolean(KEY_SETUP, true);
        e.putInt(KEY_PAGE_COUNT, 1).putString(KEY_PAGE_NAME + 0, "Home");
        for (int i = 0; i < 6; i++) {
            String key = slotKey(0, i);
            if (i < packages.size()) e.putString(key, new ArrayList<>(packages).get(i)); else e.remove(key);
        }
        e.apply();
    }
    void setAllowedApps(Set<String> packages) { sp.edit().putStringSet(KEY_ALLOWED, new HashSet<>(packages)).apply(); }

    /** Removes an app from Focus entirely: allowlist, every tile, and its usage history. */
    void removeAllowedApp(String packageName) {
        Set<String> allowed = getAllowedApps();
        allowed.remove(packageName);
        SharedPreferences.Editor e = sp.edit().putStringSet(KEY_ALLOWED, allowed);
        int pages = getPageCount();
        for (int p = 0; p < pages; p++) {
            for (int s = 0; s < 6; s++) {
                if (packageName.equals(sp.getString(slotKey(p, s), null))) e.remove(slotKey(p, s));
            }
        }
        e.remove(KEY_USAGE + packageName).remove(KEY_LAST_LAUNCH + packageName).apply();
    }

    /** How many times an app was launched from Focus. Used to surface favourites. */
    void recordLaunch(String packageName) {
        sp.edit()
                .putInt(KEY_USAGE + packageName, getUsage(packageName) + 1)
                .putLong(KEY_LAST_LAUNCH + packageName, System.currentTimeMillis())
                .apply();
    }

    int getUsage(String packageName) { return sp.getInt(KEY_USAGE + packageName, 0); }

    /** Allowed apps ordered by the last time they were opened from Focus, most recent first. */
    List<String> getRecentApps(int limit) {
        Map<String, ?> all = sp.getAll();
        List<String> packages = new ArrayList<>();
        for (String key : all.keySet()) {
            if (key.startsWith(KEY_LAST_LAUNCH)) {
                packages.add(key.substring(KEY_LAST_LAUNCH.length()));
            }
        }
        Collections.sort(packages, (a, b) -> Long.compare(
                sp.getLong(KEY_LAST_LAUNCH + b, 0L), sp.getLong(KEY_LAST_LAUNCH + a, 0L)));
        return packages.size() > limit ? new ArrayList<>(packages.subList(0, limit)) : packages;
    }

    /** Allowed apps ordered by launch count, most used first. */
    List<String> getFrequentApps(int limit) {
        Map<String, ?> all = sp.getAll();
        List<String> packages = new ArrayList<>();
        for (String key : all.keySet()) {
            if (key.startsWith(KEY_USAGE)) {
                String pkg = key.substring(KEY_USAGE.length());
                if (getUsage(pkg) > 0) packages.add(pkg);
            }
        }
        Collections.sort(packages, (a, b) -> Integer.compare(getUsage(b), getUsage(a)));
        return packages.size() > limit ? new ArrayList<>(packages.subList(0, limit)) : packages;
    }

    int getPageCount() { return Math.max(1, sp.getInt(KEY_PAGE_COUNT, 1)); }
    String getPageName(int page) { return sp.getString(KEY_PAGE_NAME + page, page == 0 ? "Home" : "Page " + (page + 1)); }
    void setPageName(int page, String name) { sp.edit().putString(KEY_PAGE_NAME + page, name).apply(); }
    void addPage(String name) { int count = getPageCount(); sp.edit().putInt(KEY_PAGE_COUNT, count + 1).putString(KEY_PAGE_NAME + count, name).apply(); }
    void deletePage(int page) {
        int count = getPageCount(); if (count <= 1 || page < 0 || page >= count) return;
        SharedPreferences.Editor e = sp.edit();
        for (int p = page; p < count - 1; p++) {
            e.putString(KEY_PAGE_NAME + p, getPageName(p + 1));
            for (int s = 0; s < 6; s++) { String value = sp.getString(slotKey(p + 1, s), null); if (value == null) e.remove(slotKey(p, s)); else e.putString(slotKey(p, s), value); }
        }
        e.remove(KEY_PAGE_NAME + (count - 1)); for (int s = 0; s < 6; s++) e.remove(slotKey(count - 1, s));
        e.putInt(KEY_PAGE_COUNT, count - 1).apply();
    }
    String getSlot(int page, int slot) { return sp.getString(slotKey(page, slot), null); }
    void setSlot(int page, int slot, String packageName) { SharedPreferences.Editor e = sp.edit(); if (packageName == null) e.remove(slotKey(page, slot)); else e.putString(slotKey(page, slot), packageName); e.apply(); }
    private String slotKey(int page, int slot) { return KEY_SLOT + page + "_slot_" + slot; }

    boolean isGrayscale() { return sp.getBoolean(KEY_GRAYSCALE, false); }
    boolean isDarkMode() { return sp.getBoolean(KEY_DARK_MODE, true); }
    void setDarkMode(boolean dark) { sp.edit().putBoolean(KEY_DARK_MODE, dark).apply(); }
    boolean isShowDate() { return sp.getBoolean(KEY_SHOW_DATE, true); }
    void setShowDate(boolean show) { sp.edit().putBoolean(KEY_SHOW_DATE, show).apply(); }
    boolean isShowClock() { return sp.getBoolean(KEY_SHOW_CLOCK, true); }
    void setShowClock(boolean show) { sp.edit().putBoolean(KEY_SHOW_CLOCK, show).apply(); }
    boolean is24Hour() { return sp.getBoolean(KEY_24_HOUR, false); }
    void set24Hour(boolean enabled) { sp.edit().putBoolean(KEY_24_HOUR, enabled).apply(); }
    boolean isSearchCentered() { return sp.getBoolean(KEY_SEARCH_CENTERED, true); }
    void setSearchCentered(boolean centered) { sp.edit().putBoolean(KEY_SEARCH_CENTERED, centered).apply(); }
    void setGrayscale(boolean on) { sp.edit().putBoolean(KEY_GRAYSCALE, on).apply(); }
    boolean isTimerEnabled() { return sp.getBoolean(KEY_TIMER_ENABLED, false); }
    void setTimerEnabled(boolean on) { sp.edit().putBoolean(KEY_TIMER_ENABLED, on).apply(); }
    int getTimerLimitMinutes() { return Math.max(10, sp.getInt(KEY_TIMER_LIMIT_MIN, 120)); }
    void setTimerLimitMinutes(int minutes) { sp.edit().putInt(KEY_TIMER_LIMIT_MIN, Math.max(10, minutes)).apply(); }
    boolean hasAskedDefaultHome() { return sp.getBoolean(KEY_ASKED_HOME, false); }
    void setAskedDefaultHome() { sp.edit().putBoolean(KEY_ASKED_HOME, true).apply(); }
}
