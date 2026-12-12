package com.cocotalk.application.ui.auth;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.cocotalk.application.R;
import com.cocotalk.application.ZegoCallManager;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.data.repository.UserRepo;
import com.cocotalk.application.databinding.ActivitySetPasswordBinding;
import com.cocotalk.application.ui.main.MainActivity;
import com.cocotalk.application.utils.Constants;
import com.cocotalk.application.utils.LocaleHelper;
import com.cocotalk.application.utils.PhoneUtils;
import com.google.firebase.auth.FirebaseUser;

public class SetPasswordActivity extends AppCompatActivity {

    public static final String EXTRA_PHONE = "extra_phone";
    public static final String EXTRA_FLOW_MODE = "extra_flow_mode";
    public static final String EXTRA_OLD_PASSWORD = "extra_old_password";
    public static final String FLOW_CHANGE_PASSWORD = "change_password";
    public static final String PREF_PENDING_PASSWORD_RESET = "pending_password_reset";

    public static void setPendingPasswordReset(Context context, boolean pending) {
        if (context == null) return;
        context.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(PREF_PENDING_PASSWORD_RESET, pending)
                .apply();
    }

    public static boolean isPendingPasswordReset(Context context) {
        if (context == null) return false;
        return context.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE)
                .getBoolean(PREF_PENDING_PASSWORD_RESET, false);
    }

    private ActivitySetPasswordBinding binding;
    private AuthViewModel viewModel;
    private String normalizedPhone;
    private String flowMode;
    private String oldPassword;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivitySetPasswordBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        normalizedPhone = getIntent().getStringExtra(EXTRA_PHONE);
        flowMode = getIntent().getStringExtra(EXTRA_FLOW_MODE);
        oldPassword = getIntent().getStringExtra(EXTRA_OLD_PASSWORD);
        if (flowMode == null) {
            flowMode = OtpActivity.FLOW_REGISTER;
        }

        if (normalizedPhone == null || normalizedPhone.isEmpty()) {
            FirebaseUser user = new AuthRepo().getCurrentUser();
            if (user != null && user.getPhoneNumber() != null) {
                normalizedPhone = PhoneUtils.normalizePhone(user.getPhoneNumber());
            } else {
                normalizedPhone = "";
            }
        }

        if (OtpActivity.FLOW_FORGOT_PASSWORD.equals(flowMode)) {
            // Đánh dấu đang trong luồng Quên mật khẩu: nếu người dùng thoát/tắt app giữa chừng
            // thì khi mở lại sẽ tự đăng xuất phiên OTP tạm và quay về trang Đăng nhập.
            setPendingPasswordReset(this, true);
        }

        viewModel = new ViewModelProvider(this).get(AuthViewModel.class);

        setupUiForMode();
        setupListeners();
        setupBackNavigation();
        observeViewModel();
    }

    private void setupBackNavigation() {
        binding.toolbar.setNavigationOnClickListener(v -> handleExit());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleExit();
            }
        });
    }

    private void handleExit() {
        if (FLOW_CHANGE_PASSWORD.equals(flowMode)) {
            finish();
            return;
        }
        // Thoát giữa chừng khi đang Quên mật khẩu hoặc Đăng ký -> hủy phiên OTP tạm, quay về Đăng nhập
        setPendingPasswordReset(this, false);
        new AuthRepo().signOut();
        Intent intent = new Intent(this, LoginActivity.class);
        intent.putExtra(LoginActivity.EXTRA_INITIAL_MODE, LoginActivity.MODE_LOGIN);
        if (normalizedPhone != null && !normalizedPhone.isEmpty()) {
            intent.putExtra(LoginActivity.EXTRA_PREFILL_PHONE, normalizedPhone);
        }
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void setupUiForMode() {
        boolean isResetOrChange = OtpActivity.FLOW_FORGOT_PASSWORD.equals(flowMode)
                || FLOW_CHANGE_PASSWORD.equals(flowMode);
        binding.toolbar.setTitle(isResetOrChange
                ? R.string.set_password_title_reset
                : R.string.set_password_title_register);
        binding.tvBanner.setText(isResetOrChange
                ? R.string.set_password_banner_reset
                : R.string.set_password_banner_register);
        binding.tvTitle.setText(isResetOrChange
                ? R.string.set_password_title_reset
                : R.string.set_password_title_register);
        binding.tvSubtitle.setText(isResetOrChange
                ? R.string.set_password_subtitle_reset
                : R.string.set_password_subtitle_register);
        binding.btnSavePassword.setText(isResetOrChange
                ? R.string.set_password_btn_reset
                : R.string.set_password_btn_continue);

        if (!normalizedPhone.isEmpty()) {
            binding.tvVerifiedPhone.setText(PhoneUtils.formatDisplayPhone(normalizedPhone));
        } else {
            binding.tvVerifiedPhone.setVisibility(View.GONE);
        }
    }

    private void setupListeners() {
        binding.btnSavePassword.setOnClickListener(v -> triggerSavePassword());

        binding.edtConfirmPassword.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                triggerSavePassword();
                return true;
            }
            return false;
        });
    }

    private void triggerSavePassword() {
        String password = binding.edtPassword.getText() != null
                ? binding.edtPassword.getText().toString()
                : "";
        String confirm = binding.edtConfirmPassword.getText() != null
                ? binding.edtConfirmPassword.getText().toString()
                : "";

        if (password.length() < 6) {
            binding.tilPassword.setError(getString(R.string.error_password_too_short));
            binding.tilConfirmPassword.setError(null);
            return;
        }
        if (FLOW_CHANGE_PASSWORD.equals(flowMode)
                && oldPassword != null
                && !oldPassword.isEmpty()
                && password.equals(oldPassword)) {
            binding.tilPassword.setError(getString(R.string.error_password_same_as_old));
            binding.tilConfirmPassword.setError(null);
            return;
        }
        binding.tilPassword.setError(null);

        if (!password.equals(confirm)) {
            binding.tilConfirmPassword.setError(getString(R.string.error_password_mismatch));
            return;
        }
        binding.tilConfirmPassword.setError(null);

        if (normalizedPhone.isEmpty()) {
            Toast.makeText(this, R.string.error_invalid_phone, Toast.LENGTH_SHORT).show();
            return;
        }

        if (FLOW_CHANGE_PASSWORD.equals(flowMode)) {
            viewModel.changePasswordInSettings(normalizedPhone, password);
        } else if (OtpActivity.FLOW_FORGOT_PASSWORD.equals(flowMode)) {
            viewModel.resetPasswordAfterOtp(normalizedPhone, password);
        } else {
            viewModel.setOrUpdatePassword(normalizedPhone, password);
        }
    }

    private void observeViewModel() {
        viewModel.getIsLoading().observe(this, loading -> {
            boolean busy = Boolean.TRUE.equals(loading);
            binding.progressBar.setVisibility(busy ? View.VISIBLE : View.GONE);
            binding.btnSavePassword.setEnabled(!busy);
            binding.edtPassword.setEnabled(!busy);
            binding.edtConfirmPassword.setEnabled(!busy);
        });

        viewModel.getErrorMessage().observe(this, error -> {
            if (error != null && !error.isEmpty()) {
                Toast.makeText(this, error, Toast.LENGTH_LONG).show();
                viewModel.clearError();
            }
        });

        viewModel.getPasswordSameAsOld().observe(this, same -> {
            if (Boolean.TRUE.equals(same)) {
                binding.tilPassword.setError(getString(R.string.error_password_same_as_old));
                viewModel.clearPasswordSameAsOld();
            }
        });

        viewModel.getPasswordUpdated().observe(this, updated -> {
            if (!Boolean.TRUE.equals(updated) || !FLOW_CHANGE_PASSWORD.equals(flowMode)) return;
            // Đổi mật khẩu trong Cài đặt thành công -> tự đăng xuất, buộc đăng nhập lại bằng mật khẩu mới
            AuthRepo authRepo = new AuthRepo();
            String uid = authRepo.getCurrentUid();
            if (uid != null) {
                new UserRepo().updateOnlineStatus(uid, false);
            }
            ZegoCallManager.logout();
            authRepo.signOut();

            Toast.makeText(this, R.string.msg_password_changed_relogin, Toast.LENGTH_LONG).show();
            Intent intent = new Intent(this, LoginActivity.class);
            intent.putExtra(LoginActivity.EXTRA_INITIAL_MODE, LoginActivity.MODE_LOGIN);
            if (!normalizedPhone.isEmpty()) {
                intent.putExtra(LoginActivity.EXTRA_PREFILL_PHONE, normalizedPhone);
            }
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        });

        viewModel.getHasExistingProfile().observe(this, hasProfile -> {
            if (hasProfile == null) return;
            setPendingPasswordReset(this, false);
            boolean isForgot = OtpActivity.FLOW_FORGOT_PASSWORD.equals(flowMode);
            Toast.makeText(this,
                    isForgot ? R.string.msg_password_reset_success : R.string.msg_password_created,
                    Toast.LENGTH_SHORT).show();

            Intent intent = new Intent(this, hasProfile ? MainActivity.class : CreateProfileActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        });
    }
}
