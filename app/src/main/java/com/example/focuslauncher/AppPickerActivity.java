package com.example.focuslauncher;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckedTextView;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** App search/picker. First-run setup is a multi-select allowlist; all later modes are allowlist-only. */
public class AppPickerActivity extends Activity {
    static final String EXTRA_SLOT = "slot";
    static final String EXTRA_PAGE = "page";
    static final String EXTRA_SETUP = "setup";
    static final int NO_SLOT = -1;
    private int slot, page;
    private boolean setup;
    private Prefs prefs;
    private List<AppInfo> allApps;
    private PickerAdapter adapter;
    private final Set<String> selected = new HashSet<>();
    private ListView list;
    private String currentQuery = "";

    @Override protected void attachBaseContext(Context base) {
        Prefs basePrefs = new Prefs(base);
        Configuration config = new Configuration(base.getResources().getConfiguration());
        int night = basePrefs.isDarkMode() ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
        config.uiMode = (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | night;
        super.attachBaseContext(base.createConfigurationContext(config));
    }

    /** One list row: either a section label or a real app. */
    private static final class Row {
        final String header;
        final AppInfo app;

        private Row(String header, AppInfo app) {
            this.header = header;
            this.app = app;
        }

        static Row header(String title) { return new Row(title, null); }
        static Row app(AppInfo app) { return new Row(null, app); }
        boolean isHeader() { return header != null; }
    }

    /** Renders section headers and app rows so "recent" and "all apps" read as distinct groups. */
    private final class PickerAdapter extends BaseAdapter {
        private final List<Row> rows = new ArrayList<>();
        private final LayoutInflater inflater = getLayoutInflater();

        void setRows(List<Row> newRows) {
            rows.clear();
            rows.addAll(newRows);
            notifyDataSetChanged();
        }

        @Override public int getCount() { return rows.size(); }
        @Override public Row getItem(int position) { return rows.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int position) { return getItem(position).isHeader() ? 0 : 1; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int position) { return !getItem(position).isHeader(); }

        @Override public View getView(int position, View convertView, ViewGroup parent) {
            Row row = getItem(position);
            boolean centered = prefs.isSearchCentered();
            if (row.isHeader()) {
                TextView header = convertView instanceof TextView
                        ? (TextView) convertView
                        : (TextView) inflater.inflate(R.layout.item_section_header, parent, false);
                header.setText(row.header);
                header.setGravity(centered ? Gravity.CENTER : Gravity.START);
                return header;
            }

            CheckedTextView view = convertView instanceof CheckedTextView
                    ? (CheckedTextView) convertView
                    : (CheckedTextView) inflater.inflate(R.layout.item_app_row, parent, false);
            AppInfo app = row.app;
            view.setText(app.label);
            view.setGravity(centered ? Gravity.CENTER : (Gravity.CENTER_VERTICAL | Gravity.START));
            if (setup) {
                TypedValue checkMark = new TypedValue();
                getTheme().resolveAttribute(android.R.attr.listChoiceIndicatorMultiple, checkMark, true);
                view.setCheckMarkDrawable(checkMark.resourceId);
            } else {
                view.setCheckMarkDrawable(null);
            }
            Drawable icon = AppRepository.loadIconCopy(AppPickerActivity.this, app.packageName);
            int size = Ui.dp(AppPickerActivity.this, 34);
            if (icon != null) {
                icon.setBounds(0, 0, size, size);
                icon.setColorFilter(prefs.isGrayscale() ? Ui.grayFilter() : null);
            }
            view.setCompoundDrawables(icon, null, null, null);
            return view;
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state); setContentView(R.layout.activity_picker);
        Ui.applySystemBarPadding(findViewById(R.id.pickerRoot), true);
        prefs = new Prefs(this);
        slot = getIntent().getIntExtra(EXTRA_SLOT, NO_SLOT);
        page = getIntent().getIntExtra(EXTRA_PAGE, 0);
        setup = getIntent().getBooleanExtra(EXTRA_SETUP, false);
        TextView title = findViewById(R.id.pickerTitle);
        title.setText(setup ? (prefs.isSetupComplete() ? "Manage your apps" : "Choose your apps")
                : slot == NO_SLOT ? "Search apps" : "Choose an app");
        TextView description = findViewById(R.id.pickerDescription);
        if (setup) {
            description.setText(prefs.isSetupComplete()
                    ? "Select the apps Focus is allowed to show. You can update this list whenever you want in Settings."
                    : "Choose the apps you want on your Focus home screen. This is your final app list for now: apps you leave unchecked will not appear in Focus. You can change this list later in Settings.");
        } else {
            description.setText(slot == NO_SLOT
                    ? "Search and open apps you've permitted in Focus settings."
                    : "Choose an app for this home-screen tile.");
        }

        allApps = AppRepository.cachedLaunchableApps(this);
        if (setup) { if (prefs.isSetupComplete()) selected.addAll(prefs.getAllowedApps()); }
        else allApps = allowedOnly(allApps);

        adapter = new PickerAdapter();
        list = findViewById(R.id.appList);
        list.setAdapter(adapter);
        if (setup) {
            list.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);
            Button done = findViewById(R.id.pickerDone);
            done.setVisibility(View.VISIBLE);
            done.setText(prefs.isSetupComplete() ? "Save app list" : "Confirm my app list");
            done.setOnClickListener(v -> {
                if (selected.isEmpty()) {
                    Toast.makeText(this, "Choose at least one app", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!prefs.isSetupComplete()) {
                    new android.app.AlertDialog.Builder(this)
                        .setTitle("This is your Focus app list")
                        .setMessage("Only the apps selected here will appear in Focus search and app tiles. You can change the list later from Settings. Continue with this selection?")
                        .setNegativeButton("Review list", null)
                        .setPositiveButton("Confirm and continue", (dialog, which) -> {
                            prefs.completeSetup(selected);
                            setResult(RESULT_OK);
                            finish();
                        }).show();
                } else {
                    prefs.setAllowedApps(selected);
                    setResult(RESULT_OK);
                    finish();
                }
            });
            list.setOnItemClickListener((parent, view, position, id) -> {
                Row row = adapter.getItem(position);
                if (!row.isHeader()) toggle(row.app, position);
            });
        } else {
            list.setOnItemClickListener((parent, view, position, id) -> {
                Row row = adapter.getItem(position);
                if (!row.isHeader()) choose(row.app);
            });
        }
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            Row row = adapter.getItem(position);
            if (row == null || row.isHeader()) return false;
            Menus.showAppMenu(this, prefs, row.app.packageName, this::refreshAfterAppChange, null, null, !setup);
            return true;
        });
        EditText search = findViewById(R.id.search);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int st,int c,int a){} public void onTextChanged(CharSequence s,int st,int before,int count){}
            public void afterTextChanged(Editable s) { filter(s.toString()); }
        });
        search.setOnEditorActionListener((v, actionId, event) -> {
            if (!setup) {
                for (int i = 0; i < adapter.getCount(); i++) {
                    Row row = adapter.getItem(i);
                    if (!row.isHeader()) { choose(row.app); break; }
                }
            }
            return true;
        });

        filter("");
        AppRepository.refreshInBackground(this, this::refreshAfterAppChange);
    }

    private List<AppInfo> allowedOnly(List<AppInfo> apps) {
        Set<String> allowed = prefs.getAllowedApps();
        List<AppInfo> filtered = new ArrayList<>();
        for (AppInfo app : apps) if (allowed.contains(app.packageName)) filtered.add(app);
        return filtered;
    }

    private void refreshAfterAppChange() {
        List<AppInfo> full = AppRepository.cachedLaunchableApps(this);
        if (setup) {
            allApps = full;
            Set<String> installed = new HashSet<>();
            for (AppInfo app : full) installed.add(app.packageName);
            selected.retainAll(installed);
        } else {
            allApps = allowedOnly(full);
        }
        filter(currentQuery);
        if (setup) checkSelectedRows();
    }

    private void toggle(AppInfo app, int position) {
        if (app == null) return;
        if (!selected.add(app.packageName)) selected.remove(app.packageName);
        list.setItemChecked(position, selected.contains(app.packageName));
    }

    private void filter(String query) {
        currentQuery = query;
        String q = query.trim().toLowerCase(Locale.getDefault());
        List<AppInfo> matches = new ArrayList<>();
        for (AppInfo app : allApps) if (q.isEmpty() || app.searchLabel.contains(q)) matches.add(app);

        List<Row> rows = new ArrayList<>();
        if (setup) {
            Collections.sort(matches, (a, b) -> a.label.compareToIgnoreCase(b.label));
            for (AppInfo app : matches) rows.add(Row.app(app));
        } else {
            Collections.sort(matches, (a, b) -> {
                int byUse = Integer.compare(prefs.getUsage(b.packageName), prefs.getUsage(a.packageName));
                return byUse != 0 ? byUse : a.label.compareToIgnoreCase(b.label);
            });

            List<AppInfo> recent = new ArrayList<>();
            for (AppInfo app : matches) {
                if (prefs.getUsage(app.packageName) > 0) recent.add(app);
            }
            int recentLimit = 5;
            if (recent.size() > recentLimit) recent = new ArrayList<>(recent.subList(0, recentLimit));

            Set<String> recentPackages = new HashSet<>();
            for (AppInfo app : recent) recentPackages.add(app.packageName);
            List<AppInfo> rest = new ArrayList<>();
            for (AppInfo app : matches) {
                if (!recentPackages.contains(app.packageName)) rest.add(app);
            }
            Collections.sort(rest, (a, b) -> a.label.compareToIgnoreCase(b.label));

            if (!recent.isEmpty()) {
                rows.add(Row.header("Recently searched"));
                for (AppInfo app : recent) rows.add(Row.app(app));
            }
            if (!rest.isEmpty()) {
                rows.add(Row.header("All apps"));
                for (AppInfo app : rest) rows.add(Row.app(app));
            }
        }

        adapter.setRows(rows);
        if (setup) checkSelectedRows();
    }

    private void checkSelectedRows() {
        for (int i = 0; i < adapter.getCount(); i++) {
            Row row = adapter.getItem(i);
            if (!row.isHeader()) list.setItemChecked(i, selected.contains(row.app.packageName));
        }
    }

    private void choose(AppInfo app) {
        if (app == null || !prefs.isAllowed(app.packageName)) return;
        if (slot != NO_SLOT) prefs.setSlot(page, slot, app.packageName);
        else {
            if (UsageTimer.isBlocked(this, prefs, app.packageName)) {
                long used = UsageTimer.todayUsageMillis(this);
                long limit = UsageTimer.todayLimitMillis(prefs);
                String subtitle = UsageTimer.formatDuration(used) + " used of a "
                        + UsageTimer.formatDuration(limit) + " daily limit (plus 5% grace).";
                Menus.show(this, "Games & social limit reached", subtitle, new ArrayList<>());
                return;
            }
            prefs.recordLaunch(app.packageName);
            if (AppRepository.launch(this, app.packageName)) { finish(); return; }
        }
        finish();
    }
}
