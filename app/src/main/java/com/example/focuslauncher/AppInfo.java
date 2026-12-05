package com.example.focuslauncher;

import java.util.Locale;

/** A launchable app: its package name and the label shown to the user. */
final class AppInfo {
    final String packageName;
    final String label;
    final String searchLabel;

    AppInfo(String packageName, String label) {
        this.packageName = packageName;
        this.label = label;
        this.searchLabel = label.toLowerCase(Locale.getDefault());
    }

    /** ArrayAdapter shows toString(), so the list rows display the label. */
    @Override
    public String toString() {
        return label;
    }
}
