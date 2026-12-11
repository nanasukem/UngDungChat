package com.cocotalk.application.utils;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatDelegate;

/**
 * Quản lý chế độ giao diện Sáng / Tối / Theo hệ thống (Người 1 – Tuần 5).
 * Tương thích sẵn với values-night/colors.xml và values-night/themes.xml.
 */
public final class ThemeHelper {

    public static final String THEME_SYSTEM = "system";
    public static final String THEME_LIGHT = "light";
    public static final String THEME_DARK = "dark";

    private static final String KEY_APP_THEME = "app_theme";

    private ThemeHelper() {}

    public static void applySavedTheme(@NonNull Context context) {
        applyMode(getTheme(context));
    }

    @NonNull
    public static String getTheme(@NonNull Context context) {
        SharedPreferences prefs = context.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_APP_THEME, THEME_SYSTEM);
    }

    public static void setTheme(@NonNull Context context, @NonNull String themeMode) {
        SharedPreferences prefs = context.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_APP_THEME, themeMode).apply();
        applyMode(themeMode);
    }

    private static void applyMode(@NonNull String themeMode) {
        if (THEME_LIGHT.equals(themeMode)) {
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
        } else if (THEME_DARK.equals(themeMode)) {
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
        } else {
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        }
    }
}
