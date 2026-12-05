package com.example.focuslauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.admin.DevicePolicyManager;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.drawable.Drawable;
import android.Manifest;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Minimal multi-page launcher. Every app-facing surface is filtered through the approved-app allowlist. */
public class HomeActivity extends Activity {
    private static final int COLUMNS = 2, ROWS = 3, TILE_MARGIN_DP = 6;
    private static final float EMPTY_PLUS_SP = 56f;
    private Prefs prefs;
    private LinearLayout grid;
    private int currentPage = 0;
    private final ColorFilter grayFilter = makeGrayFilter();
    private int touchSlop;
    private float swipeStartX, swipeStartY;
    private boolean swiping;
    private boolean swipingUp;
    private GestureDetector gestureDetector;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = new Prefs(this);
        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (prefs.isDoubleTapLock()) { lockScreen(); return true; }
                return false;
            }
        });
        if (!prefs.isSetupComplete()) showWelcome();
        else showHome();
        AppRepository.refreshInBackground(this, null);
    }

    private void showWelcome() {
        setContentView(R.layout.activity_welcome);
        Ui.applySystemBarPadding(findViewById(R.id.welcomeRoot), false);
        findViewById(R.id.startSetup).setOnClickListener(v -> {
            showHome();
            openSetup();
        });
    }

    private void showHome() {
        setContentView(R.layout.activity_home);
        grid = findViewById(R.id.grid);
        Ui.applySystemBarPadding(findViewById(R.id.root), false);

        findViewById(R.id.settingsButton).setOnClickListener(v -> showSettings());
        findViewById(R.id.header).setOnLongClickListener(v -> { showSettings(); return true; });
        findViewById(R.id.pageName).setOnClickListener(v -> managePage());
        findViewById(R.id.pageName).setOnLongClickListener(v -> { managePage(); return true; });
        applyDisplayPreferences();
        render();
    }

    private void openSetup() {
        Intent i = new Intent(this, AppPickerActivity.class);
        i.putExtra(AppPickerActivity.EXTRA_SETUP, true);
        startActivityForResult(i, 10);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 10) {
            if (prefs.isSetupComplete()) { if (grid == null) showHome(); render(); }
            else showWelcome();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (prefs != null && prefs.isSetupComplete() && grid != null) {
            if (currentPage >= prefs.getPageCount()) currentPage = prefs.getPageCount() - 1;
            applyDisplayPreferences();
            render();
            maybeAskDefaultHome();
            UsageTimerService.sync(this, prefs);
        }
    }

    private void applyDisplayPreferences() {
        TextClock clock = findViewById(R.id.clock);
        TextClock date = findViewById(R.id.date);
        if (clock != null) {
            clock.setVisibility(prefs.isShowClock() ? View.VISIBLE : View.GONE);
            clock.setFormat12Hour(prefs.is24Hour() ? "HH:mm" : "h:mm");
            clock.setFormat24Hour("HH:mm");
        }
        if (date != null) date.setVisibility(prefs.isShowDate() ? View.VISIBLE : View.GONE);
    }

    private void render() {
        if (grid == null || !prefs.isSetupComplete()) return;
        grid.removeAllViews();
        LayoutInflater inflater = getLayoutInflater();
        int margin = Ui.dp(this, TILE_MARGIN_DP);
        for (int r = 0, slot = 0; r < ROWS; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            grid.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            for (int c = 0; c < COLUMNS; c++, slot++) {
                View tile = inflater.inflate(R.layout.item_tile, row, false);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                lp.setMargins(margin, margin, margin, margin);
                row.addView(tile, lp);
                bindTile(tile, slot);
            }
        }
        TextView name = findViewById(R.id.pageName);
        name.setText(prefs.getPageName(currentPage) + "  •  " + (currentPage + 1) + "/" + prefs.getPageCount());
        renderFrequent();
    }

    /** Quick-launch row for the apps launched most often from Focus. */
    private void renderFrequent() {
        LinearLayout row = findViewById(R.id.frequentRow);
        if (row == null) return;
        row.removeAllViews();
        List<String> frequent = new ArrayList<>();
        for (String pkg : prefs.getFrequentApps(4)) {
            if (prefs.isAllowed(pkg) && AppRepository.loadIcon(this, pkg) != null) frequent.add(pkg);
        }
        if (frequent.isEmpty()) {
            row.setVisibility(View.GONE);
            return;
        }
        row.setVisibility(View.VISIBLE);
        LayoutInflater inflater = getLayoutInflater();
        int margin = Ui.dp(this, 4);
        for (final String pkg : frequent) {
            View chip = inflater.inflate(R.layout.item_frequent, row, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 72), 1f);
            lp.setMargins(margin, 0, margin, 0);
            row.addView(chip, lp);
            ImageView icon = chip.findViewById(R.id.frequentIcon);
            icon.setImageDrawable(AppRepository.loadIcon(this, pkg));
            icon.setColorFilter(prefs.isGrayscale() ? grayFilter : null);
            ((TextView) chip.findViewById(R.id.frequentLabel)).setText(AppRepository.labelOf(this, pkg));
            chip.setContentDescription(AppRepository.labelOf(this, pkg));
            chip.setOnClickListener(v -> launchApp(pkg));
            chip.setOnLongClickListener(v -> {
                Menus.showAppMenu(this, prefs, pkg, this::render, null, null);
                return true;
            });
        }
    }

    private void launchApp(String pkg) {
        if (!prefs.isAllowed(pkg)) {
            Toast.makeText(this, "Can't open that app", Toast.LENGTH_SHORT).show();
            return;
        }
        if (UsageTimer.isBlocked(this, prefs, pkg)) {
            showTimerLockout();
            return;
        }
        prefs.recordLaunch(pkg);
        if (!AppRepository.launch(this, pkg))
            Toast.makeText(this, "Can't open that app", Toast.LENGTH_SHORT).show();
    }

    private void showTimerLockout() {
        long used = UsageTimer.todayUsageMillis(this);
        long limit = UsageTimer.todayLimitMillis(prefs);
        String subtitle = UsageTimer.formatDuration(used) + " used of a "
                + UsageTimer.formatDuration(limit) + " daily limit (plus 5% grace).";
        Menus.show(this, "Games & social limit reached", subtitle, new ArrayList<>());
    }

    private void previousPage() {
        if (currentPage > 0) { currentPage--; render(); }
    }

    private void nextPage() {
        if (currentPage < prefs.getPageCount() - 1) { currentPage++; render(); }
    }

    /**
     * Watches horizontal drags before they reach the tiles so a swipe across the
     * home screen changes pages while a tap still opens an app. Once a drag is
     * recognised the pending tap is cancelled so it cannot launch an app too.
     */
    @Override public boolean dispatchTouchEvent(MotionEvent ev) {
        if (gestureDetector != null && grid != null) gestureDetector.onTouchEvent(ev);
        if (grid != null) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    swipeStartX = ev.getX();
                    swipeStartY = ev.getY();
                    swiping = false;
                    swipingUp = false;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!swiping && !swipingUp) {
                        float dx = ev.getX() - swipeStartX;
                        float dy = ev.getY() - swipeStartY;
                        if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                            swiping = true;
                            cancelChildPress(ev);
                        } else if (dy < -touchSlop && Math.abs(dy) > Math.abs(dx) * 1.5f) {
                            swipingUp = true;
                            cancelChildPress(ev);
                        }
                    }
                    if (swiping || swipingUp) return true;
                    break;
                case MotionEvent.ACTION_UP:
                    if (swiping) {
                        float dx = ev.getX() - swipeStartX;
                        float threshold = getWindow().getDecorView().getWidth() * 0.2f;
                        if (dx < -threshold) nextPage();
                        else if (dx > threshold) previousPage();
                        swiping = false;
                        return true;
                    }
                    if (swipingUp) {
                        float dy = swipeStartY - ev.getY();
                        float threshold = getWindow().getDecorView().getHeight() * 0.12f;
                        swipingUp = false;
                        if (dy > threshold) openSearch();
                        return true;
                    }
                    break;
                case MotionEvent.ACTION_CANCEL:
                    swiping = false;
                    swipingUp = false;
                    break;
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    private void cancelChildPress(MotionEvent ev) {
        MotionEvent cancel = MotionEvent.obtain(ev);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
    }

    private void openSearch() {
        startActivity(new Intent(this, AppPickerActivity.class));
    }

    private void bindTile(View tile, int slot) {
        ImageView icon = tile.findViewById(R.id.tileIcon);
        TextView label = tile.findViewById(R.id.tileLabel);
        String pkg = prefs.getSlot(currentPage, slot);
        if (pkg != null && !prefs.isAllowed(pkg)) { prefs.setSlot(currentPage, slot, null); pkg = null; }
        Drawable drawable = pkg == null ? null : AppRepository.loadIcon(this, pkg);
        if (pkg == null || drawable == null) {
            icon.setVisibility(View.GONE);
            label.setText("+");
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, EMPTY_PLUS_SP);
            tile.setContentDescription("Add an app to this tile");
            tile.setOnClickListener(v -> openPicker(slot));
            tile.setOnLongClickListener(v -> { openPicker(slot); return true; });
            return;
        }
        icon.setVisibility(View.VISIBLE);
        icon.setImageDrawable(drawable);
        icon.setColorFilter(prefs.isGrayscale() ? grayFilter : null);
        label.setText(AppRepository.labelOf(this, pkg));
        tile.setContentDescription(AppRepository.labelOf(this, pkg));
        final String app = pkg;
        tile.setOnClickListener(v -> launchApp(app));
        tile.setOnLongClickListener(v -> {
            Menus.showAppMenu(this, prefs, app, this::render,
                    () -> openPicker(slot),
                    () -> { prefs.setSlot(currentPage, slot, null); render(); });
            return true;
        });
    }

    private void openPicker(int slot) {
        Intent i = new Intent(this, AppPickerActivity.class);
        i.putExtra(AppPickerActivity.EXTRA_SLOT, slot);
        i.putExtra(AppPickerActivity.EXTRA_PAGE, currentPage);
        startActivity(i);
    }

    private void addPage() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("e.g. Work, Study, Personal");
        new AlertDialog.Builder(this).setTitle("Add a new page")
            .setMessage("Create another home-screen page to organise a different group of apps.")
            .setView(input).setNegativeButton("Cancel", null)
            .setPositiveButton("Create page", (d, w) -> {
                String n = input.getText().toString().trim();
                if (n.isEmpty()) n = "Page " + (prefs.getPageCount() + 1);
                prefs.addPage(n);
                currentPage = prefs.getPageCount() - 1;
                render();
            }).show();
    }

    private void managePage() {
        String[] options = {"Rename page", "Delete page"};
        new AlertDialog.Builder(this).setTitle(prefs.getPageName(currentPage)).setItems(options, (d, w) -> {
            if (w == 0) {
                EditText input = new EditText(this);
                input.setSingleLine(true);
                input.setText(prefs.getPageName(currentPage));
                new AlertDialog.Builder(this).setTitle("Rename page").setView(input)
                    .setNegativeButton("Cancel", null).setPositiveButton("Save", (x, y) -> {
                        String n = input.getText().toString().trim();
                        if (!n.isEmpty()) prefs.setPageName(currentPage, n);
                        render();
                    }).show();
            } else if (prefs.getPageCount() > 1) {
                new AlertDialog.Builder(this).setMessage("Delete this page and its tile arrangement?")
                    .setNegativeButton("Cancel", null).setPositiveButton("Delete", (x, y) -> {
                        prefs.deletePage(currentPage);
                        currentPage = Math.max(0, Math.min(currentPage, prefs.getPageCount() - 1));
                        render();
                    }).show();
            } else Toast.makeText(this, "Keep at least one page", Toast.LENGTH_SHORT).show();
        }).show();
    }

    private void showSettings() {
        List<Menus.Item> items = new ArrayList<>();
        items.add(Menus.item("+", "Add a new page", this::addPage));
        items.add(Menus.item("⌗", "Manage permitted apps", () -> {
            Intent i = new Intent(this, AppPickerActivity.class);
            i.putExtra(AppPickerActivity.EXTRA_SETUP, true);
            startActivity(i);
        }));
        items.add(Menus.item("◐", "Grayscale icons: " + (prefs.isGrayscale() ? "ON" : "OFF"), () -> {
            prefs.setGrayscale(!prefs.isGrayscale());
            render();
        }));
        items.add(Menus.item("◷", "Show clock: " + (prefs.isShowClock() ? "ON" : "OFF"), () -> {
            prefs.setShowClock(!prefs.isShowClock());
            applyDisplayPreferences();
        }));
        items.add(Menus.item("▤", "Show date: " + (prefs.isShowDate() ? "ON" : "OFF"), () -> {
            prefs.setShowDate(!prefs.isShowDate());
            applyDisplayPreferences();
        }));
        items.add(Menus.item("◔", "24-hour clock: " + (prefs.is24Hour() ? "ON" : "OFF"), () -> {
            prefs.set24Hour(!prefs.is24Hour());
            applyDisplayPreferences();
        }));
        items.add(Menus.item("⏻", "Double-tap to lock: " + (prefs.isDoubleTapLock() ? "ON" : "OFF"), () -> {
            prefs.setDoubleTapLock(!prefs.isDoubleTapLock());
        }));
        items.add(Menus.item("◷", "Games & social timer: " + (prefs.isTimerEnabled() ? "ON" : "OFF"), () -> {
            boolean enable = !prefs.isTimerEnabled();
            prefs.setTimerEnabled(enable);
            if (enable) {
                requestNotificationPermission();
                if (!UsageTimer.hasUsageAccess(this)) {
                    List<Menus.Item> perms = new ArrayList<>();
                    perms.add(Menus.item("◫", "Open usage access settings", this::requestUsageAccess));
                    Menus.show(this, "Usage access needed",
                            "Focus needs Usage Access to measure how long games & social apps are used.", perms);
                }
            }
            UsageTimerService.sync(this, prefs);
        }));
        items.add(Menus.item("⏱", "Daily limit: " + UsageTimer.formatDuration(prefs.getTimerLimitMinutes() * 60_000L),
                this::showLimitDialog));
        items.add(Menus.item("◫", "Usage access: " + (UsageTimer.hasUsageAccess(this) ? "Granted" : "Needed"),
                this::requestUsageAccess));
        items.add(Menus.item("⌚", "Android date & time settings", this::openDateTimeSettings));
        items.add(Menus.item("⌂", "Set Focus as default home app", this::requestHomeRole));
        Menus.show(this, "Settings & tweaks", "Focus", items);
    }

    private void showLimitDialog() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setHint("Hours, e.g. 2.5");
        float hours = prefs.getTimerLimitMinutes() / 60f;
        input.setText(hours == Math.round(hours) ? String.valueOf((int) hours) : String.valueOf(hours));
        input.setSelectAllOnFocus(true);
        new AlertDialog.Builder(this)
                .setTitle("Daily games & social limit")
                .setMessage("Combined time allowed per day, in hours. A 5% grace period is added before apps lock.")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (dialog, which) -> {
                    try {
                        float value = Float.parseFloat(input.getText().toString().trim());
                        int minutes = Math.round(value * 60f);
                        minutes = Math.max(10, Math.min(24 * 60, minutes));
                        prefs.setTimerLimitMinutes(minutes);
                        UsageTimerService.sync(this, prefs);
                        Toast.makeText(this, "Daily limit: " + UsageTimer.formatDuration(minutes * 60_000L),
                                Toast.LENGTH_SHORT).show();
                    } catch (NumberFormatException e) {
                        Toast.makeText(this, "Enter a number of hours", Toast.LENGTH_SHORT).show();
                    }
                }).show();
    }

    private void requestUsageAccess() {
        if (UsageTimer.hasUsageAccess(this)) {
            Toast.makeText(this, "Usage access already granted", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
        } catch (ActivityNotFoundException e) {
            try { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
            catch (ActivityNotFoundException ignored) { }
        }
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 31);
        }
    }

    private void maybeAskDefaultHome() {
        if (!prefs.isSetupComplete() || prefs.hasAskedDefaultHome()) return;
        prefs.setAskedDefaultHome();
        List<Menus.Item> items = new ArrayList<>();
        items.add(Menus.item("⌂", "Make Focus my default home", this::requestHomeRole));
        items.add(Menus.item("✓", "Keep current home", () -> { }));
        Menus.show(this, "Use Focus as your home screen", "Press Home and Focus opens instead of your old launcher.", items);
    }

    private void requestHomeRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            RoleManager roles = getSystemService(RoleManager.class);
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), 20);
                return;
            }
        }
        openHomeSettings();
    }

    private void lockScreen() {
        DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        ComponentName admin = new ComponentName(this, FocusDeviceAdminReceiver.class);
        if (dpm != null && dpm.isAdminActive(admin)) {
            dpm.lockNow();
            return;
        }
        try {
            Intent intent = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
            intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin);
            intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    "Allow Focus to turn the screen off when you double-tap the home screen.");
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't enable screen lock", Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (grid != null && prefs.isSetupComplete()) {
            currentPage = 0;
            render();
        }
    }

    @Override public void onBackPressed() {
        if (grid != null) {
            if (currentPage > 0) {
                currentPage = 0;
                render();
            }
            return;
        }
        super.onBackPressed();
    }

    private void openDateTimeSettings() {
        try { startActivity(new Intent(Settings.ACTION_DATE_SETTINGS)); }
        catch (ActivityNotFoundException e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
    }

    private void openHomeSettings() {
        try { startActivity(new Intent(Settings.ACTION_HOME_SETTINGS)); }
        catch (ActivityNotFoundException e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
    }

    private static ColorFilter makeGrayFilter() {
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(0f);
        return new ColorMatrixColorFilter(m);
    }
}
