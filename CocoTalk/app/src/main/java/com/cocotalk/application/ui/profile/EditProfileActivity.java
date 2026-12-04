package com.cocotalk.application.ui.profile;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.bumptech.glide.Glide;
import com.cocotalk.application.R;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.databinding.ActivityEditProfileBinding;
import com.cocotalk.application.utils.AvatarUtils;
import com.cocotalk.application.utils.LocaleHelper;
import com.cocotalk.application.utils.PhoneUtils;
import com.google.firebase.auth.FirebaseUser;

/**
 * Màn hình Chỉnh sửa hồ sơ & Đổi ảnh đại diện (Người 1 – tuần 3).
 * Giữ dữ liệu qua ProfileViewModel và savedInstanceState để xoay màn hình không mất dữ liệu.
 */
public class EditProfileActivity extends AppCompatActivity {

    private static final String STATE_PENDING_AVATAR_URI = "state_pending_avatar_uri";
    private static final String STATE_REMOVE_AVATAR = "state_remove_avatar";
    private static final String STATE_FIELDS_POPULATED = "state_fields_populated";

    private ActivityEditProfileBinding binding;
    private ProfileViewModel viewModel;
    private AuthRepo authRepo;

    @Nullable
    private Uri pendingAvatarUri;
    private boolean removeAvatarRequested = false;
    private boolean fieldsPopulated = false;
    @Nullable
    private String currentAvatarUrl;

    private final ActivityResultLauncher<String[]> avatarPicker =
            registerForActivityResult(
                    new ActivityResultContracts.OpenDocument(),
                    uri -> {
                        if (uri != null) {
                            try {
                                getContentResolver().takePersistableUriPermission(
                                        uri,
                                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                                );
                            } catch (SecurityException ignored) {
                            }
                            pendingAvatarUri = uri;
                            removeAvatarRequested = false;
                            renderAvatarPreview();
                        }
                    }
            );

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityEditProfileBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        authRepo = new AuthRepo();
        viewModel = new ViewModelProvider(this).get(ProfileViewModel.class);

        if (savedInstanceState != null) {
            String uriStr = savedInstanceState.getString(STATE_PENDING_AVATAR_URI);
            if (uriStr != null) {
                pendingAvatarUri = Uri.parse(uriStr);
            }
            removeAvatarRequested = savedInstanceState.getBoolean(STATE_REMOVE_AVATAR, false);
            fieldsPopulated = savedInstanceState.getBoolean(STATE_FIELDS_POPULATED, false);
        }

        FirebaseUser firebaseUser = authRepo.getCurrentUser();
        if (firebaseUser == null) {
            Toast.makeText(this, R.string.msg_not_logged_in, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        if (firebaseUser.getPhoneNumber() != null) {
            binding.edtPhone.setText(PhoneUtils.normalizePhone(firebaseUser.getPhoneNumber()));
        }

        setupListeners();
        observeViewModel();
        viewModel.startListening(firebaseUser.getUid());
    }

    private void setupListeners() {
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        View.OnClickListener pickAvatarClick = v -> avatarPicker.launch(new String[]{"image/*"});
        binding.avatarContainer.setOnClickListener(pickAvatarClick);
        binding.btnChangeAvatar.setOnClickListener(pickAvatarClick);

        binding.btnRemoveAvatar.setOnClickListener(v -> {
            pendingAvatarUri = null;
            removeAvatarRequested = true;
            renderAvatarPreview();
        });

        binding.edtDisplayName.addTextChangedListener(new TextWatcher() {
            private String lastInitial = "";

            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) { }

            @Override
            public void afterTextChanged(Editable s) {
                if (binding.tilDisplayName.getError() != null) {
                    binding.tilDisplayName.setError(null);
                }
                if (pendingAvatarUri == null && (removeAvatarRequested || currentAvatarUrl == null || currentAvatarUrl.isEmpty())) {
                    String initial = AvatarUtils.initialOf(s != null ? s.toString() : "");
                    if (!initial.equals(lastInitial)) {
                        lastInitial = initial;
                        renderAvatarPreview();
                    }
                }
            }
        });

        binding.btnSave.setOnClickListener(v -> saveChanges());
    }

    private void observeViewModel() {
        viewModel.getCurrentUser().observe(this, user -> {
            if (user == null) return;
            currentAvatarUrl = user.getAvatarUrl();

            if (!fieldsPopulated) {
                fieldsPopulated = true;
                if (user.getDisplayName() != null) {
                    binding.edtDisplayName.setText(user.getDisplayName());
                }
                if (user.getBio() != null) {
                    binding.edtBio.setText(user.getBio());
                }
                if (user.getPhone() != null && !user.getPhone().isEmpty()) {
                    binding.edtPhone.setText(PhoneUtils.normalizePhone(user.getPhone()));
                }
            }
            renderAvatarPreview();
        });

        viewModel.getIsLoading().observe(this, loading -> {
            boolean busy = Boolean.TRUE.equals(loading);
            binding.progressBar.setVisibility(busy ? View.VISIBLE : View.GONE);
            binding.btnSave.setEnabled(!busy);
            binding.btnChangeAvatar.setEnabled(!busy);
            binding.btnRemoveAvatar.setEnabled(!busy);
            binding.avatarContainer.setEnabled(!busy);
            binding.edtDisplayName.setEnabled(!busy);
            binding.edtBio.setEnabled(!busy);
        });

        viewModel.getSaveSuccess().observe(this, saved -> {
            if (Boolean.TRUE.equals(saved)) {
                Toast.makeText(this, R.string.msg_profile_updated, Toast.LENGTH_SHORT).show();
                finish();
            }
        });

        viewModel.getErrorMessage().observe(this, error -> {
            if (error != null && !error.isEmpty()) {
                Toast.makeText(this, error, Toast.LENGTH_LONG).show();
                viewModel.clearError();
            }
        });
    }

    private void renderAvatarPreview() {
        String name = binding.edtDisplayName.getText() != null
                ? binding.edtDisplayName.getText().toString().trim()
                : "";

        if (pendingAvatarUri != null) {
            binding.imgAvatar.setVisibility(View.VISIBLE);
            binding.tvAvatarInitial.setVisibility(View.GONE);
            Glide.with(this).load(pendingAvatarUri).into(binding.imgAvatar);
            binding.btnRemoveAvatar.setVisibility(View.VISIBLE);
            return;
        }

        if (!removeAvatarRequested && currentAvatarUrl != null && !currentAvatarUrl.isEmpty()) {
            AvatarUtils.bind(binding.tvAvatarInitial, binding.imgAvatar, name, currentAvatarUrl);
            binding.btnRemoveAvatar.setVisibility(View.VISIBLE);
            return;
        }

        AvatarUtils.bind(binding.tvAvatarInitial, binding.imgAvatar, name, null);
        binding.btnRemoveAvatar.setVisibility(View.GONE);
    }

    private void saveChanges() {
        String uid = authRepo.getCurrentUid();
        if (uid == null) {
            Toast.makeText(this, R.string.msg_not_logged_in, Toast.LENGTH_SHORT).show();
            return;
        }

        String displayName = binding.edtDisplayName.getText() != null
                ? binding.edtDisplayName.getText().toString().trim()
                : "";
        if (displayName.isEmpty()) {
            binding.tilDisplayName.setError(getString(R.string.error_empty_name));
            return;
        }
        binding.tilDisplayName.setError(null);

        String bio = binding.edtBio.getText() != null
                ? binding.edtBio.getText().toString().trim()
                : "";

        viewModel.saveProfile(
                this,
                uid,
                displayName,
                bio,
                pendingAvatarUri,
                removeAvatarRequested
        );
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (pendingAvatarUri != null) {
            outState.putString(STATE_PENDING_AVATAR_URI, pendingAvatarUri.toString());
        }
        outState.putBoolean(STATE_REMOVE_AVATAR, removeAvatarRequested);
        outState.putBoolean(STATE_FIELDS_POPULATED, fieldsPopulated);
    }
}
