package com.cocotalk.application.data.repository;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.cocotalk.application.CocoTalkApp;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.utils.Constants;
import com.cocotalk.application.utils.PhoneUtils;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.WriteBatch;
import com.google.firebase.messaging.FirebaseMessaging;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class UserRepo {
    private final FirebaseFirestore db;

    public interface UserCallback {
        void onResult(@Nullable User user);
        void onError(String message);
    }

    public interface UsersListCallback {
        void onResult(@NonNull List<User> users);
        void onError(String message);
    }

    public interface CompleteCallback {
        void onSuccess();
        void onError(String message);
    }

    public interface PhoneExistsCallback {
        void onResult(boolean exists);
    }

    public UserRepo() {
        this.db = FirebaseFirestore.getInstance();
    }

    public void getUserByUid(@NonNull String uid, @NonNull UserCallback callback) {
        db.collection(Constants.KEY_COLLECTION_USERS)
                .document(uid)
                .get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot.exists()) {
                        callback.onResult(parseUserSnapshot(snapshot));
                    } else {
                        callback.onResult(null);
                    }
                })
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    /**
     * Kiểm tra hồ sơ của tài khoản đã đăng ký khi đăng nhập lại:
     */
    public void getOrMigrateUserForAuth(@NonNull String uid,
                                        @Nullable String rawPhone,
                                        @NonNull UserCallback callback) {
        getUserByUid(uid, new UserCallback() {
            @Override
            public void onResult(@Nullable User user) {
                if (user != null && user.getDisplayName() != null && !user.getDisplayName().trim().isEmpty()) {
                    if (user.getPhone() != null && !user.getPhone().isEmpty()) {
                        registerPhoneIndex(user.getPhone());
                    }
                    callback.onResult(user);
                    return;
                }
                if (rawPhone == null || rawPhone.trim().isEmpty()) {
                    callback.onResult(user);
                    return;
                }
                findUserByPhone(rawPhone, new UserCallback() {
                    @Override
                    public void onResult(@Nullable User byPhoneUser) {
                        if (byPhoneUser != null
                                && byPhoneUser.getDisplayName() != null
                                && !byPhoneUser.getDisplayName().trim().isEmpty()) {
                            byPhoneUser.setUid(uid);
                            saveUserProfile(byPhoneUser, new CompleteCallback() {
                                @Override
                                public void onSuccess() {
                                    callback.onResult(byPhoneUser);
                                }

                                @Override
                                public void onError(String message) {
                                    callback.onResult(byPhoneUser);
                                }
                            });
                        } else {
                            callback.onResult(null);
                        }
                    }

                    @Override
                    public void onError(String message) {
                        callback.onResult(user);
                    }
                });
            }

            @Override
            public void onError(String message) {
                callback.onError(message);
            }
        });
    }

    public ListenerRegistration listenUser(@NonNull String uid, @NonNull UserCallback callback) {
        return db.collection(Constants.KEY_COLLECTION_USERS)
                .document(uid)
                .addSnapshotListener((snapshot, error) -> {
                    if (error != null) {
                        callback.onError(error.getMessage());
                        return;
                    }
                    if (snapshot != null && snapshot.exists()) {
                        callback.onResult(parseUserSnapshot(snapshot));
                    } else {
                        callback.onResult(null);
                    }
                });
    }

    public static User parseUserSnapshot(@NonNull DocumentSnapshot snapshot) {
        User user = new User();
        user.setUid(snapshot.getId());
        String displayName = snapshot.getString("displayName");
        if (displayName != null) {
            user.setDisplayName(displayName);
        }
        String nameLower = snapshot.getString("nameLower");
        if (nameLower != null) {
            user.setNameLower(nameLower);
        }
        String phone = snapshot.getString("phone");
        if (phone != null) {
            user.setPhone(phone);
        }
        String avatarUrl = snapshot.getString("avatarUrl");
        if (avatarUrl != null) {
            user.setAvatarUrl(avatarUrl);
        }
        String coverUrl = snapshot.getString("coverUrl");
        if (coverUrl != null) {
            user.setCoverUrl(coverUrl);
        }
        String bio = snapshot.getString("bio");
        if (bio != null) {
            user.setBio(bio);
        }
        Boolean showStatus = snapshot.getBoolean("showOnlineStatus");
        boolean showOnlineStatus = (showStatus == null) || showStatus;
        user.setShowOnlineStatus(showOnlineStatus);
        Boolean isOnline = snapshot.getBoolean("isOnline");
        if (isOnline == null) {
            isOnline = snapshot.getBoolean("online");
        }
        user.setOnline(showOnlineStatus && isOnline != null && isOnline);
        user.setLastSeen(showOnlineStatus ? extractMillis(snapshot.get("lastSeen")) : 0L);
        String fcmToken = snapshot.getString("fcmToken");
        if (fcmToken != null) {
            user.setFcmToken(fcmToken);
        }
        String language = snapshot.getString("language");
        if (language != null) {
            user.setLanguage(language);
        }
        return user;
    }

    private static long extractMillis(@Nullable Object value) {
        if (value instanceof Timestamp) return ((Timestamp) value).toDate().getTime();
        if (value instanceof Date) return ((Date) value).getTime();
        if (value instanceof Number) return ((Number) value).longValue();
        return 0L;
    }

    public void updateUserProfile(@NonNull String uid,
                                  @NonNull String displayName,
                                  @Nullable String bio,
                                  @Nullable String avatarUrl,
                                  @NonNull CompleteCallback callback) {
        String trimmedName = displayName.trim();
        Map<String, Object> updates = new HashMap<>();
        updates.put("displayName", trimmedName);
        updates.put("nameLower", trimmedName.toLowerCase(Locale.ROOT));
        updates.put("bio", bio != null ? bio.trim() : "");
        if (avatarUrl != null) {
            updates.put("avatarUrl", avatarUrl);
        }

        db.collection(Constants.KEY_COLLECTION_USERS)
                .document(uid)
                .set(updates, SetOptions.merge())
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    public void updateAvatarUrl(@NonNull String uid,
                                @NonNull String avatarUrl,
                                @NonNull CompleteCallback callback) {
        Map<String, Object> updates = new HashMap<>();
        updates.put("avatarUrl", avatarUrl);
        db.collection(Constants.KEY_COLLECTION_USERS)
                .document(uid)
                .set(updates, SetOptions.merge())
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    public void updateCoverUrl(@NonNull String uid,
                               @NonNull String coverUrl,
                               @NonNull CompleteCallback callback) {
        Map<String, Object> updates = new HashMap<>();
        updates.put("coverUrl", coverUrl);
        db.collection(Constants.KEY_COLLECTION_USERS)
                .document(uid)
                .set(updates, SetOptions.merge())
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    public void saveUserProfile(@NonNull User user, @NonNull CompleteCallback callback) {
        String normalizedPhone = PhoneUtils.normalizePhone(user.getPhone());
        user.setPhone(normalizedPhone);
        if (user.getDisplayName() != null) {
            user.setNameLower(user.getDisplayName().trim().toLowerCase());
        }

        Map<String, Object> data = new HashMap<>();
        data.put("uid", user.getUid());
        data.put("phone", normalizedPhone);
        data.put("displayName", user.getDisplayName());
        data.put("nameLower", user.getNameLower());
        data.put("avatarUrl", user.getAvatarUrl() != null ? user.getAvatarUrl() : "");
        data.put("bio", user.getBio() != null ? user.getBio() : "");
        data.put("isOnline", user.isShowOnlineStatus());
        data.put("showOnlineStatus", user.isShowOnlineStatus());
        data.put("lastSeen", System.currentTimeMillis());
        data.put("language", user.getLanguage() != null ? user.getLanguage() : "vi");

        db.collection(Constants.KEY_COLLECTION_USERS)
                .document(user.getUid())
                .set(data, SetOptions.merge())
                .addOnSuccessListener(unused -> {
                    registerPhoneIndex(normalizedPhone);
                    refreshFcmToken(user.getUid());
                    callback.onSuccess();
                })
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    public void findUserByPhone(@NonNull String rawPhone, @NonNull UserCallback callback) {
        String normalizedPhone = PhoneUtils.normalizePhone(rawPhone);
        if (normalizedPhone.isEmpty()) {
            callback.onResult(null);
            return;
        }

        db.collection(Constants.KEY_COLLECTION_USERS)
                .whereEqualTo("phone", normalizedPhone)
                .limit(1)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    if (!querySnapshot.isEmpty()) {
                        DocumentSnapshot doc = querySnapshot.getDocuments().get(0);
                        callback.onResult(parseUserSnapshot(doc));
                    } else {
                        callback.onResult(null);
                    }
                })
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    public void refreshFcmToken(@NonNull String uid) {
        FirebaseMessaging.getInstance().getToken()
                .addOnSuccessListener(token -> {
                    if (token != null && !token.isEmpty()) {
                        db.collection(Constants.KEY_COLLECTION_USERS)
                                .document(uid)
                                .update("fcmToken", token);
                    }
                });
    }

    private static final String PREF_SHOW_ONLINE_PREFIX = "show_online_status_";

    public static boolean isShowOnlineStatusCached(@Nullable Context context, @NonNull String uid) {
        if (context == null) return true;
        return context.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE)
                .getBoolean(PREF_SHOW_ONLINE_PREFIX + uid, true);
    }

    public static void cacheShowOnlineStatus(@Nullable Context context,
                                             @NonNull String uid,
                                             boolean showOnlineStatus) {
        if (context == null) return;
        context.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(PREF_SHOW_ONLINE_PREFIX + uid, showOnlineStatus)
                .apply();
    }

    public void updateOnlineStatus(@NonNull String uid, boolean isOnline) {
        boolean allowOnline = isShowOnlineStatusCached(CocoTalkApp.getInstance(), uid);
        Map<String, Object> updates = new HashMap<>();
        if (!allowOnline) {
            updates.put("isOnline", false);
        } else {
            updates.put("isOnline", isOnline);
            updates.put("lastSeen", System.currentTimeMillis());
        }
        db.collection(Constants.KEY_COLLECTION_USERS)
                .document(uid)
                .update(updates);
    }

    public void updateShowOnlineStatus(@NonNull String uid,
                                       boolean showOnlineStatus,
                                       @Nullable CompleteCallback callback) {
        cacheShowOnlineStatus(CocoTalkApp.getInstance(), uid, showOnlineStatus);
        Map<String, Object> updates = new HashMap<>();
        updates.put("showOnlineStatus", showOnlineStatus);
        updates.put("isOnline", showOnlineStatus);
        if (showOnlineStatus) {
            updates.put("lastSeen", System.currentTimeMillis());
        }
        db.collection(Constants.KEY_COLLECTION_USERS)
                .document(uid)
                .set(updates, SetOptions.merge())
                .addOnSuccessListener(unused -> {
                    if (callback != null) callback.onSuccess();
                })
                .addOnFailureListener(e -> {
                    if (callback != null) callback.onError(e.getMessage());
                });
    }

    public void updateLanguage(@NonNull String uid, @NonNull String language) {
        Map<String, Object> updates = new HashMap<>();
        updates.put("language", language);
        db.collection(Constants.KEY_COLLECTION_USERS)
                .document(uid)
                .set(updates, SetOptions.merge());
    }

    /**
     * Ghi nhận SĐT đã đăng ký vào phone_index/{+84...} (không chứa dữ liệu cá nhân)
     * để kiểm tra trùng SĐT ngay trước khi gửi OTP.
     */
    public void registerPhoneIndex(@NonNull String rawPhone) {
        String normalized = PhoneUtils.normalizePhone(rawPhone);
        if (normalized.isEmpty()) return;
        Map<String, Object> doc = new HashMap<>();
        doc.put("exists", true);
        db.collection(Constants.KEY_COLLECTION_PHONE_INDEX)
                .document(normalized)
                .set(doc, SetOptions.merge());
    }

    /**
     * Đồng bộ toàn bộ SĐT của các tài khoản cũ trong collection users sang phone_index/{+84...}
     * để mọi tài khoản cũ đều được chặn ngay trước bước OTP khi đăng ký trùng.
     */
    public void backfillAllPhoneIndexes() {
        db.collection(Constants.KEY_COLLECTION_USERS)
                .limit(200)
                .get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot == null || snapshot.isEmpty()) return;
                    WriteBatch batch = db.batch();
                    boolean hasWrites = false;
                    for (DocumentSnapshot doc : snapshot.getDocuments()) {
                        String phone = doc.getString("phone");
                        if (phone != null && !phone.trim().isEmpty()) {
                            String normalized = PhoneUtils.normalizePhone(phone);
                            if (!normalized.isEmpty()) {
                                Map<String, Object> data = new HashMap<>();
                                data.put("exists", true);
                                batch.set(db.collection(Constants.KEY_COLLECTION_PHONE_INDEX)
                                        .document(normalized), data, SetOptions.merge());
                                hasWrites = true;
                            }
                        }
                    }
                    if (hasWrites) {
                        batch.commit();
                    }
                });
    }

    /**
     * Kiểm tra nhanh trước khi gửi OTP xem SĐT đã tồn tại trong phone_index/{+84...} chưa.
     */
    public void isPhoneIndexed(@NonNull String rawPhone, @NonNull PhoneExistsCallback callback) {
        String normalized = PhoneUtils.normalizePhone(rawPhone);
        if (normalized.isEmpty()) {
            callback.onResult(false);
            return;
        }
        db.collection(Constants.KEY_COLLECTION_PHONE_INDEX)
                .document(normalized)
                .get()
                .addOnSuccessListener(snapshot -> callback.onResult(snapshot != null && snapshot.exists()))
                .addOnFailureListener(e -> {
                    android.util.Log.w("UserRepo", "isPhoneIndexed failed: " + e.getMessage());
                    callback.onResult(false);
                });
    }

    /**
     * Xóa dữ liệu hồ sơ người dùng trên Firestore (users/{uid}, friends, labels, phone_index) trước khi xóa tài khoản Auth.
     */
    public void deleteUserData(@NonNull String uid, @NonNull CompleteCallback callback) {
        db.collection(Constants.KEY_COLLECTION_USERS)
                .document(uid)
                .get()
                .addOnCompleteListener(userTask -> {
                    String userPhone = (userTask.isSuccessful() && userTask.getResult() != null)
                            ? userTask.getResult().getString("phone")
                            : null;
                    db.collection(Constants.KEY_COLLECTION_USERS)
                            .document(uid)
                            .collection(Constants.KEY_SUBCOLLECTION_FRIENDS)
                            .get()
                            .addOnCompleteListener(friendsTask -> {
                                db.collection(Constants.KEY_COLLECTION_USERS)
                                        .document(uid)
                                        .collection(Constants.KEY_SUBCOLLECTION_LABELS)
                                        .get()
                                        .addOnCompleteListener(labelsTask -> {
                                            WriteBatch batch = db.batch();
                                            if (friendsTask.isSuccessful() && friendsTask.getResult() != null) {
                                                for (DocumentSnapshot doc : friendsTask.getResult().getDocuments()) {
                                                    batch.delete(doc.getReference());
                                                    batch.delete(db.collection(Constants.KEY_COLLECTION_USERS)
                                                            .document(doc.getId())
                                                            .collection(Constants.KEY_SUBCOLLECTION_FRIENDS)
                                                            .document(uid));
                                                }
                                            }
                                            if (labelsTask.isSuccessful() && labelsTask.getResult() != null) {
                                                for (DocumentSnapshot doc : labelsTask.getResult().getDocuments()) {
                                                    batch.delete(doc.getReference());
                                                }
                                            }
                                            if (userPhone != null && !userPhone.isEmpty()) {
                                                String normalized = PhoneUtils.normalizePhone(userPhone);
                                                if (!normalized.isEmpty()) {
                                                    batch.delete(db.collection(Constants.KEY_COLLECTION_PHONE_INDEX)
                                                            .document(normalized));
                                                }
                                            }
                                            batch.delete(db.collection(Constants.KEY_COLLECTION_USERS).document(uid));
                                            batch.commit()
                                                    .addOnSuccessListener(unused -> callback.onSuccess())
                                                    .addOnFailureListener(e -> callback.onError(e.getMessage()));
                                        });
                            });
                });
    }

    /**
     * Tìm kiếm người dùng theo tên (nameLower / displayName không dấu) hoặc số điện thoại (+84...).
     * Kết hợp truy vấn prefix trên Firestore (nameLower) và lọc chứa từ khóa để tìm được cả tên gọi cuối
     * (VD gõ "Anh" vẫn ra "Huỳnh Anh") cũng như tìm theo số điện thoại.
     */
    public void searchUsers(@NonNull String rawQuery, @NonNull UsersListCallback callback) {
        String trimmed = rawQuery.trim();
        if (trimmed.isEmpty()) {
            callback.onResult(new ArrayList<>());
            return;
        }

        String queryLower = trimmed.toLowerCase(Locale.ROOT);
        String queryFolded = foldAccents(queryLower);
        String digitsOnly = trimmed.replaceAll("[^0-9+]", "");
        boolean looksLikePhone = !digitsOnly.isEmpty() && digitsOnly.replace("+", "").length() >= 3;
        String normalizedPhone = looksLikePhone ? PhoneUtils.normalizePhone(trimmed) : "";

        Map<String, User> merged = new LinkedHashMap<>();

        // Bước 1: Truy vấn prefix trực tiếp theo trường nameLower (đúng thiết kế Firestore)
        db.collection(Constants.KEY_COLLECTION_USERS)
                .orderBy("nameLower")
                .startAt(queryLower)
                .endAt(queryLower + "\uf8ff")
                .limit(30)
                .get()
                .addOnCompleteListener(prefixTask -> {
                    if (prefixTask.isSuccessful() && prefixTask.getResult() != null) {
                        for (DocumentSnapshot doc : prefixTask.getResult().getDocuments()) {
                            User u = parseUserSnapshot(doc);
                            merged.put(u.getUid(), u);
                        }
                    }

                    // Bước 2: Bổ sung tìm theo số điện thoại và tìm chứa từ khóa (tên giữa / tên cuối / không dấu)
                    db.collection(Constants.KEY_COLLECTION_USERS)
                            .limit(100)
                            .get()
                            .addOnSuccessListener(allSnapshot -> {
                                for (DocumentSnapshot doc : allSnapshot.getDocuments()) {
                                    User u = parseUserSnapshot(doc);
                                    if (merged.containsKey(u.getUid())) continue;

                                    String nameLower = u.getNameLower() != null && !u.getNameLower().isEmpty()
                                            ? u.getNameLower()
                                            : (u.getDisplayName() != null ? u.getDisplayName().toLowerCase(Locale.ROOT) : "");
                                    String nameFolded = foldAccents(nameLower);
                                    String phone = u.getPhone() != null ? u.getPhone() : "";
                                    String localPhone = phone.startsWith("+84") ? ("0" + phone.substring(3)) : phone;

                                    boolean matchName = nameLower.contains(queryLower) || nameFolded.contains(queryFolded);
                                    boolean matchPhone = looksLikePhone && (
                                            (!normalizedPhone.isEmpty() && phone.contains(normalizedPhone))
                                                    || phone.contains(digitsOnly)
                                                    || localPhone.contains(digitsOnly)
                                    );

                                    if (matchName || matchPhone) {
                                        merged.put(u.getUid(), u);
                                    }
                                }
                                callback.onResult(new ArrayList<>(merged.values()));
                            })
                            .addOnFailureListener(e -> {
                                if (!merged.isEmpty()) {
                                    callback.onResult(new ArrayList<>(merged.values()));
                                } else {
                                    callback.onError(e.getMessage());
                                }
                            });
                });
    }

    private static String foldAccents(@NonNull String input) {
        String normalized = Normalizer.normalize(input, Normalizer.Form.NFD);
        return normalized
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D');
    }
}
