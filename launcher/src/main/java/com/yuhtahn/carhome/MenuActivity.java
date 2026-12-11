package com.yuhtahn.carhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;

import java.time.LocalDate;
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
        show(b.create());
    }

    private void show(Dialog d) {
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

    /** Chọn ngày trên lịch; chỉ lưu ngày/tháng (lặp lại hằng năm), năm chọn gì cũng được. */
    private void addCountdown() {
        LocalDate today = LocalDate.now();
        DatePickerDialog d = new DatePickerDialog(this,
                (v, y, m, dd) -> Countdown.add(this, dd, m + 1),
                today.getYear(), today.getMonthValue() - 1, today.getDayOfMonth());
        d.setButton(DialogInterface.BUTTON_POSITIVE, "Thêm", d);
        d.setButton(DialogInterface.BUTTON_NEGATIVE, "Thôi", d);
        show(d);
    }
}
