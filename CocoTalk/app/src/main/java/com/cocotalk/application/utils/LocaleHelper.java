package com.cocotalk.application.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;

import java.util.Locale;

/**
 * Ngôn ngữ của app.
 *  - Mặc định "system": theo ngôn ngữ của điện thoại. Máy để tiếng Việt → tiếng Việt (values-vi),
 *    mọi ngôn ngữ khác → tiếng Anh (values, bản mặc định).
 *  - Người dùng có thể ép "vi" hoặc "en" ở màn hình đăng nhập hoặc tab Cá nhân.
 */
public class LocaleHelper {

    public static final String LANG_SYSTEM = "system";
    public static final String LANG_VI = "vi";
    public static final String LANG_EN = "en";

    // Khóa mới: bản cũ luôn tự ghi "vi" vào Constants.KEY_LANGUAGE nên không dùng lại được,
    // đổi khóa để mọi người bắt đầu lại từ "Theo hệ thống".
    private static final String KEY_APP_LANGUAGE = "app_language";

    public static Context onAttach(Context context) {
        return wrap(context, getLanguage(context));
    }

    /** Lựa chọn đã lưu: "system", "vi" hoặc "en". */
    public static String getLanguage(Context context) {
        SharedPreferences preferences = context.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE);
        return preferences.getString(KEY_APP_LANGUAGE, LANG_SYSTEM);
    }

    /** Ngôn ngữ thật đang hiển thị: "vi" hoặc "en". */
    public static String getResolvedLanguage(Context context) {
        return resolve(getLanguage(context));
    }

    /** Lưu lựa chọn và trả về context đã đổi ngôn ngữ. */
    public static Context setLocale(Context context, String language) {
        persist(context, language);
        return wrap(context, language);
    }

    /**
     * Đổi ngôn ngữ ngay khi app đang chạy: lưu lựa chọn và cập nhật luôn resources của
     * Application (thông báo, bản xem trước tin nhắn… lấy chuỗi từ application context).
     * Màn hình đang mở cần recreate() để nạp lại chuỗi.
     */
    @SuppressWarnings("deprecation")
    public static void changeLanguage(Context context, String language) {
        persist(context, language);
        Locale locale = localeFor(language);
        Locale.setDefault(locale);
        Context app = context.getApplicationContext();
        Resources res = app.getResources();
        Configuration config = new Configuration(res.getConfiguration());
        config.setLocale(locale);
        res.updateConfiguration(config, res.getDisplayMetrics());
    }

    private static Context wrap(Context context, String language) {
        Locale locale = localeFor(language);
        Locale.setDefault(locale);
        Configuration config = new Configuration(context.getResources().getConfiguration());
        config.setLocale(locale);
        return context.createConfigurationContext(config);
    }

    /** "system" → ngôn ngữ của máy (Android tự chọn values-vi hoặc values tiếng Anh). */
    private static Locale localeFor(String language) {
        if (LANG_VI.equals(language)) return new Locale(LANG_VI);
        if (LANG_EN.equals(language)) return new Locale(LANG_EN);
        return systemLocale();
    }

    private static String resolve(String language) {
        if (LANG_VI.equals(language) || LANG_EN.equals(language)) return language;
        return LANG_VI.equals(systemLocale().getLanguage()) ? LANG_VI : LANG_EN;
    }

    private static Locale systemLocale() {
        return Resources.getSystem().getConfiguration().getLocales().get(0);
    }

    private static void persist(Context context, String language) {
        SharedPreferences preferences = context.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE);
        preferences.edit().putString(KEY_APP_LANGUAGE, language).apply();
    }
}