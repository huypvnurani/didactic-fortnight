package com.yuhtahn.wheelkeys;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.text.Collator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Màn hình cài đặt: chọn hành động cho từng nút vô lăng và từng kiểu bấm. */
public class MainActivity extends Activity
        implements SharedPreferences.OnSharedPreferenceChangeListener {

    private static final int BG = 0xFF101418;
    private static final int CARD = 0xFF1C232B;
    private static final int ACCENT = 0xFF42A5F5;
    private static final int TEXT = 0xFFECEFF1;
    private static final int MUTED = 0xFF90A4AE;

    private SharedPreferences prefs;
    private TextView status;
    private TextView lastEvent;
    private LinearLayout grid;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = Config.prefs(this);
        getWindow().getDecorView().setBackgroundColor(BG);
        setContentView(buildUi());
    }

    @Override
    protected void onResume() {
        super.onResume();
        prefs.registerOnSharedPreferenceChangeListener(this);
        refresh();
    }

    @Override
    protected void onPause() {
        prefs.unregisterOnSharedPreferenceChangeListener(this);
        super.onPause();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences p, String key) {
        if (Config.PREF_LAST_EVENT.equals(key)) {
            runOnUiThread(() -> lastEvent.setText(lastEventText()));
        }
    }

    // ---------------------------------------------------------------- UI

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable rounded(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(14));
        return d;
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(16), dp(20), dp(24));
        scroll.addView(root);

        // Hàng tiêu đề
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(text("Wheel Keys", 26, TEXT, true));
        status = text("", 15, MUTED, false);
        titles.addView(status);
        header.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        Switch floatSwitch = new Switch(this);
        floatSwitch.setText("Nút back nổi  ");
        floatSwitch.setTextColor(TEXT);
        floatSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        floatSwitch.setChecked(prefs.getBoolean(Config.PREF_FLOAT_BACK, false));
        floatSwitch.setOnCheckedChangeListener((b, on) ->
                prefs.edit().putBoolean(Config.PREF_FLOAT_BACK, on).apply());
        header.addView(floatSwitch);

        Button access = new Button(this);
        access.setText("Cài đặt Trợ năng");
        access.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.leftMargin = dp(16);
        header.addView(access, alp);
        root.addView(header);

        lastEvent = text("", 16, ACCENT, false);
        lastEvent.setPadding(0, dp(10), 0, dp(6));
        root.addView(lastEvent);

        TextView hint = text("Nút back nổi: chạm để quay lại, giữ để về màn hình chính, kéo để đổi chỗ.",
                13, MUTED, false);
        hint.setPadding(0, 0, 0, dp(8));
        root.addView(hint);

        grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        root.addView(grid);
        return scroll;
    }

    private void refresh() {
        boolean on = isServiceEnabled();
        status.setText(on ? "Đang chạy: đã bật trong Trợ năng"
                : "Chưa bật: vào Cài đặt Trợ năng và bật Wheel Keys");
        status.setTextColor(on ? 0xFF66BB6A : 0xFFFFA726);
        lastEvent.setText(lastEventText());
        buildGrid();
    }

    private String lastEventText() {
        String s = prefs.getString(Config.PREF_LAST_EVENT, null);
        return "Lần bấm gần nhất: " + (s == null ? "chưa có" : s);
    }

    private void buildGrid() {
        grid.removeAllViews();
        final int perRow = 3;
        LinearLayout row = null;
        for (int i = 0; i < Config.KEYS.length; i++) {
            if (i % perRow == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                grid.addView(row);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.MATCH_PARENT, 1);
            lp.setMargins(dp(6), dp(6), dp(6), dp(6));
            row.addView(buildCard(Config.KEYS[i], Config.KEY_LABELS[i]), lp);
        }
    }

    private View buildCard(int keyCode, String label) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(CARD));
        card.setPadding(dp(16), dp(12), dp(16), dp(12));
        card.addView(text(label, 19, TEXT, true));
        String note = Config.keyNote(keyCode);
        if (note != null) card.addView(text(note, 13, MUTED, false));

        for (int g = 0; g < Config.GESTURES.length; g++) {
            final String gesture = Config.GESTURES[g];
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(0, dp(6), 0, 0);
            line.addView(text(Config.GESTURE_LABELS[g], 16, MUTED, false),
                    new LinearLayout.LayoutParams(dp(96), ViewGroup.LayoutParams.WRAP_CONTENT));

            String action = Config.get(this, keyCode, gesture);
            Button b = new Button(this);
            b.setAllCaps(false);
            b.setText(Config.actionLabel(this, action));
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            b.setTextColor(Config.isCustom(action) ? 0xFFFFFFFF : MUTED);
            b.setBackground(rounded(Config.isCustom(action) ? 0xFF1565C0 : 0xFF2A333D));
            b.setMinHeight(dp(52));
            b.setSingleLine(true);
            b.setEllipsize(TextUtils.TruncateAt.END);
            b.setOnClickListener(v -> pickAction(keyCode, gesture));
            line.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            card.addView(line);
        }
        return card;
    }

    private void pickAction(int keyCode, String gesture) {
        String[] items = new String[Config.ACTION_LABELS.length + 1];
        System.arraycopy(Config.ACTION_LABELS, 0, items, 0, Config.ACTION_LABELS.length);
        items[items.length - 1] = Config.PICK_APP_LABEL;

        new AlertDialog.Builder(this)
                .setTitle(Config.keyLabel(keyCode) + " · " + Config.gestureLabel(gesture))
                .setItems(items, (d, which) -> {
                    if (which == items.length - 1) {
                        pickApp(keyCode, gesture);
                    } else {
                        save(keyCode, gesture, Config.ACTIONS[which]);
                    }
                })
                .show();
    }

    private void pickApp(int keyCode, String gesture) {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(main, 0);
        final List<String> pkgs = new ArrayList<>();
        final List<String> labels = new ArrayList<>();
        Collator collator = Collator.getInstance(new Locale("vi"));
        apps.sort((a, b) -> collator.compare(a.loadLabel(pm).toString(), b.loadLabel(pm).toString()));
        for (ResolveInfo r : apps) {
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(getPackageName()) || pkgs.contains(pkg)) continue;
            pkgs.add(pkg);
            labels.add(r.loadLabel(pm).toString());
        }
        new AlertDialog.Builder(this)
                .setTitle("Chọn ứng dụng")
                .setItems(labels.toArray(new String[0]), (d, which) ->
                        save(keyCode, gesture, Config.ACTION_APP_PREFIX + pkgs.get(which)))
                .show();
    }

    private void save(int keyCode, String gesture, String action) {
        prefs.edit().putString(Config.key(keyCode, gesture), action).apply();
        buildGrid();
    }

    private boolean isServiceEnabled() {
        String enabled = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) return false;
        String me = new ComponentName(this, WheelKeysService.class).flattenToString();
        for (String s : enabled.split(":")) {
            if (s.equalsIgnoreCase(me)) return true;
        }
        return false;
    }
}
