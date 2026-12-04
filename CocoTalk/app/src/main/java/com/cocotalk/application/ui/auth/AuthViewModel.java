package com.cocotalk.application.ui.auth;

import android.app.Activity;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.data.repository.UserRepo;
import com.google.firebase.FirebaseException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.PhoneAuthCredential;
import com.google.firebase.auth.PhoneAuthProvider;

public class AuthViewModel extends ViewModel {
    private final AuthRepo authRepo = new AuthRepo();
    private final UserRepo userRepo = new UserRepo();

    private final MutableLiveData<Boolean> isLoading = new MutableLiveData<>(false);
    private final MutableLiveData<String> errorMessage = new MutableLiveData<>();
    private final MutableLiveData<Boolean> loginPasswordFailed = new MutableLiveData<>(false);
    private final MutableLiveData<String> verificationIdLive = new MutableLiveData<>();
    private final MutableLiveData<FirebaseUser> otpVerifiedUser = new MutableLiveData<>();
    private final MutableLiveData<Boolean> passwordUpdated = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> hasExistingProfile = new MutableLiveData<>();
    private final MutableLiveData<Boolean> profileSaved = new MutableLiveData<>(false);

    private static PhoneAuthProvider.ForceResendingToken sharedResendToken;

    public LiveData<Boolean> getIsLoading() { return isLoading; }
    public LiveData<String> getErrorMessage() { return errorMessage; }
    public LiveData<Boolean> getLoginPasswordFailed() { return loginPasswordFailed; }
    public LiveData<String> getVerificationIdLive() { return verificationIdLive; }
    public LiveData<FirebaseUser> getOtpVerifiedUser() { return otpVerifiedUser; }
    public LiveData<Boolean> getPasswordUpdated() { return passwordUpdated; }
    public LiveData<Boolean> getHasExistingProfile() { return hasExistingProfile; }
    public LiveData<Boolean> getProfileSaved() { return profileSaved; }

    public void clearError() {
        errorMessage.setValue(null);
    }

    public void clearLoginPasswordFailed() {
        loginPasswordFailed.setValue(false);
    }

    public void clearVerificationId() {
        verificationIdLive.setValue(null);
    }

    public void clearOtpVerifiedUser() {
        otpVerifiedUser.setValue(null);
    }

    // Đăng nhập bằng SĐT + Mật khẩu.
    public void loginWithPassword(@NonNull String normalizedPhone, @NonNull String password) {
        isLoading.setValue(true);
        errorMessage.setValue(null);
        loginPasswordFailed.setValue(false);

        authRepo.signInWithPhonePassword(normalizedPhone, password, new AuthRepo.AuthCallback() {
            @Override
            public void onSuccess(FirebaseUser user) {
                checkUserProfile(user.getUid(), normalizedPhone);
            }

            @Override
            public void onError(String message) {
                isLoading.postValue(false);
                loginPasswordFailed.postValue(true);
            }
        });
    }

    // Gửi mã OTP cho luồng Đăng ký hoặc Quên mật khẩu.
    public void sendOtp(@NonNull String normalizedPhone, @NonNull Activity activity, boolean isResend) {
        isLoading.setValue(true);
        errorMessage.setValue(null);

        PhoneAuthProvider.OnVerificationStateChangedCallbacks callbacks =
                new PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                    @Override
                    public void onVerificationCompleted(@NonNull PhoneAuthCredential credential) {
                        signInWithPhoneCredential(credential);
                    }

                    @Override
                    public void onVerificationFailed(@NonNull FirebaseException e) {
                        isLoading.postValue(false);
                        errorMessage.postValue(e.getMessage());
                    }

                    @Override
                    public void onCodeSent(@NonNull String verificationId,
                                           @NonNull PhoneAuthProvider.ForceResendingToken token) {
                        isLoading.postValue(false);
                        sharedResendToken = token;
                        verificationIdLive.postValue(verificationId);
                    }
                };

        authRepo.sendOtp(normalizedPhone, activity, callbacks, (isResend && sharedResendToken != null) ? sharedResendToken : null);
    }

    public void verifyOtpCode(@NonNull String verificationId, @NonNull String otpCode) {
        PhoneAuthCredential credential = PhoneAuthProvider.getCredential(verificationId, otpCode);
        signInWithPhoneCredential(credential);
    }

    public void signInWithPhoneCredential(@NonNull PhoneAuthCredential credential) {
        isLoading.setValue(true);
        errorMessage.setValue(null);

        authRepo.signInWithCredential(credential, new AuthRepo.AuthCallback() {
            @Override
            public void onSuccess(FirebaseUser user) {
                isLoading.postValue(false);
                otpVerifiedUser.postValue(user);
            }

            @Override
            public void onError(String message) {
                isLoading.postValue(false);
                errorMessage.postValue(message);
            }
        });
    }

    // Lưu mật khẩu mới sau khi xác thực OTP thành công
    public void setOrUpdatePassword(@NonNull String normalizedPhone, @NonNull String newPassword) {
        isLoading.setValue(true);
        errorMessage.setValue(null);

        authRepo.setOrUpdatePassword(normalizedPhone, newPassword, new AuthRepo.CompleteCallback() {
            @Override
            public void onSuccess() {
                passwordUpdated.postValue(true);
                FirebaseUser user = authRepo.getCurrentUser();
                if (user != null) {
                    String phone = user.getPhoneNumber() != null && !user.getPhoneNumber().isEmpty()
                            ? user.getPhoneNumber()
                            : normalizedPhone;
                    checkUserProfile(user.getUid(), phone);
                } else {
                    isLoading.postValue(false);
                }
            }

            @Override
            public void onError(String message) {
                isLoading.postValue(false);
                errorMessage.postValue(message);
            }
        });
    }

    public void checkUserProfile(@NonNull String uid, String phoneNumber) {
        isLoading.postValue(true);
        userRepo.getOrMigrateUserForAuth(uid, phoneNumber, new UserRepo.UserCallback() {
            @Override
            public void onResult(User user) {
                isLoading.postValue(false);
                boolean exists = user != null
                        && user.getDisplayName() != null
                        && !user.getDisplayName().trim().isEmpty();
                if (exists) {
                    userRepo.updateOnlineStatus(uid, true);
                    userRepo.refreshFcmToken(uid);
                }
                hasExistingProfile.postValue(exists);
            }

            @Override
            public void onError(String message) {
                isLoading.postValue(false);
                errorMessage.postValue(message);
            }
        });
    }

    public void createOrUpdateProfile(@NonNull String displayName, @NonNull String language) {
        FirebaseUser currentUser = authRepo.getCurrentUser();
        if (currentUser == null) {
            errorMessage.setValue("User not authenticated");
            return;
        }

        isLoading.setValue(true);
        String phone = currentUser.getPhoneNumber() != null ? currentUser.getPhoneNumber() : "";
        User user = new User(currentUser.getUid(), phone, displayName.trim(), "");
        user.setLanguage(language);

        userRepo.saveUserProfile(user, new UserRepo.CompleteCallback() {
            @Override
            public void onSuccess() {
                isLoading.postValue(false);
                profileSaved.postValue(true);
            }

            @Override
            public void onError(String message) {
                isLoading.postValue(false);
                errorMessage.postValue(message);
            }
        });
    }
}
