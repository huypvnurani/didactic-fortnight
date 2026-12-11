package com.yuhtahn.carhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.NumberPicker;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collections;
import java.util.List;

/**
 * Màn hình trong suốt chỉ để hiện hộp thoại của Car Home. Nó chạy trong task riêng nên nằm
 * trên cửa sổ app ở ô bên trái; hộp thoại mở thẳng từ launcher thì bị cửa sổ đó che.
 * Đóng hộp thoại cuối cùng thì màn hình này tự đóng.
 */
public class MenuActivity extends Activity {
    static final String MENU = "menu";
    static final String COUNTDOWNS = "countdowns";
    static final String PICK_SLOT = "pick_slot";
    static final String UNPIN = "unpin";
    private static final String EXTRA_WHAT = "what";
    private static final String EXTRA_PKG = "pkg";
    private static final int THEME = android.R.style.Theme_DeviceDefault_Dialog_Alert;

    private int open;
    /** Đang mở menu từ màn hình chính: giữ nguyên dải che thanh tiêu đề ô app. */
    static boolean opening;

    static void open(Context c, String what) {
        opening = true;
        c.startActivity(new Intent(c, MenuActivity.class).putExtra(EXTRA_WHAT, what)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
    }

    static void unpin(Context c, String pkg) {
        opening = true;
        c.startActivity(new Intent(c, MenuActivity.class).putExtra(EXTRA_WHAT, UNPIN)
                .putExtra(EXTRA_PKG, pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String what = getIntent().getStringExtra(EXTRA_WHAT);
        if (MENU.equals(what)) showMenu();
        else if (COUNTDOWNS.equals(what)) manageCountdowns();
        else if (PICK_SLOT.equals(what)) pickSlotApp();
        else if (UNPIN.equals(what)) confirmUnpin(getIntent().getStringExtra(EXTRA_PKG));
        else finish();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(0, 0);
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    private AlertDialog.Builder builder() {
        return new AlertDialog.Builder(this, THEME);
    }

    /** Hiện hộp thoại; khi không còn hộp thoại nào mở thì đóng màn hình này. */
    private void show(AlertDialog.Builder b) {
        AlertDialog d = b.create();
        d.setOnDismissListener(x -> {
            open--;
            getWindow().getDecorView().post(() -> {
                if (open <= 0 && !isFinishing()) finish();
            });
        });
        open++;
        d.show();
    }

    private void showMenu() {
        String[] items = {"Đổi app cho ô bên trái", "Ngày đếm ngược", "Tất cả ứng dụng",
                "Cài đặt Android", "Chọn launcher mặc định"};
        show(builder()
                .setTitle("Car Home")
                .setItems(items, (d, w) -> {
                    switch (w) {
                        case 0: pickSlotApp(); break;
                        case 1: manageCountdowns(); break;
                        case 2: startActivity(new Intent(this, AppsActivity.class)); break;
                        case 3: startActivity(new Intent(Settings.ACTION_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); break;
                        case 4: startActivity(new Intent(Settings.ACTION_HOME_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); break;
                    }
                }));
    }

    private void pickSlotApp() {
        final List<Apps.App> apps = Apps.all(this);
        String[] labels = new String[apps.size()];
        for (int k = 0; k < apps.size(); k++) labels[k] = apps.get(k).label;
        show(builder()
                .setTitle("Chọn app cho ô bên trái")
                .setItems(labels, (d, which) ->
                        Apps.prefs(this).edit().putString(Apps.PREF_SLOT_PKG, apps.get(which).pkg).apply()));
    }

    private void confirmUnpin(String pkg) {
        Apps.App app = pkg == null ? null : Apps.load(this, pkg);
        if (app == null) {
            finish();
            return;
        }
        show(builder()
                .setTitle(app.label)
                .setItems(new String[]{"Bỏ ghim khỏi màn hình chính"}, (d, w) -> Apps.togglePin(this, app.pkg)));
    }

    private void manageCountdowns() {
        final List<Countdown.Day> days = Countdown.load(this);
        LocalDate today = LocalDate.now();
        String[] items = new String[days.size() + 1];
        for (int k = 0; k < days.size(); k++) {
            Countdown.Next n = Countdown.next(Collections.singletonList(days.get(k)), today);
            items[k] = days.get(k).label() + (n == null ? ""
                    : n.daysLeft == 0 ? "   (hôm nay)" : "   (còn " + n.daysLeft + " ngày)");
        }
        items[days.size()] = "+ Thêm ngày";
        show(builder()
                .setTitle("Ngày đếm ngược")
                .setItems(items, (d, w) -> {
                    if (w == days.size()) {
                        addCountdown();
                    } else {
                        Countdown.Day day = days.get(w);
                        show(builder()
                                .setTitle("Xóa ngày " + day.label() + "?")
                                .setPositiveButton("Xóa", (d2, w2) -> Countdown.remove(this, day))
                                .setNegativeButton("Thôi", null));
                    }
                }));
    }

    /** Chọn ngày/tháng (lặp lại hằng năm) bằng hai cột cuộn, không có năm. */
    private void addCountdown() {
        LocalDate today = LocalDate.now();
        final NumberPicker day = new NumberPicker(this);
        day.setMinValue(1);
        day.setMaxValue(31);
        day.setValue(today.getDayOfMonth());
        final NumberPicker month = new NumberPicker(this);
        month.setMinValue(1);
        month.setMaxValue(12);
        month.setValue(today.getMonthValue());
        String[] months = new String[12];
        for (int k = 0; k < 12; k++) months[k] = "Tháng " + (k + 1);
        month.setDisplayedValues(months);
        NumberPicker.OnValueChangeListener fix = (pk, o, n) ->
                day.setMaxValue(YearMonth.of(2024, month.getValue()).lengthOfMonth()); // 2024 nhuận: có 29/2
        month.setOnValueChangedListener(fix);
        fix.onValueChange(month, 0, 0);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(dp(16), dp(8), dp(16), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(120), ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(12), 0, dp(12), 0);
        row.addView(day, lp);
        row.addView(month, new LinearLayout.LayoutParams(lp));

        show(builder()
                .setTitle("Thêm ngày đếm ngược")
                .setView(row)
                .setPositiveButton("Thêm", (d, w) -> Countdown.add(this, day.getValue(), month.getValue()))
                .setNegativeButton("Thôi", null));
    }
}
