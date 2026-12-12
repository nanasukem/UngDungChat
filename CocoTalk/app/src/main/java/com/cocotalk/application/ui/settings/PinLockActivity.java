package com.cocotalk.application.ui.settings;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.cocotalk.application.R;
import com.cocotalk.application.ZegoCallManager;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.data.repository.UserRepo;
import com.cocotalk.application.databinding.ActivityPinLockBinding;
import com.cocotalk.application.ui.auth.LoginActivity;
import com.cocotalk.application.utils.AppLockHelper;
import com.cocotalk.application.utils.ChatVisibilityHelper;
import com.cocotalk.application.utils.LocaleHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Màn hình Khóa ứng dụng bằng mã PIN 4 chữ số (Người 1 – Tuần 5, Mức 3).
 * Hỗ trợ 4 chế độ: Mở khóa (UNLOCK), Thiết lập mới (SETUP), Đổi mã PIN (CHANGE), Tắt khóa (DISABLE).
 */
public class PinLockActivity extends AppCompatActivity {

    public static final String EXTRA_MODE = "extra_pin_mode";
    public static final String EXTRA_UID = "extra_pin_uid";
    public static final int MODE_UNLOCK = 0;
    public static final int MODE_SETUP = 1;
    public static final int MODE_CHANGE = 2;
    public static final int MODE_DISABLE = 3;
    public static final int MODE_HIDDEN_SETUP = 4;
    public static final int MODE_HIDDEN_VERIFY = 5;

    private static final int STEP_VERIFY_CURRENT = 0;
    private static final int STEP_ENTER_NEW = 1;
    private static final int STEP_CONFIRM_NEW = 2;

    private ActivityPinLockBinding binding;
    private int mode = MODE_UNLOCK;
    private int step = STEP_VERIFY_CURRENT;
    private String uid;
    private final StringBuilder enteredPin = new StringBuilder();
    private String firstNewPin = "";
    private View[] dots;

    public static void startUnlock(@NonNull Context context) {
        Intent intent = new Intent(context, PinLockActivity.class);
        intent.putExtra(EXTRA_MODE, MODE_UNLOCK);
        intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        context.startActivity(intent);
    }

    public static void start(@NonNull Context context, int mode) {
        Intent intent = new Intent(context, PinLockActivity.class);
        intent.putExtra(EXTRA_MODE, mode);
        context.startActivity(intent);
    }

    @NonNull
    public static Intent createHiddenSetupIntent(@NonNull Context context, @NonNull String uid) {
        Intent intent = new Intent(context, PinLockActivity.class);
        intent.putExtra(EXTRA_MODE, MODE_HIDDEN_SETUP);
        intent.putExtra(EXTRA_UID, uid);
        return intent;
    }

    @NonNull
    public static Intent createHiddenVerifyIntent(@NonNull Context context, @NonNull String uid) {
        Intent intent = new Intent(context, PinLockActivity.class);
        intent.putExtra(EXTRA_MODE, MODE_HIDDEN_VERIFY);
        intent.putExtra(EXTRA_UID, uid);
        return intent;
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityPinLockBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        mode = getIntent().getIntExtra(EXTRA_MODE, MODE_UNLOCK);
        uid = getIntent().getStringExtra(EXTRA_UID);
        if (uid == null || uid.isEmpty()) {
            uid = new AuthRepo().getCurrentUid();
        }
        dots = new View[]{binding.dot1, binding.dot2, binding.dot3, binding.dot4};

        if (mode == MODE_SETUP || mode == MODE_HIDDEN_SETUP) {
            step = STEP_ENTER_NEW;
        } else {
            step = STEP_VERIFY_CURRENT;
        }

        setupUiForMode();
        setupKeypad();
        setupBackNavigation();
    }

    private void setupUiForMode() {
        boolean isUnlock = (mode == MODE_UNLOCK);
        binding.toolbar.setVisibility(isUnlock ? View.GONE : View.VISIBLE);
        binding.btnForgotPin.setVisibility(isUnlock ? View.VISIBLE : View.GONE);

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.btnForgotPin.setOnClickListener(v -> confirmForgotPinLogout());

        updateHeaderTexts();
        updateDots();
    }

    private void setupBackNavigation() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (mode == MODE_UNLOCK) {
                    // Không cho bấm Back để vượt qua màn hình khóa -> thu nhỏ ứng dụng
                    moveTaskToBack(true);
                } else {
                    finish();
                }
            }
        });
    }

    private void setupKeypad() {
        TextView[] digitKeys = {
                binding.key0, binding.key1, binding.key2, binding.key3, binding.key4,
                binding.key5, binding.key6, binding.key7, binding.key8, binding.key9
        };
        for (int i = 0; i < digitKeys.length; i++) {
            final String digit = String.valueOf(i);
            digitKeys[i].setOnClickListener(v -> appendDigit(digit));
        }
        binding.keyClear.setOnClickListener(v -> {
            enteredPin.setLength(0);
            hideError();
            updateDots();
        });
        binding.keyDelete.setOnClickListener(v -> {
            if (enteredPin.length() > 0) {
                enteredPin.deleteCharAt(enteredPin.length() - 1);
                hideError();
                updateDots();
            }
        });
    }

    private void appendDigit(@NonNull String digit) {
        if (enteredPin.length() >= AppLockHelper.PIN_LENGTH) return;
        hideError();
        enteredPin.append(digit);
        updateDots();

        if (enteredPin.length() == AppLockHelper.PIN_LENGTH) {
            String pin = enteredPin.toString();
            binding.layoutPinDots.postDelayed(() -> handleCompletedPin(pin), 120L);
        }
    }

    private void handleCompletedPin(@NonNull String pin) {
        if (isFinishing() || isDestroyed()) return;

        if (mode == MODE_UNLOCK) {
            if (AppLockHelper.verifyPin(this, pin)) {
                AppLockHelper.markUnlocked();
                finish();
            } else {
                showError(R.string.pin_error_wrong);
                resetInput();
            }
            return;
        }

        if (mode == MODE_HIDDEN_VERIFY) {
            if (ChatVisibilityHelper.verifyHiddenPin(this, uid, pin)) {
                setResult(RESULT_OK);
                finish();
            } else {
                showError(R.string.pin_error_wrong);
                resetInput();
            }
            return;
        }

        if (mode == MODE_HIDDEN_SETUP) {
            if (step == STEP_ENTER_NEW) {
                firstNewPin = pin;
                step = STEP_CONFIRM_NEW;
                resetInput();
                updateHeaderTexts();
            } else if (step == STEP_CONFIRM_NEW) {
                if (pin.equals(firstNewPin)) {
                    if (uid != null && !uid.isEmpty()) {
                        ChatVisibilityHelper.setHiddenPin(this, uid, pin);
                    }
                    setResult(RESULT_OK);
                    finish();
                } else {
                    showError(R.string.pin_error_mismatch);
                    firstNewPin = "";
                    step = STEP_ENTER_NEW;
                    resetInput();
                    updateHeaderTexts();
                }
            }
            return;
        }

        if (mode == MODE_DISABLE) {
            if (AppLockHelper.verifyPin(this, pin)) {
                AppLockHelper.disablePin(this);
                Toast.makeText(this, R.string.pin_disabled_msg, Toast.LENGTH_SHORT).show();
                finish();
            } else {
                showError(R.string.pin_error_wrong);
                resetInput();
            }
            return;
        }

        // MODE_SETUP hoặc MODE_CHANGE
        if (step == STEP_VERIFY_CURRENT) {
            if (AppLockHelper.verifyPin(this, pin)) {
                step = STEP_ENTER_NEW;
                resetInput();
                updateHeaderTexts();
            } else {
                showError(R.string.pin_error_wrong);
                resetInput();
            }
        } else if (step == STEP_ENTER_NEW) {
            firstNewPin = pin;
            step = STEP_CONFIRM_NEW;
            resetInput();
            updateHeaderTexts();
        } else if (step == STEP_CONFIRM_NEW) {
            if (pin.equals(firstNewPin)) {
                AppLockHelper.savePin(this, pin);
                Toast.makeText(this,
                        mode == MODE_CHANGE ? R.string.pin_changed_msg : R.string.pin_enabled_msg,
                        Toast.LENGTH_SHORT).show();
                finish();
            } else {
                showError(R.string.pin_error_mismatch);
                firstNewPin = "";
                step = STEP_ENTER_NEW;
                resetInput();
                updateHeaderTexts();
            }
        }
    }

    private void updateHeaderTexts() {
        if (mode == MODE_UNLOCK) {
            binding.tvPinTitle.setText(R.string.pin_unlock_title);
            binding.tvPinSubtitle.setText(R.string.pin_unlock_subtitle);
        } else if (mode == MODE_HIDDEN_VERIFY) {
            binding.toolbar.setTitle(R.string.hidden_pin_verify_title);
            binding.tvPinTitle.setText(R.string.hidden_pin_verify_title);
            binding.tvPinSubtitle.setText(R.string.hidden_pin_verify_msg);
        } else if (mode == MODE_HIDDEN_SETUP) {
            binding.toolbar.setTitle(R.string.hidden_pin_setup_title);
            if (step == STEP_ENTER_NEW) {
                binding.tvPinTitle.setText(R.string.pin_enter_title);
                binding.tvPinSubtitle.setText(R.string.hidden_pin_setup_msg);
            } else {
                binding.tvPinTitle.setText(R.string.pin_confirm_title);
                binding.tvPinSubtitle.setText(R.string.pin_confirm_subtitle);
            }
        } else if (mode == MODE_DISABLE) {
            binding.toolbar.setTitle(R.string.pin_disable_title);
            binding.tvPinTitle.setText(R.string.pin_disable_title);
            binding.tvPinSubtitle.setText(R.string.pin_enter_current_subtitle);
        } else if (mode == MODE_CHANGE) {
            binding.toolbar.setTitle(R.string.pin_change_title);
            if (step == STEP_VERIFY_CURRENT) {
                binding.tvPinTitle.setText(R.string.pin_enter_current_title);
                binding.tvPinSubtitle.setText(R.string.pin_enter_current_subtitle);
            } else if (step == STEP_ENTER_NEW) {
                binding.tvPinTitle.setText(R.string.pin_enter_new_title);
                binding.tvPinSubtitle.setText(R.string.pin_enter_subtitle);
            } else {
                binding.tvPinTitle.setText(R.string.pin_confirm_title);
                binding.tvPinSubtitle.setText(R.string.pin_confirm_subtitle);
            }
        } else {
            // MODE_SETUP
            binding.toolbar.setTitle(R.string.pin_setup_title);
            if (step == STEP_ENTER_NEW) {
                binding.tvPinTitle.setText(R.string.pin_enter_title);
                binding.tvPinSubtitle.setText(R.string.pin_enter_subtitle);
            } else {
                binding.tvPinTitle.setText(R.string.pin_confirm_title);
                binding.tvPinSubtitle.setText(R.string.pin_confirm_subtitle);
            }
        }
    }

    private void resetInput() {
        enteredPin.setLength(0);
        updateDots();
    }

    private void updateDots() {
        int len = enteredPin.length();
        for (int i = 0; i < dots.length; i++) {
            dots[i].setBackgroundResource(i < len
                    ? R.drawable.bg_pin_dot_filled
                    : R.drawable.bg_pin_dot_empty);
        }
    }

    private void showError(int msgRes) {
        binding.tvPinError.setText(msgRes);
        binding.tvPinError.setVisibility(View.VISIBLE);
    }

    private void hideError() {
        binding.tvPinError.setVisibility(View.INVISIBLE);
    }

    private void confirmForgotPinLogout() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.pin_forgot_dialog_title)
                .setMessage(R.string.pin_forgot_dialog_msg)
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.profile_btn_logout, (dialog, which) -> {
                    AuthRepo authRepo = new AuthRepo();
                    String uid = authRepo.getCurrentUid();
                    if (uid != null) {
                        new UserRepo().updateOnlineStatus(uid, false);
                    }
                    AppLockHelper.disablePin(this);
                    ZegoCallManager.logout();
                    authRepo.signOut();

                    Intent intent = new Intent(this, LoginActivity.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    finish();
                })
                .show();
    }
}
