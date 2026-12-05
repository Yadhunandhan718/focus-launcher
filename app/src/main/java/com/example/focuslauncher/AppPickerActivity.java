package com.example.focuslauncher;

import android.app.Activity;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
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
    private ArrayAdapter<AppInfo> adapter;
    private final Set<String> selected = new HashSet<>();
    private ListView list;
    private String currentQuery = "";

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

        adapter = new ArrayAdapter<AppInfo>(this, R.layout.item_app_row, R.id.rowText, new ArrayList<>(allApps)) {
            @Override public View getView(int position, View convertView, ViewGroup parent) {
                CheckedTextView view = (CheckedTextView) super.getView(position, convertView, parent);
                AppInfo app = getItem(position);
                if (app != null) {
                    Drawable icon = AppRepository.loadIcon(AppPickerActivity.this, app.packageName);
                    int size = Ui.dp(AppPickerActivity.this, 34);
                    if (icon != null) {
                        icon = icon.getConstantState() != null
                                ? icon.getConstantState().newDrawable().mutate() : icon;
                        icon.setBounds(0, 0, size, size);
                    }
                    view.setCompoundDrawables(icon, null, null, null);
                }
                return view;
            }
        };
        list = findViewById(R.id.appList); list.setAdapter(adapter);
        if (setup) {
            list.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);
            for (int i = 0; i < allApps.size(); i++) list.setItemChecked(i, selected.contains(allApps.get(i).packageName));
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
            list.setOnItemClickListener((parent, view, position, id) -> toggle(adapter.getItem(position), position));
        } else {
            list.setOnItemClickListener((parent, view, position, id) -> choose(adapter.getItem(position)));
        }
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            AppInfo app = adapter.getItem(position);
            if (app == null) return false;
            Menus.showAppMenu(this, prefs, app.packageName, this::refreshAfterAppChange, null, null, !setup);
            return true;
        });
        EditText search = findViewById(R.id.search);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int st,int c,int a){} public void onTextChanged(CharSequence s,int st,int before,int count){}
            public void afterTextChanged(Editable s) { filter(s.toString()); }
        });
        search.setOnEditorActionListener((v, actionId, event) -> { if (!setup && adapter.getCount() > 0) choose(adapter.getItem(0)); return true; });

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
        if (setup) {
            for (int i = 0; i < adapter.getCount(); i++) {
                list.setItemChecked(i, selected.contains(adapter.getItem(i).packageName));
            }
        }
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
        Collections.sort(matches, (a, b) -> {
            int byUse = Integer.compare(prefs.getUsage(b.packageName), prefs.getUsage(a.packageName));
            return byUse != 0 ? byUse : a.label.compareToIgnoreCase(b.label);
        });
        adapter.clear(); adapter.addAll(matches);
        if (setup) for (int i = 0; i < matches.size(); i++) list.setItemChecked(i, selected.contains(matches.get(i).packageName));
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
