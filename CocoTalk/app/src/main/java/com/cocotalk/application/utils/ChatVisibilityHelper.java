package com.cocotalk.application.utils;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Quản lý trạng thái hiển thị cuộc trò chuyện cục bộ theo từng tài khoản (không sửa cấu trúc Firestore chung):
 * 1. Xóa cuộc trò chuyện & Khôi phục khi lỡ tay xóa.
 * 2. Ẩn cuộc trò chuyện & Mã PIN 4 chữ số riêng cho đoạn chat đã ẩn.
 */
public final class ChatVisibilityHelper {

    private static final String PREF_DELETED_PREFIX = "deleted_convs_";
    private static final String PREF_HIDDEN_PREFIX = "hidden_convs_";
    private static final String PREF_HIDDEN_PIN_PREFIX = "hidden_chat_pin_hash_";

    private static final MutableLiveData<Long> visibilityVersion = new MutableLiveData<>(0L);
    @Nullable
    private static String pendingUndoConversationId;

    private ChatVisibilityHelper() { }

    public static LiveData<Long> getVisibilityVersion() {
        return visibilityVersion;
    }

    private static void notifyChanged() {
        visibilityVersion.postValue(System.currentTimeMillis());
    }

    public static void setPendingUndoConversationId(@Nullable String conversationId) {
        pendingUndoConversationId = conversationId;
    }

    @Nullable
    public static String consumePendingUndoConversationId() {
        String id = pendingUndoConversationId;
        pendingUndoConversationId = null;
        return id;
    }

    private static SharedPreferences prefs(@NonNull Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE);
    }

    // ===================== XÓA & KHÔI PHỤC CUỘC TRÒ CHUYỆN =====================

    public static void deleteConversation(@NonNull Context context,
                                          @NonNull String uid,
                                          @NonNull String conversationId) {
        Map<String, Long> map = getDeletedMap(context, uid);
        map.put(conversationId, System.currentTimeMillis());
        saveDeletedMap(context, uid, map);
        notifyChanged();
    }

    public static void restoreConversation(@NonNull Context context,
                                           @NonNull String uid,
                                           @NonNull String conversationId) {
        Map<String, Long> map = getDeletedMap(context, uid);
        if (map.remove(conversationId) != null) {
            saveDeletedMap(context, uid, map);
            notifyChanged();
        }
    }

    public static long getDeletedAt(@Nullable Context context,
                                    @Nullable String uid,
                                    @Nullable String conversationId) {
        if (conversationId == null) return 0L;
        Long ts = getDeletedMap(context, uid).get(conversationId);
        return ts != null ? ts : 0L;
    }

    @NonNull
    public static Map<String, Long> getDeletedMap(@Nullable Context context, @Nullable String uid) {
        Map<String, Long> result = new HashMap<>();
        if (context == null || uid == null || uid.isEmpty()) return result;
        Set<String> raw = prefs(context).getStringSet(PREF_DELETED_PREFIX + uid, null);
        if (raw == null) return result;
        for (String entry : raw) {
            int idx = entry.lastIndexOf('|');
            if (idx > 0 && idx < entry.length() - 1) {
                String convId = entry.substring(0, idx);
                try {
                    long ts = Long.parseLong(entry.substring(idx + 1));
                    result.put(convId, ts);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return result;
    }

    private static void saveDeletedMap(@NonNull Context context,
                                       @NonNull String uid,
                                       @NonNull Map<String, Long> map) {
        Set<String> out = new HashSet<>();
        for (Map.Entry<String, Long> e : map.entrySet()) {
            out.add(e.getKey() + "|" + e.getValue());
        }
        prefs(context).edit().putStringSet(PREF_DELETED_PREFIX + uid, out).apply();
    }

    // ===================== ẨN CUỘC TRÒ CHUYỆN & MÃ PIN ẨN =====================

    public static boolean hasHiddenPin(@Nullable Context context, @Nullable String uid) {
        if (context == null || uid == null || uid.isEmpty()) return false;
        String hash = prefs(context).getString(PREF_HIDDEN_PIN_PREFIX + uid, null);
        return hash != null && !hash.isEmpty();
    }

    public static void setHiddenPin(@NonNull Context context,
                                    @NonNull String uid,
                                    @NonNull String pin) {
        prefs(context).edit()
                .putString(PREF_HIDDEN_PIN_PREFIX + uid, sha256(uid + ":hidden:" + pin))
                .apply();
    }

    public static boolean verifyHiddenPin(@Nullable Context context,
                                          @Nullable String uid,
                                          @Nullable String pin) {
        if (context == null || uid == null || uid.isEmpty() || pin == null || pin.length() != 4) {
            return false;
        }
        String saved = prefs(context).getString(PREF_HIDDEN_PIN_PREFIX + uid, null);
        if (saved == null || saved.isEmpty()) return false;
        return saved.equals(sha256(uid + ":hidden:" + pin));
    }

    public static void hideConversation(@NonNull Context context,
                                        @NonNull String uid,
                                        @NonNull String conversationId) {
        Set<String> set = getHiddenIds(context, uid);
        set.add(conversationId);
        prefs(context).edit().putStringSet(PREF_HIDDEN_PREFIX + uid, set).apply();
    }

    public static void unhideConversation(@NonNull Context context,
                                          @NonNull String uid,
                                          @NonNull String conversationId) {
        Set<String> set = getHiddenIds(context, uid);
        if (set.remove(conversationId)) {
            prefs(context).edit().putStringSet(PREF_HIDDEN_PREFIX + uid, set).apply();
        }
    }

    public static boolean isHidden(@Nullable Context context,
                                   @Nullable String uid,
                                   @Nullable String conversationId) {
        if (conversationId == null) return false;
        return getHiddenIds(context, uid).contains(conversationId);
    }

    @NonNull
    public static Set<String> getHiddenIds(@Nullable Context context, @Nullable String uid) {
        if (context == null || uid == null || uid.isEmpty()) return new HashSet<>();
        Set<String> raw = prefs(context).getStringSet(PREF_HIDDEN_PREFIX + uid, null);
        return raw != null ? new HashSet<>(raw) : new HashSet<>();
    }

    private static String sha256(@NonNull String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] bytes = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(input.hashCode());
        }
    }
}
