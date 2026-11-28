package com.topgun1111.chatresume;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.browser.customtabs.CustomTabsClient;
import androidx.browser.customtabs.CustomTabsIntent;
import androidx.core.content.FileProvider;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

public final class MainActivity extends Activity {
    private static final int MAX_CHATS = 30;
    private static final String RESUME_ACTION = "com.topgun1111.chatresume.RESUME";
    private final List<Chat> chats = new ArrayList<>();
    private SharedPreferences preferences;
    private final Runnable updateObserver = this::render;
    private final SharedPreferences.OnSharedPreferenceChangeListener chatObserver = (store, key) -> {
        if ("chats".equals(key)) {
            loadChats();
            render();
        }
    };
    private LinearLayout layout;
    private ScrollView scroll;
    private int background, surface, border, ink, muted, accent, primaryText;
    private String incomingMessage;

    private record Chat(String url, String title) {}

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        preferences = getSharedPreferences("saved_conversations", MODE_PRIVATE);
        loadChats();
        if (state == null) acceptShare(getIntent());
        buildScreen();
        if (state == null) resumeFromShortcut(getIntent());
    }

    @Override public void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        loadChats();
        acceptShare(intent);
        render();
        resumeFromShortcut(intent);
    }

    @Override protected void onStart() {
        super.onStart();
        preferences.registerOnSharedPreferenceChangeListener(chatObserver);
        loadChats();
        UpdateJob.observe(updateObserver);
    }

    @Override protected void onStop() {
        preferences.unregisterOnSharedPreferenceChangeListener(chatObserver);
        UpdateJob.removeObserver(updateObserver);
        super.onStop();
    }

    private void resumeFromShortcut(Intent intent) {
        if (RESUME_ACTION.equals(intent.getAction()) && !chats.isEmpty()) {
            open(chats.get(0).url());
        }
    }

    private void updateShortcut() {
        ShortcutManager manager = getSystemService(ShortcutManager.class);
        if (manager == null) return;
        try {
            if (chats.isEmpty()) {
                manager.removeDynamicShortcuts(java.util.Collections.singletonList("resume"));
                return;
            }
            ShortcutInfo shortcut = new ShortcutInfo.Builder(this, "resume")
                .setShortLabel("Resume last chat")
                .setIcon(Icon.createWithResource(this, R.drawable.ic_resume))
                .setIntent(new Intent(this, MainActivity.class).setAction(RESUME_ACTION))
                .build();
            manager.setDynamicShortcuts(java.util.Collections.singletonList(shortcut));
        } catch (IllegalStateException ignored) {
            // Shortcut registration is optional when the user profile is locked.
        }
    }

    private void acceptShare(Intent intent) {
        if (!Intent.ACTION_SEND.equals(intent.getAction())) return;
        String url = ChatLinks.extract(intent.getCharSequenceExtra(Intent.EXTRA_TEXT));
        if (url == null) {
            incomingMessage = "Share the browser address of an open conversation.";
            return;
        }
        String title = intent.getStringExtra(Intent.EXTRA_SUBJECT);
        if (title != null && (title.contains("https://") || title.equalsIgnoreCase("ChatGPT"))) title = null;
        incomingMessage = save(url, title) ? "Conversation saved." : "Couldn't save. Try again.";
    }

    private void loadChats() {
        chats.clear();
        try {
            JSONArray saved = new JSONArray(preferences.getString("chats", "[]"));
            for (int i = 0; i < Math.min(MAX_CHATS, saved.length()); i++) {
                JSONObject item = saved.getJSONObject(i);
                String url = ChatLinks.extract(item.getString("url"));
                if (url != null) chats.add(new Chat(url, item.getString("title")));
            }
        } catch (org.json.JSONException ignored) {
            // Retain any readable conversations.
        }
    }

    private boolean persist(List<Chat> next) {
        JSONArray saved = new JSONArray();
        for (Chat chat : next) {
            JSONObject item = new JSONObject();
            try {
                item.put("url", chat.url()).put("title", chat.title());
            } catch (org.json.JSONException exception) {
                return false;
            }
            saved.put(item);
        }
        if (!preferences.edit().putString("chats", saved.toString()).commit()) return false;
        chats.clear();
        chats.addAll(next);
        updateShortcut();
        return true;
    }

    private boolean save(String url, String title) {
        List<Chat> next = new ArrayList<>(chats);
        for (Chat chat : chats) {
            if (chat.url().equals(url)) {
                next.remove(chat);
                if (title == null || title.trim().isEmpty()) title = chat.title();
                break;
            }
        }
        if (title == null || title.trim().isEmpty()) title = "Saved conversation";
        title = title.trim();
        next.add(0, new Chat(url, title.substring(0, Math.min(title.length(), 100))));
        if (next.size() > MAX_CHATS) next.remove(MAX_CHATS);
        return persist(next);
    }

    private void open(String url) {
        Uri uri = Uri.parse(url);
        String browser = CustomTabsClient.getPackageName(this, null);
        if (browser != null) {
            CustomTabsIntent tab = new CustomTabsIntent.Builder().setShowTitle(true).build();
            tab.intent.setPackage(browser);
            try {
                tab.launchUrl(this, uri);
                return;
            } catch (ActivityNotFoundException ignored) {
                // A removed or disabled browser can disappear after package lookup.
            }
        }
        Intent browserSelector = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER);
        for (android.content.pm.ResolveInfo handler : getPackageManager().queryIntentActivities(browserSelector, 0)) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, uri).setPackage(handler.activityInfo.packageName));
                return;
            } catch (ActivityNotFoundException ignored) {
                // Try another installed browser.
            }
        }
        toast("Install a web browser to open ChatGPT.");
    }

    private void buildScreen() {
        boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
        background = dark ? 0xff161c19 : 0xfff3f6f3;
        surface = dark ? 0xff202a25 : 0xffffffff;
        border = dark ? 0xff39493f : 0xffd6e2da;
        ink = dark ? 0xffecf5ef : 0xff14231c;
        muted = dark ? 0xffaebfb5 : 0xff4b6256;
        accent = dark ? 0xff8addbc : 0xff176a53;
        primaryText = dark ? 0xff09281d : 0xffffffff;
        getWindow().setStatusBarColor(android.graphics.Color.TRANSPARENT);
        getWindow().setNavigationBarColor(android.graphics.Color.TRANSPARENT);
        if (!dark) {
            getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(background);
        scroll.setClipToPadding(false);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        LinearLayout frame = new LinearLayout(this);
        frame.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(24), dp(20), dp(24));
        int available = getResources().getDisplayMetrics().widthPixels;
        frame.addView(layout, new LinearLayout.LayoutParams(Math.min(available, dp(600)), -2));
        scroll.addView(frame);
        setContentView(scroll);
        render();
    }

    private void render() {
        if (layout == null) return;
        int previousScroll = scroll.getScrollY();
        layout.removeAllViews();
        text(layout, getString(R.string.app_name), 32, ink, true);
        text(layout, "Return to the ChatGPT threads you save.", 16, muted, false);

        LinearLayout resume = card();
        if (chats.isEmpty()) {
            text(resume, "Save your first conversation", 21, ink, true);
            text(resume, "Open a thread in the browser. Share its page address to Chat Resume, or paste it here.", 15, muted, false);
            action(resume, "Open ChatGPT", true, () -> open(ChatLinks.HOME));
            action(resume, "Paste conversation link", false, this::pasteDialog);
        } else {
            Chat first = chats.get(0);
            text(resume, "Last saved conversation", 14, muted, true);
            text(resume, first.title(), 22, ink, true);
            action(resume, "Resume conversation", true, () -> open(first.url()));
            action(resume, "Paste conversation link", false, this::pasteDialog);
            action(resume, "Open ChatGPT home", false, () -> open(ChatLinks.HOME));
        }
        addUpdateCard();
        if (!chats.isEmpty()) {
            text(layout, "Saved conversations", 20, ink, true);
            for (Chat chat : chats) addChatRow(chat);
        }
        if (previousScroll > 0) scroll.post(() -> scroll.scrollTo(0, previousScroll));
        if (incomingMessage != null) {
            toast(incomingMessage);
            incomingMessage = null;
        }
    }

    private void addChatRow(Chat chat) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams outer = new LinearLayout.LayoutParams(-1, -2);
        outer.bottomMargin = dp(5);
        layout.addView(row, outer);
        TextView title = textView(chat.title(), 16, ink, true);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setMinHeight(dp(52));
        title.setPadding(dp(14), dp(8), dp(8), dp(8));
        title.setBackground(buttonBackground(surface, border));
        title.setOnClickListener(view -> {
            if (save(chat.url(), chat.title())) render();
            open(chat.url());
        });
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView options = textView("⋯", 24, accent, true);
        options.setContentDescription("Options for " + chat.title());
        options.setGravity(Gravity.CENTER);
        options.setOnClickListener(view -> new AlertDialog.Builder(this).setTitle(chat.title())
            .setItems(new String[]{"Rename", "Remove"}, (dialog, selected) -> {
                if (selected == 0) renameDialog(chat);
                else {
                    List<Chat> next = new ArrayList<>(chats);
                    next.remove(chat);
                    if (persist(next)) render();
                    else toast("Couldn't remove conversation.");
                }
            }).show());
        row.addView(options, new LinearLayout.LayoutParams(dp(50), dp(52)));
    }

    private void pasteDialog() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setSingleLine(true);
        input.setHint("https://chatgpt.com/c/…");
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Conversation address")
            .setView(input).setNegativeButton("Cancel", null).setPositiveButton("Save", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String url = ChatLinks.extract(input.getText());
            if (url == null) {
                input.setError("Use the address of the open conversation.");
            } else if (save(url, null)) {
                dialog.dismiss();
                render();
            } else input.setError("Couldn't save. Try again.");
        }));
        dialog.show();
    }

    private void renameDialog(Chat chat) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(100)});
        input.setText(chat.title());
        input.selectAll();
        new AlertDialog.Builder(this).setTitle("Rename conversation").setView(input)
            .setNegativeButton("Cancel", null).setPositiveButton("Save", (dialog, which) -> {
                String title = input.getText().toString().trim();
                if (title.isEmpty()) return;
                List<Chat> next = new ArrayList<>(chats);
                int index = next.indexOf(chat);
                if (index < 0) return;
                next.set(index, new Chat(chat.url(), title));
                if (persist(next)) render();
                else toast("Couldn't rename conversation.");
            }).show();
    }

    private void addUpdateCard() {
        LinearLayout updates = card();
        text(updates, "App updates", 20, ink, true);
        try {
            text(updates, "Installed " + getPackageManager().getPackageInfo(getPackageName(), 0).versionName, 14, muted, false);
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {}
        if (getPackageName().endsWith(".preview")) {
            text(updates, "Install a signed release to use in-app updates.", 14, muted, false);
            return;
        }
        if (UpdateJob.status != null) text(updates, UpdateJob.status, 15, muted, false);
        if (UpdateJob.busy) {
            android.widget.ProgressBar progress = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            progress.setIndeterminate(true);
            updates.addView(progress);
            return;
        }
        if (UpdateJob.apk != null && UpdateJob.apk.isFile()) {
            action(updates, "Install update", true, this::installUpdate);
        } else if (UpdateJob.plan != null) {
            UpdateClient.Plan plan = UpdateJob.plan;
            if (plan.patch() != null && !UpdateJob.patchFailed) {
                action(updates, "Download partial update · " + formatSize(plan.patch().asset().size()),
                    true, () -> UpdateJob.download(getApplicationContext(), true));
            }
            action(updates, "Download full update · " + formatSize(plan.full().size()),
                plan.patch() == null || UpdateJob.patchFailed, () -> UpdateJob.download(getApplicationContext(), false));
        }
        action(updates, "Check for updates", false, () -> UpdateJob.check(getApplicationContext()));
    }

    private String formatSize(long size) {
        return android.text.format.Formatter.formatShortFileSize(this, size);
    }

    private void installUpdate() {
        if (!getPackageManager().canRequestPackageInstalls()) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
                toast("Allow installs from Chat Resume, then tap Install update again.");
            } catch (ActivityNotFoundException exception) {
                toast("Your device settings prevent APK installation.");
            }
            return;
        }
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".updates", UpdateJob.apk);
            Intent install = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(install);
        } catch (ActivityNotFoundException | IllegalArgumentException exception) {
            toast("Android couldn't open the installer.");
        }
    }

    private LinearLayout card() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(14), dp(16), dp(14));
        panel.setBackground(shape(surface, border));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(12);
        params.bottomMargin = dp(14);
        layout.addView(panel, params);
        return panel;
    }

    private TextView textView(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private void text(LinearLayout parent, String value, int size, int color, boolean bold) {
        TextView view = textView(value, size, color, bold);
        view.setPadding(0, dp(3), 0, dp(5));
        parent.addView(view);
    }

    private void action(LinearLayout parent, String label, boolean primary, Runnable onClick) {
        android.widget.Button button = new android.widget.Button(this);
        button.setText(label);
        button.setTextSize(15);
        button.setAllCaps(false);
        button.setTextColor(primary ? primaryText : accent);
        button.setMinHeight(dp(50));
        button.setMinimumHeight(dp(50));
        button.setPadding(dp(12), dp(8), dp(12), dp(8));
        button.setBackgroundTintList(null);
        button.setBackground(buttonBackground(primary ? accent : surface, primary ? accent : border));
        button.setOnClickListener(view -> onClick.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(8);
        parent.addView(button, params);
    }

    private GradientDrawable shape(int fill, int stroke) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setStroke(dp(1), stroke);
        shape.setCornerRadius(dp(15));
        return shape;
    }

    private RippleDrawable buttonBackground(int fill, int stroke) {
        return new RippleDrawable(ColorStateList.valueOf(0x22888888), shape(fill, stroke), null);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
