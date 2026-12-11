package com.yuhtahn.carhome;

import android.content.Context;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Các ngày dương lịch lặp lại hằng năm để đếm ngược. Lưu dạng "ngày/tháng" trong app.
 * Luôn đếm tới mốc gần nhất sắp tới; qua mốc thì sang mốc tiếp theo, chỉ có một mốc thì
 * đếm sang năm sau (365 hoặc 366 ngày).
 */
final class Countdown {
    private static final String PREF = "countdowns";

    static final class Day {
        final int day, month;

        Day(int day, int month) {
            this.day = day;
            this.month = month;
        }

        String label() {
            return String.format(java.util.Locale.US, "%02d/%02d", day, month);
        }
    }

    /** Mốc gần nhất: ngày dương sắp tới và số ngày còn lại (0 là hôm nay). */
    static final class Next {
        final Day day;
        final long daysLeft;

        Next(Day day, long daysLeft) {
            this.day = day;
            this.daysLeft = daysLeft;
        }
    }

    static List<Day> load(Context c) {
        List<Day> out = new ArrayList<>();
        String s = Apps.prefs(c).getString(PREF, "");
        for (String part : s.split(",")) {
            String[] dm = part.split("/");
            if (dm.length != 2) continue;
            try {
                out.add(new Day(Integer.parseInt(dm[0]), Integer.parseInt(dm[1])));
            } catch (NumberFormatException ignored) {
            }
        }
        out.sort((a, b) -> a.month != b.month ? a.month - b.month : a.day - b.day);
        return out;
    }

    static void save(Context c, List<Day> days) {
        StringBuilder sb = new StringBuilder();
        for (Day d : days) {
            if (sb.length() > 0) sb.append(',');
            sb.append(d.day).append('/').append(d.month);
        }
        Apps.prefs(c).edit().putString(PREF, sb.toString()).apply();
    }

    static void add(Context c, int day, int month) {
        List<Day> days = load(c);
        for (Day d : days) if (d.day == day && d.month == month) return;
        days.add(new Day(day, month));
        save(c, days);
    }

    static void remove(Context c, Day target) {
        List<Day> days = load(c);
        days.removeIf(d -> d.day == target.day && d.month == target.month);
        save(c, days);
    }

    /** Lần tới của ngày này kể từ hôm nay (tính cả hôm nay). 29/2 thì chờ năm nhuận. */
    private static LocalDate nextOccurrence(Day d, LocalDate today) {
        for (int y = today.getYear(); y < today.getYear() + 8; y++) {
            LocalDate candidate;
            try {
                candidate = LocalDate.of(y, d.month, d.day);
            } catch (java.time.DateTimeException e) {
                continue; // 29/2 năm không nhuận
            }
            if (!candidate.isBefore(today)) return candidate;
        }
        return null;
    }

    static Next next(Context c) {
        return next(load(c), LocalDate.now());
    }

    static Next next(List<Day> days, LocalDate today) {
        Next best = null;
        for (Day d : days) {
            LocalDate when = nextOccurrence(d, today);
            if (when == null) continue;
            long left = ChronoUnit.DAYS.between(today, when);
            if (best == null || left < best.daysLeft) best = new Next(d, left);
        }
        return best;
    }

    private Countdown() {}
}
