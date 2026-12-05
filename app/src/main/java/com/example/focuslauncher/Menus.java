package com.example.focuslauncher;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Rounded, app-styled menus used instead of the default framework list dialogs. */
final class Menus {
    private Menus() {}

    static final class Item {
        final String glyph;
        final String label;
        final String detail;
        final Runnable action;

        Item(String glyph, String label, String detail, Runnable action) {
            this.glyph = glyph;
            this.label = label;
            this.detail = detail;
            this.action = action;
        }

        boolean isHeader() { return action == null; }
    }

    static Item item(String glyph, String label, Runnable action) {
        return new Item(glyph, label, null, action);
    }

    static Item item(String glyph, String label, String detail, Runnable action) {
        return new Item(glyph, label, detail, action);
    }

    static Item header(String label) {
        return new Item(null, label, null, null);
    }

    static void show(Activity activity, String title, String subtitle, List<Item> items) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.dialog_bg);
        int pad = Ui.dp(activity, 8);
        root.setPadding(pad, Ui.dp(activity, 14), pad, Ui.dp(activity, 10));

        TextView titleView = new TextView(activity);
        titleView.setText(title);
        titleView.setTextColor(activity.getColor(R.color.text));
        titleView.setTextSize(20f);
        titleView.setTypeface(titleView.getTypeface(), Typeface.BOLD);
        titleView.setPadding(Ui.dp(activity, 16), 0, Ui.dp(activity, 16), 0);
        root.addView(titleView);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = new TextView(activity);
            sub.setText(subtitle);
            sub.setTextColor(activity.getColor(R.color.text_dim));
            sub.setTextSize(13f);
            sub.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 2), Ui.dp(activity, 16), Ui.dp(activity, 10));
            root.addView(sub);
        }

        for (Item item : items) {
            if (item.isHeader()) root.addView(sectionHeader(activity, item.label));
            else root.addView(row(activity, dialog, item));
        }

        TextView cancel = new TextView(activity);
        cancel.setText("Cancel");
        cancel.setTextColor(activity.getColor(R.color.text_dim));
        cancel.setTextSize(15f);
        cancel.setGravity(Gravity.CENTER);
        cancel.setBackgroundResource(R.drawable.menu_row_bg);
        cancel.setClickable(true);
        cancel.setFocusable(true);
        LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, 48));
        cancelParams.topMargin = Ui.dp(activity, 6);
        cancel.setLayoutParams(cancelParams);
        cancel.setOnClickListener(v -> dialog.dismiss());
        root.addView(cancel);

        ScrollView scroller = new ScrollView(activity);
        scroller.setFillViewport(true);
        scroller.addView(root);
        dialog.setContentView(scroller);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.dimAmount = 0.6f;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            window.setAttributes(lp);
            window.setGravity(Gravity.BOTTOM);
        }
        dialog.show();
        if (window != null) {
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private static View sectionHeader(Activity activity, String title) {
        TextView header = new TextView(activity);
        header.setText(title.toUpperCase());
        header.setTextColor(activity.getColor(R.color.text_dim));
        header.setTextSize(12f);
        header.setLetterSpacing(0.08f);
        header.setTypeface(header.getTypeface(), Typeface.BOLD);
        header.setPadding(Ui.dp(activity, 18), Ui.dp(activity, 18), Ui.dp(activity, 16), Ui.dp(activity, 6));
        return header;
    }

    private static View row(Activity activity, Dialog dialog, Item item) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.menu_row_bg);
        row.setClickable(true);
        row.setFocusable(true);
        row.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 16), Ui.dp(activity, 10));

        TextView glyph = new TextView(activity);
        glyph.setText(item.glyph);
        glyph.setTextColor(activity.getColor(R.color.text));
        glyph.setTextSize(16f);
        glyph.setGravity(Gravity.CENTER);
        glyph.setBackgroundResource(R.drawable.menu_glyph_bg);
        LinearLayout.LayoutParams glyphParams = new LinearLayout.LayoutParams(
                Ui.dp(activity, 36), Ui.dp(activity, 36));
        glyphParams.rightMargin = Ui.dp(activity, 14);
        row.addView(glyph, glyphParams);

        LinearLayout text = new LinearLayout(activity);
        text.setOrientation(LinearLayout.VERTICAL);

        TextView label = new TextView(activity);
        label.setText(item.label);
        label.setTextColor(activity.getColor(R.color.text));
        label.setTextSize(17f);
        text.addView(label);

        if (item.detail != null && !item.detail.isEmpty()) {
            TextView detail = new TextView(activity);
            detail.setText(item.detail);
            detail.setTextColor(activity.getColor(R.color.text_dim));
            detail.setTextSize(12f);
            detail.setPadding(0, Ui.dp(activity, 2), 0, 0);
            text.addView(detail);
        }

        row.addView(text, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        row.setOnClickListener(v -> {
            dialog.dismiss();
            if (item.action != null) item.action.run();
        });
        return row;
    }

    static void showAppMenu(Activity activity, Prefs prefs, String packageName, Runnable onChanged,
                            Runnable changeApp, Runnable removeFromPage) {
        showAppMenu(activity, prefs, packageName, onChanged, changeApp, removeFromPage, true);
    }

    static void showAppMenu(Activity activity, Prefs prefs, String packageName, Runnable onChanged,
                            Runnable changeApp, Runnable removeFromPage, boolean includeHide) {
        List<Item> items = new ArrayList<>();
        String label = AppRepository.labelOf(activity, packageName);

        if (changeApp != null) items.add(item("✎", "Change app", changeApp));
        if (removeFromPage != null) items.add(item("−", "Remove from page", removeFromPage));

        items.add(item("ⓘ", "App info", () -> open(activity,
                new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + packageName)))));
        items.add(item("◔", "Notifications & mute", () -> openNotificationSettings(activity, packageName)));
        if (includeHide) {
            items.add(item("◑", "Hide from Focus", () -> {
                prefs.removeAllowedApp(packageName);
                if (onChanged != null) onChanged.run();
            }));
        }
        items.add(item("×", "Uninstall app", () -> {
            try {
                activity.startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + packageName)));
            } catch (Exception e) {
                Toast.makeText(activity, "Couldn't open uninstall", Toast.LENGTH_SHORT).show();
            }
        }));

        show(activity, label, packageName, items);
    }

    private static void openNotificationSettings(Activity activity, String packageName) {
        Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
        intent.putExtra(Settings.EXTRA_APP_PACKAGE, packageName);
        open(activity, intent);
    }

    private static void open(Activity activity, Intent intent) {
        try {
            activity.startActivity(intent);
        } catch (Exception e) {
            try {
                activity.startActivity(new Intent(Settings.ACTION_SETTINGS));
            } catch (Exception ignored) {
                Toast.makeText(activity, "Couldn't open settings", Toast.LENGTH_SHORT).show();
            }
        }
    }
}
