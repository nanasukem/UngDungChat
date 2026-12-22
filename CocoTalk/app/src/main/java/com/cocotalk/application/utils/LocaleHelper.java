package com.cocotalk.application.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;

import java.util.Locale;

public class LocaleHelper {

    public static final String LANG_SYSTEM = "system";
    public static final String LANG_VI = "vi";
    public static final String LANG_EN = "en";

    private static final String KEY_APP_LANGUAGE = "app_language";

    public static Context onAttach(Context context) {
        return wrap(context, getLanguage(context));
    }

    public static String getLanguage(Context context) {
        SharedPreferences preferences = context.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE);
        return preferences.getString(KEY_APP_LANGUAGE, LANG_SYSTEM);
    }

    public static String getResolvedLanguage(Context context) {
        return resolve(getLanguage(context));
    }

    public static Context setLocale(Context context, String language) {
        persist(context, language);
        return wrap(context, language);
    }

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