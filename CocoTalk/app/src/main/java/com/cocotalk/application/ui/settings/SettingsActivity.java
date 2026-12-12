package com.cocotalk.application.ui.settings;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.cocotalk.application.R;
import com.cocotalk.application.ZegoCallManager;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.data.repository.UserRepo;
import com.cocotalk.application.databinding.ActivitySettingsBinding;
import com.cocotalk.application.ui.auth.LoginActivity;
import com.cocotalk.application.ui.auth.OtpActivity;
import com.cocotalk.application.ui.auth.SetPasswordActivity;
import com.cocotalk.application.ui.profile.EditProfileActivity;
import com.cocotalk.application.utils.AppLockHelper;
import com.cocotalk.application.utils.LocaleHelper;
import com.cocotalk.application.utils.PhoneUtils;
import com.cocotalk.application.utils.ThemeHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseUser;

/**
 * Màn hình Cài đặt ứng dụng (Người 1 – Tuần 4):
 * Quản lý Tài khoản & Bảo mật, Đa ngôn ngữ (Việt/Anh/Theo hệ thống), Thông báo, Giới thiệu và Đăng xuất.
 */
public class SettingsActivity extends AppCompatActivity {

    public static final int RESULT_LANGUAGE_CHANGED = 1001;
    private static final String STATE_LANGUAGE_CHANGED = "state_language_changed";

    private ActivitySettingsBinding binding;
    private AuthRepo authRepo;
    private UserRepo userRepo;
    private boolean languageChanged = false;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivitySettingsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        authRepo = new AuthRepo();
        userRepo = new UserRepo();

        if (savedInstanceState != null) {
            languageChanged = savedInstanceState.getBoolean(STATE_LANGUAGE_CHANGED, false);
            if (languageChanged) {
                setResult(RESULT_LANGUAGE_CHANGED);
            }
        }

        setupUi();
        setupListeners();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateNotificationStatus();
        updateLanguageLabel();
        updateThemeLabel();
        updateAppLockStatus();
    }

    private void setupUi() {
        binding.tvAppVersion.setText("v" + getAppVersionName());
        updateLanguageLabel();
        updateThemeLabel();
        updateNotificationStatus();
        updateAppLockStatus();
    }

    private void setupListeners() {
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        binding.rowEditProfile.setOnClickListener(v ->
                startActivity(new Intent(this, EditProfileActivity.class)));

        binding.rowChangePassword.setOnClickListener(v -> openChangePassword());

        binding.rowAppLock.setOnClickListener(v -> handleAppLockClick());

        binding.rowBlockedUsers.setOnClickListener(v ->
                startActivity(new Intent(this, BlockedUsersActivity.class)));

        binding.rowDeleteAccount.setOnClickListener(v -> confirmDeleteAccount());

        binding.rowLanguage.setOnClickListener(v -> showLanguagePicker());

        binding.rowTheme.setOnClickListener(v -> showThemePicker());

        binding.rowNotifications.setOnClickListener(v -> openSystemNotificationSettings());

        binding.rowAbout.setOnClickListener(v -> showAboutDialog());

        binding.btnLogout.setOnClickListener(v -> confirmLogout());
    }

    private void updateAppLockStatus() {
        boolean enabled = AppLockHelper.isPinEnabled(this);
        binding.tvAppLockStatus.setText(enabled
                ? R.string.settings_notifications_enabled
                : R.string.settings_notifications_disabled);
        binding.tvAppLockStatus.setTextColor(ContextCompat.getColor(
                this,
                enabled ? R.color.status_online_text : R.color.md_on_surface_variant
        ));
    }

    private void handleAppLockClick() {
        if (!AppLockHelper.isPinEnabled(this)) {
            PinLockActivity.start(this, PinLockActivity.MODE_SETUP);
            return;
        }
        String[] options = {
                getString(R.string.pin_change_title),
                getString(R.string.pin_disable_title)
        };
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_app_lock)
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        PinLockActivity.start(this, PinLockActivity.MODE_CHANGE);
                    } else {
                        PinLockActivity.start(this, PinLockActivity.MODE_DISABLE);
                    }
                })
                .show();
    }

    private void updateThemeLabel() {
        String current = ThemeHelper.getTheme(this);
        if (ThemeHelper.THEME_LIGHT.equals(current)) {
            binding.tvThemeValue.setText(R.string.theme_light);
        } else if (ThemeHelper.THEME_DARK.equals(current)) {
            binding.tvThemeValue.setText(R.string.theme_dark);
        } else {
            binding.tvThemeValue.setText(R.string.theme_system);
        }
    }

    private void showThemePicker() {
        String[] labels = {
                getString(R.string.theme_system),
                getString(R.string.theme_light),
                getString(R.string.theme_dark)
        };
        String[] modes = {
                ThemeHelper.THEME_SYSTEM,
                ThemeHelper.THEME_LIGHT,
                ThemeHelper.THEME_DARK
        };
        String current = ThemeHelper.getTheme(this);
        int checked = 0;
        for (int i = 0; i < modes.length; i++) {
            if (modes[i].equals(current)) {
                checked = i;
            }
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_theme)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    String chosen = modes[which];
                    if (!chosen.equals(current)) {
                        ThemeHelper.setTheme(this, chosen);
                        updateThemeLabel();
                    }
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    private void updateLanguageLabel() {
        String current = LocaleHelper.getLanguage(this);
        if (LocaleHelper.LANG_VI.equals(current)) {
            binding.tvLanguageValue.setText("Tiếng Việt");
        } else if (LocaleHelper.LANG_EN.equals(current)) {
            binding.tvLanguageValue.setText("English");
        } else {
            binding.tvLanguageValue.setText(R.string.lang_system);
        }
    }

    private void updateNotificationStatus() {
        boolean enabled = NotificationManagerCompat.from(this).areNotificationsEnabled();
        binding.tvNotificationStatus.setText(enabled
                ? R.string.settings_notifications_enabled
                : R.string.settings_notifications_disabled);
        binding.tvNotificationStatus.setTextColor(ContextCompat.getColor(
                this,
                enabled ? R.color.status_online_text : R.color.md_error
        ));
    }

    private void showLanguagePicker() {
        String[] languages = {getString(R.string.lang_system), "Tiếng Việt", "English"};
        String[] codes = {LocaleHelper.LANG_SYSTEM, LocaleHelper.LANG_VI, LocaleHelper.LANG_EN};
        String current = LocaleHelper.getLanguage(this);
        int checked = 0;
        for (int i = 0; i < codes.length; i++) {
            if (codes[i].equals(current)) {
                checked = i;
            }
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.profile_language_label)
                .setSingleChoiceItems(languages, checked, (dialog, which) -> {
                    dialog.dismiss();
                    String chosen = codes[which];
                    if (!chosen.equals(current)) {
                        LocaleHelper.changeLanguage(this, chosen);

                        // Đồng bộ trường language lên Firestore users/{uid}
                        String uid = authRepo.getCurrentUid();
                        if (uid != null) {
                            userRepo.updateLanguage(uid, LocaleHelper.getResolvedLanguage(this));
                        }

                        languageChanged = true;
                        setResult(RESULT_LANGUAGE_CHANGED);
                        Toast.makeText(this, R.string.msg_language_updated, Toast.LENGTH_SHORT).show();
                        recreate();
                    }
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    private void openChangePassword() {
        FirebaseUser currentUser = authRepo.getCurrentUser();
        if (currentUser == null) {
            Toast.makeText(this, R.string.msg_not_logged_in, Toast.LENGTH_SHORT).show();
            return;
        }
        String phone = currentUser.getPhoneNumber() != null
                ? PhoneUtils.normalizePhone(currentUser.getPhoneNumber())
                : "";

        if (!authRepo.currentUserHasPasswordProvider()) {
            launchSetPasswordActivity(phone, null);
            return;
        }

        // Bắt buộc xác thực mật khẩu hiện tại trước khi cho phép đặt mật khẩu mới
        EditText input = new EditText(this);
        input.setHint(R.string.change_password_old_hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setSingleLine(true);

        int padH = (int) (20 * getResources().getDisplayMetrics().density);
        int padV = (int) (8 * getResources().getDisplayMetrics().density);
        FrameLayout container = new FrameLayout(this);
        container.setPadding(padH, padV, padH, padV);
        container.addView(input);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.change_password_reauth_title)
                .setMessage(R.string.change_password_reauth_msg)
                .setView(container)
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.action_continue, (dialog, which) -> {
                    String oldPassword = input.getText() != null ? input.getText().toString() : "";
                    if (oldPassword.length() < 6) {
                        Toast.makeText(this, R.string.error_password_too_short, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    binding.rowChangePassword.setEnabled(false);
                    authRepo.reauthenticateWithPhonePassword(phone, oldPassword, new AuthRepo.CompleteCallback() {
                        @Override
                        public void onSuccess() {
                            binding.rowChangePassword.setEnabled(true);
                            launchSetPasswordActivity(phone, oldPassword);
                        }

                        @Override
                        public void onError(String message) {
                            binding.rowChangePassword.setEnabled(true);
                            Toast.makeText(SettingsActivity.this,
                                    R.string.error_current_password_wrong, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .show();
    }

    private void launchSetPasswordActivity(@NonNull String phone, @Nullable String oldPassword) {
        Intent intent = new Intent(this, SetPasswordActivity.class);
        intent.putExtra(SetPasswordActivity.EXTRA_FLOW_MODE, SetPasswordActivity.FLOW_CHANGE_PASSWORD);
        if (!phone.isEmpty()) {
            intent.putExtra(SetPasswordActivity.EXTRA_PHONE, phone);
        }
        if (oldPassword != null && !oldPassword.isEmpty()) {
            intent.putExtra(SetPasswordActivity.EXTRA_OLD_PASSWORD, oldPassword);
        }
        startActivity(intent);
    }

    private void openSystemNotificationSettings() {
        Intent intent = new Intent();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            intent.setAction(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        } else {
            intent.setAction("android.settings.APP_NOTIFICATION_SETTINGS");
            intent.putExtra("app_package", getPackageName());
            intent.putExtra("app_uid", getApplicationInfo().uid);
        }
        try {
            startActivity(intent);
        } catch (Exception ignored) {
            // Bỏ qua nếu thiết bị không có màn hình cài đặt thông báo chuẩn
        }
    }

    private void showAboutDialog() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_about_app)
                .setMessage(getString(R.string.settings_about_dialog_msg, getAppVersionName()))
                .setPositiveButton(R.string.action_ok, null)
                .show();
    }

    private void confirmDeleteAccount() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.delete_account_confirm_title)
                .setMessage(R.string.delete_account_confirm_msg)
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.settings_delete_account, (dialog, which) ->
                        promptReauthPasswordForDelete())
                .show();
    }

    private void executeDeleteAccount() {
        FirebaseUser currentUser = authRepo.getCurrentUser();
        if (currentUser == null) {
            Toast.makeText(this, R.string.msg_not_logged_in, Toast.LENGTH_SHORT).show();
            return;
        }
        String uid = currentUser.getUid();
        binding.rowDeleteAccount.setEnabled(false);

        // Chỉ sau khi xác thực lại mật khẩu thành công mới xóa dữ liệu Firestore & Firebase Auth
        userRepo.deleteUserData(uid, new UserRepo.CompleteCallback() {
            @Override
            public void onSuccess() {
                deleteFirebaseAuthUser();
            }

            @Override
            public void onError(String message) {
                deleteFirebaseAuthUser();
            }
        });
    }

    private void deleteFirebaseAuthUser() {
        authRepo.deleteCurrentAccount(new AuthRepo.DeleteAccountCallback() {
            @Override
            public void onSuccess() {
                AppLockHelper.disablePin(SettingsActivity.this);
                ZegoCallManager.logout();
                authRepo.signOut();
                Toast.makeText(SettingsActivity.this, R.string.msg_account_deleted, Toast.LENGTH_SHORT).show();
                Intent intent = new Intent(SettingsActivity.this, LoginActivity.class);
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                finish();
            }

            @Override
            public void onRequiresRecentLogin() {
                binding.rowDeleteAccount.setEnabled(true);
                promptReauthPasswordForDelete();
            }

            @Override
            public void onError(String message) {
                binding.rowDeleteAccount.setEnabled(true);
                Toast.makeText(SettingsActivity.this,
                        message != null ? message : getString(R.string.error_delete_account_failed),
                        Toast.LENGTH_LONG).show();
            }
        });
    }

    private void promptReauthPasswordForDelete() {
        FirebaseUser currentUser = authRepo.getCurrentUser();
        if (currentUser == null) {
            Toast.makeText(this, R.string.msg_not_logged_in, Toast.LENGTH_SHORT).show();
            return;
        }
        String phone = currentUser.getPhoneNumber() != null
                ? PhoneUtils.normalizePhone(currentUser.getPhoneNumber())
                : "";
        if (phone.isEmpty() || !authRepo.currentUserHasPasswordProvider()) {
            // Tài khoản chưa liên kết mật khẩu (chỉ OTP cũ) -> xóa trực tiếp sau xác nhận
            executeDeleteAccount();
            return;
        }

        EditText input = new EditText(this);
        input.setHint(R.string.auth_hint_password);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setSingleLine(true);

        int padH = (int) (20 * getResources().getDisplayMetrics().density);
        int padV = (int) (8 * getResources().getDisplayMetrics().density);
        FrameLayout container = new FrameLayout(this);
        container.setPadding(padH, padV, padH, padV);
        container.addView(input);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.delete_account_reauth_title)
                .setMessage(R.string.delete_account_reauth_msg)
                .setView(container)
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.settings_delete_account, (dialog, which) -> {
                    String password = input.getText() != null ? input.getText().toString() : "";
                    if (password.length() < 6) {
                        Toast.makeText(this, R.string.error_password_too_short, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    binding.rowDeleteAccount.setEnabled(false);
                    authRepo.reauthenticateWithPhonePassword(phone, password, new AuthRepo.CompleteCallback() {
                        @Override
                        public void onSuccess() {
                            executeDeleteAccount();
                        }

                        @Override
                        public void onError(String message) {
                            binding.rowDeleteAccount.setEnabled(true);
                            Toast.makeText(SettingsActivity.this,
                                    R.string.error_login_wrong_credentials, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .show();
    }

    private void confirmLogout() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.profile_logout_confirm_title)
                .setMessage(R.string.profile_logout_confirm_msg)
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.profile_btn_logout, (dialog, which) -> performLogout())
                .show();
    }

    private void performLogout() {
        String uid = authRepo.getCurrentUid();
        if (uid != null) {
            userRepo.updateOnlineStatus(uid, false);
        }

        ZegoCallManager.logout();
        authRepo.signOut();

        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private String getAppVersionName() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return info.versionName != null ? info.versionName : "1.0";
        } catch (Exception e) {
            return "1.0";
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_LANGUAGE_CHANGED, languageChanged);
    }
}
