package com.yuhtahn.wheelkeys;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.view.KeyEvent;

/** Cấu hình: phím nào, kiểu bấm nào, làm hành động gì. Lưu trong SharedPreferences. */
final class Config {
    static final String PREFS = "cfg";

    static final String GESTURE_SINGLE = "single";
    static final String GESTURE_DOUBLE = "double";
    static final String GESTURE_HOLD = "hold";
    static final String[] GESTURES = {GESTURE_SINGLE, GESTURE_DOUBLE, GESTURE_HOLD};
    static final String[] GESTURE_LABELS = {"Bấm 1 lần", "Bấm 2 lần", "Giữ lâu"};

    /** Phím vô lăng hỗ trợ. Với Android Auto, chỉ 2 phím chuyển bài tới được app. */
    static final int[] KEYS = {
            KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_SEARCH,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_CALL,
            KeyEvent.KEYCODE_ENDCALL,
            KeyEvent.KEYCODE_HOME,
    };
    static final String[] KEY_LABELS = {
            "Nút bài tiếp",
            "Nút bài trước",
            "Nút giọng nói",
            "Nút Play/Pause",
            "Nút nghe máy (CarPlay)",
            "Nút cúp máy (CarPlay)",
            "Nút Home (thanh bên trái)",
    };
    /** Ghi chú cho phím mà xe không gửi được tín hiệu giữ lâu. */
    static String keyNote(int keyCode) {
        if (keyCode == KeyEvent.KEYCODE_MEDIA_NEXT || keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
            return "Xe không gửi tín hiệu giữ lâu cho nút này.";
        }
        if (keyCode == KeyEvent.KEYCODE_SEARCH) {
            return "Khi dùng Android Auto, box Carlinkit giữ nút này để mở trợ lý nên app không đổi được.";
        }
        if (keyCode == KeyEvent.KEYCODE_CALL || keyCode == KeyEvent.KEYCODE_ENDCALL) {
            return "Chỉ có tín hiệu khi kết nối CarPlay có dây.";
        }
        return null;
    }

    static final String ACTION_DEFAULT = "default";
    static final String ACTION_NONE = "none";
    static final String ACTION_PLAY_PAUSE = "play_pause";
    static final String ACTION_NEXT = "next";
    static final String ACTION_PREV = "prev";
    static final String ACTION_BACK = "back";
    static final String ACTION_HOME = "home";
    static final String ACTION_RECENTS = "recents";
    static final String ACTION_NOTIFICATIONS = "notifications";
    static final String ACTION_ASSIST = "assist";
    static final String ACTION_APP_PREFIX = "app:";

    static final String[] ACTIONS = {
            ACTION_DEFAULT, ACTION_PLAY_PAUSE, ACTION_NEXT, ACTION_PREV,
            ACTION_BACK, ACTION_HOME, ACTION_RECENTS, ACTION_NOTIFICATIONS,
            ACTION_ASSIST, ACTION_NONE,
    };
    static final String[] ACTION_LABELS = {
            "Mặc định (như cũ)", "Phát / Tạm dừng", "Bài tiếp", "Bài trước",
            "Back (quay lại)", "Về màn hình chính", "Ứng dụng gần đây", "Mở thanh thông báo",
            "Trợ lý giọng nói", "Không làm gì",
    };
    static final String PICK_APP_LABEL = "Mở ứng dụng…";

    static final String PREF_FLOAT_BACK = "float_back";
    static final String PREF_FLOAT_X = "float_x";
    static final String PREF_FLOAT_Y = "float_y";
    static final String PREF_LAST_EVENT = "last_event";

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static String key(int keyCode, String gesture) {
        return "k" + keyCode + "_" + gesture;
    }

    static String get(Context c, int keyCode, String gesture) {
        return prefs(c).getString(key(keyCode, gesture), builtInDefault(keyCode, gesture));
    }

    /** Nút Home trên màn: giữ = Back, bấm 2 lần = đa nhiệm, trừ khi anh đổi. */
    private static String builtInDefault(int keyCode, String gesture) {
        if (keyCode == KeyEvent.KEYCODE_HOME) {
            if (GESTURE_HOLD.equals(gesture)) return ACTION_BACK;
            if (GESTURE_DOUBLE.equals(gesture)) return ACTION_RECENTS;
        }
        return ACTION_DEFAULT;
    }

    static boolean isCustom(String action) {
        return !ACTION_DEFAULT.equals(action);
    }

    static String actionLabel(Context c, String action) {
        if (action.startsWith(ACTION_APP_PREFIX)) {
            String pkg = action.substring(ACTION_APP_PREFIX.length());
            try {
                PackageManager pm = c.getPackageManager();
                return "Mở " + pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
            } catch (PackageManager.NameNotFoundException e) {
                return "Mở " + pkg + " (đã gỡ)";
            }
        }
        for (int i = 0; i < ACTIONS.length; i++) {
            if (ACTIONS[i].equals(action)) return ACTION_LABELS[i];
        }
        return action;
    }

    static String keyLabel(int keyCode) {
        for (int i = 0; i < KEYS.length; i++) {
            if (KEYS[i] == keyCode) return KEY_LABELS[i];
        }
        return KeyEvent.keyCodeToString(keyCode);
    }

    static String gestureLabel(String gesture) {
        for (int i = 0; i < GESTURES.length; i++) {
            if (GESTURES[i].equals(gesture)) return GESTURE_LABELS[i];
        }
        return gesture;
    }

    private Config() {}
}
