package com.cocotalk.application.ui.auth;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;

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
    private final MutableLiveData<Boolean> phoneAlreadyRegistered = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> phoneNotRegistered = new MutableLiveData<>(false);
    private final MutableLiveData<String> verificationIdLive = new MutableLiveData<>();
    private final MutableLiveData<FirebaseUser> otpVerifiedUser = new MutableLiveData<>();
    private final MutableLiveData<Boolean> passwordUpdated = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> passwordSameAsOld = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> hasExistingProfile = new MutableLiveData<>();
    private final MutableLiveData<Boolean> profileSaved = new MutableLiveData<>(false);

    private static PhoneAuthProvider.ForceResendingToken sharedResendToken;
    private static String lastOtpPhone;

    private static final long OTP_SAFETY_TIMEOUT_MS = 25_000L;
    private final Handler timeoutHandler = new Handler(Looper.getMainLooper());
    private Runnable otpTimeoutRunnable;
    private int otpRequestSeq = 0;
    private String activeFlowMode = OtpActivity.FLOW_REGISTER;

    public LiveData<Boolean> getIsLoading() { return isLoading; }
    public LiveData<String> getErrorMessage() { return errorMessage; }
    public LiveData<Boolean> getLoginPasswordFailed() { return loginPasswordFailed; }
    public LiveData<Boolean> getPhoneAlreadyRegistered() { return phoneAlreadyRegistered; }
    public LiveData<Boolean> getPhoneNotRegistered() { return phoneNotRegistered; }
    public LiveData<String> getVerificationIdLive() { return verificationIdLive; }
    public LiveData<FirebaseUser> getOtpVerifiedUser() { return otpVerifiedUser; }
    public LiveData<Boolean> getPasswordUpdated() { return passwordUpdated; }
    public LiveData<Boolean> getPasswordSameAsOld() { return passwordSameAsOld; }
    public LiveData<Boolean> getHasExistingProfile() { return hasExistingProfile; }
    public LiveData<Boolean> getProfileSaved() { return profileSaved; }

    public void clearError() {
        errorMessage.setValue(null);
    }

    public void clearLoginPasswordFailed() {
        loginPasswordFailed.setValue(false);
    }

    public void clearPhoneAlreadyRegistered() {
        phoneAlreadyRegistered.setValue(false);
    }

    public void clearPhoneNotRegistered() {
        phoneNotRegistered.setValue(false);
    }

    public void clearVerificationId() {
        verificationIdLive.setValue(null);
    }

    public void clearOtpVerifiedUser() {
        otpVerifiedUser.setValue(null);
    }

    public void clearPasswordSameAsOld() {
        passwordSameAsOld.setValue(false);
    }

    // Đăng nhập bằng SĐT + Mật khẩu.
    public void loginWithPassword(@NonNull String normalizedPhone, @NonNull String password) {
        isLoading.setValue(true);
        errorMessage.setValue(null);
        loginPasswordFailed.setValue(false);
        phoneNotRegistered.setValue(false);

        authRepo.signInWithPhonePassword(normalizedPhone, password, new AuthRepo.AuthCallback() {
            @Override
            public void onSuccess(FirebaseUser user) {
                checkUserProfile(user.getUid(), normalizedPhone);
            }

            @Override
            public void onError(String message) {
                // Phân biệt SĐT chưa đăng ký vs sai mật khẩu
                userRepo.isPhoneIndexed(normalizedPhone, indexed -> {
                    if (indexed) {
                        isLoading.postValue(false);
                        loginPasswordFailed.postValue(true);
                        return;
                    }
                    authRepo.checkPhonePasswordExists(normalizedPhone, exists -> {
                        isLoading.postValue(false);
                        if (exists) {
                            loginPasswordFailed.postValue(true);
                        } else {
                            phoneNotRegistered.postValue(true);
                        }
                    });
                });
            }
        });
    }

    public void cancelPendingOtp() {
        otpRequestSeq++;
        cancelOtpTimeout();
        if (Boolean.TRUE.equals(isLoading.getValue())) {
            isLoading.setValue(false);
        }
    }

    private void cancelOtpTimeout() {
        if (otpTimeoutRunnable != null) {
            timeoutHandler.removeCallbacks(otpTimeoutRunnable);
            otpTimeoutRunnable = null;
        }
    }

    // Gửi mã OTP cho luồng Đăng ký hoặc Quên mật khẩu.
    public void sendOtp(@NonNull String normalizedPhone, @NonNull Activity activity, boolean isResend) {
        sendOtp(normalizedPhone, activity, isResend, OtpActivity.FLOW_REGISTER);
    }

    public void sendOtp(@NonNull String normalizedPhone,
                        @NonNull Activity activity,
                        boolean isResend,
                        @NonNull String flowMode) {
        final int seq = ++otpRequestSeq;
        this.activeFlowMode = flowMode;
        cancelOtpTimeout();

        // Nếu đổi sang số điện thoại khác thì xóa token gửi lại của số cũ
        if (!normalizedPhone.equals(lastOtpPhone)) {
            sharedResendToken = null;
        }
        lastOtpPhone = normalizedPhone;

        isLoading.setValue(true);
        errorMessage.setValue(null);

        // Chống treo vòng xoay vô hạn nếu Firebase/reCAPTCHA không phản hồi
        otpTimeoutRunnable = () -> {
            if (seq == otpRequestSeq && Boolean.TRUE.equals(isLoading.getValue())) {
                otpRequestSeq++;
                isLoading.postValue(false);
                errorMessage.postValue(activity.getString(com.cocotalk.application.R.string.error_otp_timeout));
            }
        };
        timeoutHandler.postDelayed(otpTimeoutRunnable, OTP_SAFETY_TIMEOUT_MS);

        PhoneAuthProvider.OnVerificationStateChangedCallbacks callbacks =
                new PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                    @Override
                    public void onVerificationCompleted(@NonNull PhoneAuthCredential credential) {
                        if (seq != otpRequestSeq) return;
                        cancelOtpTimeout();
                        signInWithPhoneCredential(credential, activeFlowMode, normalizedPhone);
                    }

                    @Override
                    public void onVerificationFailed(@NonNull FirebaseException e) {
                        if (seq != otpRequestSeq) return;
                        cancelOtpTimeout();
                        isLoading.postValue(false);
                        errorMessage.postValue(e.getMessage());
                    }

                    @Override
                    public void onCodeSent(@NonNull String verificationId,
                                           @NonNull PhoneAuthProvider.ForceResendingToken token) {
                        if (seq != otpRequestSeq) return;
                        cancelOtpTimeout();
                        isLoading.postValue(false);
                        sharedResendToken = token;
                        verificationIdLive.postValue(verificationId);
                    }

                    @Override
                    public void onCodeAutoRetrievalTimeOut(@NonNull String verificationId) {
                        // Không cần khóa UI khi hết thời gian tự đọc SMS
                    }
                };

        PhoneAuthProvider.ForceResendingToken tokenToUse =
                (isResend && sharedResendToken != null) ? sharedResendToken : null;
        authRepo.sendOtp(normalizedPhone, activity, callbacks, tokenToUse);
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        cancelOtpTimeout();
    }

    // Kiểm tra trước khi gửi OTP ở luồng Quên mật khẩu: nếu SĐT chưa đăng ký thì báo ngay KHÔNG gửi OTP.
    public void sendOtpForForgotPassword(@NonNull String normalizedPhone, @NonNull Activity activity) {
        isLoading.setValue(true);
        errorMessage.setValue(null);
        phoneNotRegistered.setValue(false);

        userRepo.isPhoneIndexed(normalizedPhone, indexed -> {
            if (indexed) {
                sendOtp(normalizedPhone, activity, false, OtpActivity.FLOW_FORGOT_PASSWORD);
                return;
            }
            authRepo.checkPhonePasswordExists(normalizedPhone, exists -> {
                if (exists) {
                    sendOtp(normalizedPhone, activity, false, OtpActivity.FLOW_FORGOT_PASSWORD);
                } else {
                    isLoading.postValue(false);
                    phoneNotRegistered.postValue(true);
                }
            });
        });
    }

    // Kiểm tra trước khi gửi OTP ở luồng Đăng ký: nếu SĐT đã đăng ký thì báo ngay KHÔNG gửi OTP.
    public void sendOtpForRegister(@NonNull String normalizedPhone, @NonNull Activity activity) {
        isLoading.setValue(true);
        errorMessage.setValue(null);
        phoneAlreadyRegistered.setValue(false);

        userRepo.isPhoneIndexed(normalizedPhone, indexed -> {
            if (indexed) {
                isLoading.postValue(false);
                phoneAlreadyRegistered.postValue(true);
                return;
            }
            authRepo.checkPhonePasswordExists(normalizedPhone, exists -> {
                if (exists) {
                    isLoading.postValue(false);
                    phoneAlreadyRegistered.postValue(true);
                } else {
                    sendOtp(normalizedPhone, activity, false, OtpActivity.FLOW_REGISTER);
                }
            });
        });
    }

    public void verifyOtpCode(@NonNull String verificationId,
                              @NonNull String otpCode,
                              @NonNull String flowMode,
                              @NonNull String normalizedPhone) {
        PhoneAuthCredential credential = PhoneAuthProvider.getCredential(verificationId, otpCode);
        signInWithPhoneCredential(credential, flowMode, normalizedPhone);
    }

    public void verifyOtpCode(@NonNull String verificationId, @NonNull String otpCode) {
        verifyOtpCode(verificationId, otpCode, OtpActivity.FLOW_REGISTER, "");
    }

    public void signInWithPhoneCredential(@NonNull PhoneAuthCredential credential) {
        signInWithPhoneCredential(credential, OtpActivity.FLOW_REGISTER, "");
    }

    public void signInWithPhoneCredential(@NonNull PhoneAuthCredential credential,
                                          @NonNull String flowMode,
                                          @NonNull String normalizedPhone) {
        isLoading.setValue(true);
        errorMessage.setValue(null);

        authRepo.signInWithCredential(credential, new AuthRepo.AuthCallback() {
            @Override
            public void onSuccess(FirebaseUser user) {
                boolean hasPassword = authRepo.currentUserHasPasswordProvider();
                String phone = (user.getPhoneNumber() != null && !user.getPhoneNumber().isEmpty())
                        ? user.getPhoneNumber()
                        : normalizedPhone;

                userRepo.getOrMigrateUserForAuth(user.getUid(), phone, new UserRepo.UserCallback() {
                    @Override
                    public void onResult(User existingUser) {
                        boolean hasProfile = existingUser != null
                                && existingUser.getDisplayName() != null
                                && !existingUser.getDisplayName().trim().isEmpty();
                        boolean accountAlreadyExists = hasPassword || hasProfile;

                        if (OtpActivity.FLOW_REGISTER.equals(flowMode) && accountAlreadyExists) {
                            // SĐT đã có tài khoản -> đăng xuất ngay, KHÔNG cho đăng ký đè / nhảy vào acc cũ
                            authRepo.signOut();
                            isLoading.postValue(false);
                            phoneAlreadyRegistered.postValue(true);
                            return;
                        }

                        if (OtpActivity.FLOW_FORGOT_PASSWORD.equals(flowMode) && !accountAlreadyExists) {
                            // Quên mật khẩu nhưng SĐT chưa từng đăng ký
                            authRepo.signOut();
                            isLoading.postValue(false);
                            phoneNotRegistered.postValue(true);
                            return;
                        }

                        isLoading.postValue(false);
                        otpVerifiedUser.postValue(user);
                    }

                    @Override
                    public void onError(String message) {
                        if (OtpActivity.FLOW_REGISTER.equals(flowMode) && hasPassword) {
                            authRepo.signOut();
                            isLoading.postValue(false);
                            phoneAlreadyRegistered.postValue(true);
                            return;
                        }
                        isLoading.postValue(false);
                        otpVerifiedUser.postValue(user);
                    }
                });
            }

            @Override
            public void onError(String message) {
                isLoading.postValue(false);
                errorMessage.postValue(message);
            }
        });
    }

    // Quên mật khẩu: kiểm tra không cho đặt lại đúng mật khẩu cũ trước khi cập nhật
    public void resetPasswordAfterOtp(@NonNull String normalizedPhone, @NonNull String newPassword) {
        isLoading.setValue(true);
        errorMessage.setValue(null);
        passwordSameAsOld.setValue(false);

        if (!authRepo.currentUserHasPasswordProvider()) {
            setOrUpdatePassword(normalizedPhone, newPassword);
            return;
        }

        authRepo.reauthenticateWithPhonePassword(normalizedPhone, newPassword, new AuthRepo.CompleteCallback() {
            @Override
            public void onSuccess() {
                // Xác thực thành công bằng mật khẩu vừa nhập => trùng mật khẩu cũ -> chặn lại
                isLoading.postValue(false);
                passwordSameAsOld.postValue(true);
            }

            @Override
            public void onError(String message) {
                // Không trùng mật khẩu cũ -> tiến hành đặt mật khẩu mới
                setOrUpdatePassword(normalizedPhone, newPassword);
            }
        });
    }

    // Đổi mật khẩu từ Cài đặt: cập nhật mật khẩu mới rồi báo thành công để đăng xuất bắt buộc đăng nhập lại
    public void changePasswordInSettings(@NonNull String normalizedPhone, @NonNull String newPassword) {
        isLoading.setValue(true);
        errorMessage.setValue(null);
        passwordUpdated.setValue(false);

        authRepo.setOrUpdatePassword(normalizedPhone, newPassword, new AuthRepo.CompleteCallback() {
            @Override
            public void onSuccess() {
                isLoading.postValue(false);
                passwordUpdated.postValue(true);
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
                    UserRepo.cacheShowOnlineStatus(com.cocotalk.application.CocoTalkApp.getInstance(), uid, user.isShowOnlineStatus());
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
