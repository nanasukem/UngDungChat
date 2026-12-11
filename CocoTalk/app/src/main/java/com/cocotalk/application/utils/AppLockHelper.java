package com.cocotalk.application.utils;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.cocotalk.application.ui.auth.CreateProfileActivity;
import com.cocotalk.application.ui.auth.LoginActivity;
import com.cocotalk.application.ui.auth.OtpActivity;
import com.cocotalk.application.ui.auth.SetPasswordActivity;
import com.cocotalk.application.ui.settings.PinLockActivity;
import com.cocotalk.application.ui.splash.SplashActivity;
import com.google.firebase.auth.FirebaseAuth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Quản lý khóa ứng dụng bằng mã PIN 4 chữ số (Người 1 – Tuần 5, Mức 3).
 * Mã PIN được băm bằng SHA-256 trước khi lưu vào SharedPreferences.
 */
public final class AppLockHelper {

    public static final int PIN_LENGTH = 4;

    private static final String KEY_PIN_ENABLED = "pin_lock_enabled";
    private static final String KEY_PIN_HASH = "pin_lock_hash";

    /** Trạng thái đã mở khóa trong phiên chạy hiện tại (reset khi app xuống nền). */
    private static boolean unlockedThisSession = false;

    private AppLockHelper() {}

    public static boolean isPinEnabled(@NonNull Context context) {
        SharedPreferences prefs = context.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE);
        String hash = prefs.getString(KEY_PIN_HASH, "");
        return prefs.getBoolean(KEY_PIN_ENABLED, false) && hash != null && !hash.isEmpty();
    }

    public static void savePin(@NonNull Context context, @NonNull String pin) {
        String hash = sha256(pin);
        SharedPreferences prefs = context.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE);
        prefs.edit()
                .putBoolean(KEY_PIN_ENABLED, true)
                .putString(KEY_PIN_HASH, hash)
                .apply();
        unlockedThisSession = true;
    }

    public static boolean verifyPin(@NonNull Context context, @NonNull String pin) {
        SharedPreferences prefs = context.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE);
        String savedHash = prefs.getString(KEY_PIN_HASH, "");
        return savedHash != null && !savedHash.isEmpty() && savedHash.equals(sha256(pin));
    }

    public static void disablePin(@NonNull Context context) {
        SharedPreferences prefs = context.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE);
        prefs.edit()
                .putBoolean(KEY_PIN_ENABLED, false)
                .remove(KEY_PIN_HASH)
                .apply();
        unlockedThisSession = true;
    }

    public static void markUnlocked() {
        unlockedThisSession = true;
    }

    public static void lockSession() {
        unlockedThisSession = false;
    }

    public static boolean shouldRequireUnlock(@NonNull Activity activity) {
        if (unlockedThisSession) return false;
        if (!isPinEnabled(activity)) return false;
        if (FirebaseAuth.getInstance().getCurrentUser() == null) return false;
        return !isExcludedActivity(activity);
    }

    private static boolean isExcludedActivity(@NonNull Activity activity) {
        return activity instanceof PinLockActivity
                || activity instanceof SplashActivity
                || activity instanceof LoginActivity
                || activity instanceof OtpActivity
                || activity instanceof SetPasswordActivity
                || activity instanceof CreateProfileActivity;
    }

    @NonNull
    private static String sha256(@NonNull String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] bytes = md.digest(("cocotalk_pin:" + input).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : bytes) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(input.hashCode());
        }
    }
}
