package com.cocotalk.application.data.repository;

import android.app.Activity;

import androidx.annotation.NonNull;

import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.PhoneAuthCredential;
import com.google.firebase.auth.PhoneAuthOptions;
import com.google.firebase.auth.PhoneAuthProvider;
import com.google.firebase.auth.UserInfo;

import java.util.concurrent.TimeUnit;

public class AuthRepo {
    private static final String SYNTHETIC_EMAIL_DOMAIN = "@cocotalk.app";
    private final FirebaseAuth firebaseAuth;

    public interface AuthCallback {
        void onSuccess(FirebaseUser user);
        void onError(String message);
    }

    public interface CompleteCallback {
        void onSuccess();
        void onError(String message);
    }

    public interface DeleteAccountCallback {
        void onSuccess();
        void onRequiresRecentLogin();
        void onError(String message);
    }

    public AuthRepo() {
        this.firebaseAuth = FirebaseAuth.getInstance();
    }

    // Liên kết mật khẩu cùng UID trên Firebase
    public static String phoneToSyntheticEmail(@NonNull String normalizedPhone) {
        String digits = normalizedPhone.replaceAll("[^0-9]", "");
        return digits + SYNTHETIC_EMAIL_DOMAIN;
    }

    public FirebaseUser getCurrentUser() {
        return firebaseAuth.getCurrentUser();
    }

    public String getCurrentUid() {
        FirebaseUser user = firebaseAuth.getCurrentUser();
        return user != null ? user.getUid() : null;
    }

    public boolean isLoggedIn() {
        return firebaseAuth.getCurrentUser() != null;
    }

    public void sendOtp(@NonNull String normalizedPhone,
                        @NonNull Activity activity,
                        @NonNull PhoneAuthProvider.OnVerificationStateChangedCallbacks callbacks,
                        PhoneAuthProvider.ForceResendingToken resendToken) {
        PhoneAuthOptions.Builder builder = PhoneAuthOptions.newBuilder(firebaseAuth)
                .setPhoneNumber(normalizedPhone)
                .setTimeout(30L, TimeUnit.SECONDS)
                .setActivity(activity)
                .setCallbacks(callbacks);

        if (resendToken != null) {
            builder.setForceResendingToken(resendToken);
        }

        PhoneAuthProvider.verifyPhoneNumber(builder.build());
    }

    public void signInWithCredential(@NonNull PhoneAuthCredential credential,
                                     @NonNull AuthCallback callback) {
        firebaseAuth.signInWithCredential(credential)
                .addOnCompleteListener(task -> {
                    if (task.isSuccessful() && task.getResult() != null && task.getResult().getUser() != null) {
                        callback.onSuccess(task.getResult().getUser());
                    } else {
                        String error = task.getException() != null
                                ? task.getException().getMessage()
                                : "Verification failed";
                        callback.onError(error);
                    }
                });
    }

     //Đăng nhập bằng SĐT và nhập mật khẩu.

    public void signInWithPhonePassword(@NonNull String normalizedPhone,
                                        @NonNull String password,
                                        @NonNull AuthCallback callback) {
        String email = phoneToSyntheticEmail(normalizedPhone);
        firebaseAuth.signInWithEmailAndPassword(email, password)
                .addOnCompleteListener(task -> {
                    if (task.isSuccessful() && task.getResult() != null && task.getResult().getUser() != null) {
                        callback.onSuccess(task.getResult().getUser());
                    } else {
                        String error = task.getException() != null
                                ? task.getException().getMessage()
                                : "Invalid credentials";
                        callback.onError(error);
                    }
                });
    }

    // Quên mật khẩu và reset mật khẩu.
    public void setOrUpdatePassword(@NonNull String normalizedPhone,
                                    @NonNull String newPassword,
                                    @NonNull CompleteCallback callback) {
        FirebaseUser user = firebaseAuth.getCurrentUser();
        if (user == null) {
            callback.onError("User not authenticated");
            return;
        }

        boolean hasPasswordProvider = false;
        for (UserInfo info : user.getProviderData()) {
            if (EmailAuthProvider.PROVIDER_ID.equals(info.getProviderId())) {
                hasPasswordProvider = true;
                break;
            }
        }

        if (hasPasswordProvider) {
            user.updatePassword(newPassword)
                    .addOnSuccessListener(unused -> callback.onSuccess())
                    .addOnFailureListener(e -> callback.onError(e.getMessage()));
        } else {
            String email = phoneToSyntheticEmail(normalizedPhone);
            AuthCredential emailCred = EmailAuthProvider.getCredential(email, newPassword);
            user.linkWithCredential(emailCred)
                    .addOnSuccessListener(authResult -> callback.onSuccess())
                    .addOnFailureListener(e -> callback.onError(e.getMessage()));
        }
    }

    public void reauthenticateWithPhonePassword(@NonNull String normalizedPhone,
                                                @NonNull String password,
                                                @NonNull CompleteCallback callback) {
        FirebaseUser user = firebaseAuth.getCurrentUser();
        if (user == null) {
            callback.onError("User not authenticated");
            return;
        }
        String email = !normalizedPhone.trim().isEmpty()
                ? phoneToSyntheticEmail(normalizedPhone)
                : (user.getEmail() != null ? user.getEmail() : "");
        if (email.isEmpty()) {
            callback.onError("User email not found");
            return;
        }
        AuthCredential credential = EmailAuthProvider.getCredential(email, password);
        user.reauthenticate(credential)
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    public void deleteCurrentAccount(@NonNull DeleteAccountCallback callback) {
        FirebaseUser user = firebaseAuth.getCurrentUser();
        if (user == null) {
            callback.onError("User not authenticated");
            return;
        }
        user.delete()
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> {
                    if (e instanceof FirebaseAuthRecentLoginRequiredException) {
                        callback.onRequiresRecentLogin();
                    } else {
                        callback.onError(e.getMessage());
                    }
                });
    }

    public interface ExistsCallback {
        void onResult(boolean exists);
    }

    public boolean currentUserHasPasswordProvider() {
        FirebaseUser user = firebaseAuth.getCurrentUser();
        if (user == null) return false;
        for (UserInfo info : user.getProviderData()) {
            if (EmailAuthProvider.PROVIDER_ID.equals(info.getProviderId())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Kiểm tra trước khi gửi OTP xem SĐT đã từng liên kết mật khẩu trên Firebase Auth chưa.
     */
    @SuppressWarnings("deprecation")
    public void checkPhonePasswordExists(@NonNull String normalizedPhone, @NonNull ExistsCallback callback) {
        String email = phoneToSyntheticEmail(normalizedPhone);
        firebaseAuth.fetchSignInMethodsForEmail(email)
                .addOnSuccessListener(result -> {
                    boolean exists = result != null
                            && result.getSignInMethods() != null
                            && !result.getSignInMethods().isEmpty();
                    callback.onResult(exists);
                })
                .addOnFailureListener(e -> callback.onResult(false));
    }

    public void signOut() {
        firebaseAuth.signOut();
    }
}
