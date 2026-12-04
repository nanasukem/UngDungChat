package com.cocotalk.application.ui.auth;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.cocotalk.application.R;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.databinding.ActivitySetPasswordBinding;
import com.cocotalk.application.ui.main.MainActivity;
import com.cocotalk.application.utils.LocaleHelper;
import com.cocotalk.application.utils.PhoneUtils;
import com.google.firebase.auth.FirebaseUser;

public class SetPasswordActivity extends AppCompatActivity {

    public static final String EXTRA_PHONE = "extra_phone";
    public static final String EXTRA_FLOW_MODE = "extra_flow_mode";

    private ActivitySetPasswordBinding binding;
    private AuthViewModel viewModel;
    private String normalizedPhone;
    private String flowMode;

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

        viewModel = new ViewModelProvider(this).get(AuthViewModel.class);

        setupUiForMode();
        setupListeners();
        observeViewModel();
    }

    private void setupUiForMode() {
        boolean isForgot = OtpActivity.FLOW_FORGOT_PASSWORD.equals(flowMode);
        binding.toolbar.setTitle(isForgot
                ? R.string.set_password_title_reset
                : R.string.set_password_title_register);
        binding.tvBanner.setText(isForgot
                ? R.string.set_password_banner_reset
                : R.string.set_password_banner_register);
        binding.tvTitle.setText(isForgot
                ? R.string.set_password_title_reset
                : R.string.set_password_title_register);
        binding.tvSubtitle.setText(isForgot
                ? R.string.set_password_subtitle_reset
                : R.string.set_password_subtitle_register);
        binding.btnSavePassword.setText(isForgot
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

        viewModel.setOrUpdatePassword(normalizedPhone, password);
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

        viewModel.getHasExistingProfile().observe(this, hasProfile -> {
            if (hasProfile == null) return;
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
