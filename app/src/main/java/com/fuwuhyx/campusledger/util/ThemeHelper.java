package com.fuwuhyx.campusledger.util;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatDelegate;

/**
 * 应用内主题模式存取。偏好独立存放，不随登录状态清理，
 * 退出登录后仍保留用户选择的外观。
 */
public class ThemeHelper {

    public static final int MODE_FOLLOW_SYSTEM = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
    public static final int MODE_LIGHT = AppCompatDelegate.MODE_NIGHT_NO;
    public static final int MODE_DARK = AppCompatDelegate.MODE_NIGHT_YES;

    private static final String PREFS_NAME = "app_theme";
    private static final String KEY_MODE = "night_mode";

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static int getMode(Context context) {
        return prefs(context).getInt(KEY_MODE, MODE_FOLLOW_SYSTEM);
    }

    public static void saveMode(Context context, int mode) {
        prefs(context).edit().putInt(KEY_MODE, mode).apply();
    }

    /** 应用启动时套用已保存的模式 */
    public static void apply(Context context) {
        AppCompatDelegate.setDefaultNightMode(getMode(context));
    }

    public static String label(int mode) {
        if (mode == MODE_LIGHT) {
            return "浅色";
        }
        if (mode == MODE_DARK) {
            return "深色";
        }
        return "跟随系统";
    }
}
