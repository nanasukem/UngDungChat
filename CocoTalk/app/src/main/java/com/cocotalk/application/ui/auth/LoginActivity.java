package com.cocotalk.application.ui.auth;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.cocotalk.application.R;
import com.cocotalk.application.databinding.ActivityLoginBinding;
import com.cocotalk.application.ui.main.MainActivity;
import com.cocotalk.application.utils.LocaleHelper;
import com.cocotalk.application.utils.PhoneUtils;

public class LoginActivity extends AppCompatActivity {

    public static final String EXTRA_INITIAL_MODE = "extra_initial_mode";
    public static final String EXTRA_PREFILL_PHONE = "extra_prefill_phone";

    private static final int MODE_WELCOME = 0;
    public static final int MODE_LOGIN = 1;
    public static final int MODE_REGISTER = 2;
    private static final int MODE_FORGOT_PASSWORD = 3;

    private static final String STATE_MODE = "state_auth_mode";
    private static final String STATE_PHONE = "state_normalized_phone";

    private ActivityLoginBinding binding;
    private AuthViewModel viewModel;
    private String currentNormalizedPhone = "";
    private int currentMode = MODE_WELCOME;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityLoginBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        viewModel = new ViewModelProvider(this).get(AuthViewModel.class);

        setupListeners();
        setupBackNavigation();
        observeViewModel();

        if (savedInstanceState != null) {
            currentMode = savedInstanceState.getInt(STATE_MODE, MODE_WELCOME);
            currentNormalizedPhone = savedInstanceState.getString(STATE_PHONE, "");
            if (currentMode != MODE_WELCOME) {
                showInputStep(currentMode, false);
            }
        } else {
            int initialMode = getIntent().getIntExtra(EXTRA_INITIAL_MODE, MODE_WELCOME);
            String prefillPhone = getIntent().getStringExtra(EXTRA_PREFILL_PHONE);
            if (initialMode != MODE_WELCOME) {
                showInputStep(initialMode, false);
                if (prefillPhone != null && !prefillPhone.isEmpty()) {
                    binding.edtPhone.setText(PhoneUtils.formatDisplayPhone(prefillPhone));
                }
            }
        }
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        // Khi quay lại từ OtpActivity (bấm "Đổi số điện thoại khác"), hủy mọi trạng thái chờ OTP cũ
        if (viewModel != null) {
            viewModel.cancelPendingOtp();
        }
    }

    private void setupListeners() {
        binding.btnLanguage.setOnClickListener(v -> showLanguagePicker());

        // Bấm "Đăng nhập" → nhập SĐT + mật khẩu
        binding.btnWelcomeLogin.setOnClickListener(v -> showInputStep(MODE_LOGIN, true));

        // Bấm "Tạo tài khoản mới" → nhập SĐT → gửi OTP → đặt mật khẩu
        binding.btnWelcomeRegister.setOnClickListener(v -> showInputStep(MODE_REGISTER, true));

        // Bấm "Quên mật khẩu?" → nhập SĐT → gửi OTP → tạo mật khẩu mới
        binding.btnForgotPassword.setOnClickListener(v -> showInputStep(MODE_FORGOT_PASSWORD, true));

        binding.toolbarPhone.setNavigationOnClickListener(v -> navigateBackFromInputStep());

        binding.btnSendOtp.setOnClickListener(v -> handlePrimaryAction());

        binding.edtPhone.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                handlePrimaryAction();
                return true;
            }
            return false;
        });

        binding.edtPassword.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                handlePrimaryAction();
                return true;
            }
            return false;
        });
    }

    private void setupBackNavigation() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (currentMode != MODE_WELCOME) {
                    navigateBackFromInputStep();
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });
    }

    private void navigateBackFromInputStep() {
        viewModel.cancelPendingOtp();
        if (currentMode == MODE_FORGOT_PASSWORD) {
            showInputStep(MODE_LOGIN, false);
        } else {
            showWelcomeStep();
        }
    }

    private void showInputStep(int mode, boolean focusInput) {
        currentMode = mode;
        binding.tilPhone.setError(null);
        binding.tilPassword.setError(null);

        binding.layoutWelcome.setVisibility(View.GONE);
        binding.layoutPhoneStep.setVisibility(View.VISIBLE);

        boolean isLogin = (mode == MODE_LOGIN);
        boolean isForgot = (mode == MODE_FORGOT_PASSWORD);

        binding.tilPassword.setVisibility(isLogin ? View.VISIBLE : View.GONE);
        binding.btnForgotPassword.setVisibility(isLogin ? View.VISIBLE : View.GONE);
        binding.edtPhone.setImeOptions(isLogin ? EditorInfo.IME_ACTION_NEXT : EditorInfo.IME_ACTION_DONE);

        if (isLogin) {
            binding.toolbarPhone.setTitle(R.string.login_toolbar_title);
            binding.tvTopBanner.setText(R.string.login_password_banner_text);
            binding.tvTitle.setText(R.string.login_password_title);
            binding.tvSubtitle.setText(R.string.login_password_subtitle);
            binding.btnSendOtp.setText(R.string.welcome_btn_login);
        } else if (isForgot) {
            binding.toolbarPhone.setTitle(R.string.forgot_password_toolbar_title);
            binding.tvTopBanner.setText(R.string.forgot_password_banner_text);
            binding.tvTitle.setText(R.string.forgot_password_title);
            binding.tvSubtitle.setText(R.string.forgot_password_subtitle);
            binding.btnSendOtp.setText(R.string.forgot_password_btn_send_otp);
        } else {
            binding.toolbarPhone.setTitle(R.string.register_toolbar_title);
            binding.tvTopBanner.setText(R.string.register_banner_text);
            binding.tvTitle.setText(R.string.login_title);
            binding.tvSubtitle.setText(R.string.login_subtitle);
            binding.btnSendOtp.setText(R.string.login_btn_send_otp);
        }

        if (focusInput) {
            binding.edtPhone.requestFocus();
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(binding.edtPhone, InputMethodManager.SHOW_IMPLICIT);
            }
        }
    }

    private void showWelcomeStep() {
        currentMode = MODE_WELCOME;
        binding.tilPhone.setError(null);
        binding.tilPassword.setError(null);
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && getCurrentFocus() != null) {
            imm.hideSoftInputFromWindow(getCurrentFocus().getWindowToken(), 0);
        }
        binding.layoutPhoneStep.setVisibility(View.GONE);
        binding.layoutWelcome.setVisibility(View.VISIBLE);
    }

    private void showLanguagePicker() {
        String[] languages = {getString(R.string.lang_system), "Tiếng Việt", "English"};
        String[] codes = {LocaleHelper.LANG_SYSTEM, LocaleHelper.LANG_VI, LocaleHelper.LANG_EN};
        String currentLang = LocaleHelper.getLanguage(this);
        int checked = 0;
        for (int i = 0; i < codes.length; i++) {
            if (codes[i].equals(currentLang)) checked = i;
        }

        new AlertDialog.Builder(this)
                .setTitle(R.string.profile_language_label)
                .setSingleChoiceItems(languages, checked, (dialog, which) -> {
                    dialog.dismiss();
                    if (!codes[which].equals(currentLang)) {
                        LocaleHelper.changeLanguage(this, codes[which]);
                        recreate();
                    }
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    private void handlePrimaryAction() {
        String rawPhone = binding.edtPhone.getText() != null
                ? binding.edtPhone.getText().toString().trim()
                : "";

        if (!PhoneUtils.isValidPhone(rawPhone)) {
            binding.tilPhone.setError(getString(R.string.error_invalid_phone));
            return;
        }
        binding.tilPhone.setError(null);

        currentNormalizedPhone = PhoneUtils.normalizePhone(rawPhone);

        if (currentMode == MODE_LOGIN) {
            String password = binding.edtPassword.getText() != null
                    ? binding.edtPassword.getText().toString()
                    : "";
            if (password.length() < 6) {
                binding.tilPassword.setError(getString(R.string.error_password_too_short));
                return;
            }
            binding.tilPassword.setError(null);
            viewModel.loginWithPassword(currentNormalizedPhone, password);
        } else if (currentMode == MODE_REGISTER) {
            // Kiểm tra SĐT đã đăng ký trước khi gửi OTP
            viewModel.sendOtpForRegister(currentNormalizedPhone, this);
        } else {
            // MODE_FORGOT_PASSWORD → kiểm tra SĐT đã đăng ký trước khi gửi OTP
            viewModel.sendOtpForForgotPassword(currentNormalizedPhone, this);
        }
    }

    private String currentFlowModeExtra() {
        return currentMode == MODE_FORGOT_PASSWORD
                ? OtpActivity.FLOW_FORGOT_PASSWORD
                : OtpActivity.FLOW_REGISTER;
    }

    private void observeViewModel() {
        viewModel.getIsLoading().observe(this, loading -> {
            boolean isBusy = Boolean.TRUE.equals(loading);
            binding.progressBar.setVisibility(isBusy ? View.VISIBLE : View.GONE);
            binding.btnSendOtp.setEnabled(!isBusy);
            binding.edtPhone.setEnabled(!isBusy);
            binding.edtPassword.setEnabled(!isBusy);
            binding.btnForgotPassword.setEnabled(!isBusy);
        });

        viewModel.getLoginPasswordFailed().observe(this, failed -> {
            if (Boolean.TRUE.equals(failed)) {
                binding.tilPassword.setError(getString(R.string.error_login_wrong_credentials));
                viewModel.clearLoginPasswordFailed();
            }
        });

        viewModel.getPhoneAlreadyRegistered().observe(this, already -> {
            if (Boolean.TRUE.equals(already)) {
                viewModel.clearPhoneAlreadyRegistered();
                showPhoneAlreadyRegisteredDialog();
            }
        });

        viewModel.getPhoneNotRegistered().observe(this, notRegistered -> {
            if (Boolean.TRUE.equals(notRegistered)) {
                viewModel.clearPhoneNotRegistered();
                binding.tilPhone.setError(getString(R.string.error_phone_not_registered));
            }
        });

        viewModel.getErrorMessage().observe(this, error -> {
            if (error != null && !error.isEmpty()) {
                Toast.makeText(this, error, Toast.LENGTH_LONG).show();
                viewModel.clearError();
            }
        });

        viewModel.getVerificationIdLive().observe(this, verificationId -> {
            if (verificationId != null && !verificationId.isEmpty()) {
                viewModel.clearVerificationId();
                Intent intent = new Intent(this, OtpActivity.class);
                intent.putExtra(OtpActivity.EXTRA_PHONE, currentNormalizedPhone);
                intent.putExtra(OtpActivity.EXTRA_VERIFICATION_ID, verificationId);
                intent.putExtra(OtpActivity.EXTRA_FLOW_MODE, currentFlowModeExtra());
                startActivity(intent);
            }
        });

        // Trường hợp Firebase tự động xác thực OTP ngay trên máy
        viewModel.getOtpVerifiedUser().observe(this, user -> {
            if (user == null) return;
            viewModel.clearOtpVerifiedUser();
            Intent intent = new Intent(this, SetPasswordActivity.class);
            intent.putExtra(SetPasswordActivity.EXTRA_PHONE, currentNormalizedPhone);
            intent.putExtra(SetPasswordActivity.EXTRA_FLOW_MODE, currentFlowModeExtra());
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        });

        // Sau khi đăng nhập bằng SĐT + Mật khẩu thành công
        viewModel.getHasExistingProfile().observe(this, hasProfile -> {
            if (hasProfile == null) return;
            Intent intent = new Intent(this, hasProfile ? MainActivity.class : CreateProfileActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        });
    }

    private void showPhoneAlreadyRegisteredDialog() {
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.register_phone_exists_title)
                .setMessage(R.string.register_phone_exists_msg)
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.register_switch_to_login, (dialog, which) -> {
                    showInputStep(MODE_LOGIN, false);
                    if (!currentNormalizedPhone.isEmpty()) {
                        binding.edtPhone.setText(PhoneUtils.formatDisplayPhone(currentNormalizedPhone));
                    }
                    binding.edtPassword.requestFocus();
                })
                .show();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_MODE, currentMode);
        outState.putString(STATE_PHONE, currentNormalizedPhone);
    }
}
