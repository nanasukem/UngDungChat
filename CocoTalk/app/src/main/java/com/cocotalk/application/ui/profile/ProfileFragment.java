package com.cocotalk.application.ui.profile;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.bumptech.glide.Glide;
import com.cocotalk.application.R;
import com.cocotalk.application.ZegoCallManager;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.data.repository.UserRepo;
import com.cocotalk.application.databinding.FragmentProfileBinding;
import com.cocotalk.application.ui.auth.LoginActivity;
import com.cocotalk.application.ui.settings.SettingsActivity;
import com.cocotalk.application.utils.AvatarUtils;
import com.cocotalk.application.utils.LocaleHelper;
import com.cocotalk.application.utils.PhoneUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseUser;

public class ProfileFragment extends Fragment {
    private FragmentProfileBinding binding;
    private AuthRepo authRepo;
    private UserRepo userRepo;
    private ProfileViewModel viewModel;
    private User latestUser;

    private final ActivityResultLauncher<String[]> avatarPicker =
            registerForActivityResult(
                    new ActivityResultContracts.OpenDocument(),
                    uri -> {
                        if (uri != null) {
                            handleAvatarPicked(uri);
                        }
                    }
            );

    private final ActivityResultLauncher<String[]> coverPicker =
            registerForActivityResult(
                    new ActivityResultContracts.OpenDocument(),
                    uri -> {
                        if (uri != null) {
                            handleCoverPicked(uri);
                        }
                    }
            );

    private final ActivityResultLauncher<Intent> settingsLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() == SettingsActivity.RESULT_LANGUAGE_CHANGED
                                && getActivity() != null) {
                            requireActivity().recreate();
                        }
                    }
            );

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentProfileBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        authRepo = new AuthRepo();
        userRepo = new UserRepo();
        viewModel = new ViewModelProvider(this).get(ProfileViewModel.class);

        setupInitialPhone();
        setupListeners();
        observeViewModel();

        FirebaseUser currentUser = authRepo.getCurrentUser();
        if (currentUser != null) {
            // Đảm bảo dữ liệu user đã được migrate nếu đăng nhập lại
            userRepo.getOrMigrateUserForAuth(currentUser.getUid(), currentUser.getPhoneNumber(),
                    new UserRepo.UserCallback() {
                        @Override
                        public void onResult(@Nullable User user) {
                            if (isAdded()) {
                                viewModel.startListening(currentUser.getUid());
                            }
                        }

                        @Override
                        public void onError(String message) {
                            if (isAdded()) {
                                viewModel.startListening(currentUser.getUid());
                            }
                        }
                    });
            viewModel.startListening(currentUser.getUid());
        }
    }

    private void setupInitialPhone() {
        FirebaseUser currentUser = authRepo.getCurrentUser();
        if (currentUser != null && currentUser.getPhoneNumber() != null) {
            String formatted = PhoneUtils.formatDisplayPhone(currentUser.getPhoneNumber());
            binding.tvPhone.setText(formatted);
            binding.tvPhoneRowValue.setText(formatted);
        }
    }

    private void setupListeners() {
        binding.btnTopEdit.setOnClickListener(v -> openEditProfile());
        binding.btnTopSettings.setOnClickListener(v -> openSettings());
        binding.profileIdentity.setOnClickListener(v -> openEditProfile());
        binding.actionEditProfile.setOnClickListener(v -> openEditProfile());

        binding.coverContainer.setOnClickListener(v -> showCoverOptions());
        binding.btnChangeCover.setOnClickListener(v -> showCoverOptions());

        binding.avatarContainer.setOnClickListener(v -> showAvatarOptions());
        binding.actionChangeAvatar.setOnClickListener(v -> showAvatarOptions());

        binding.rowActiveStatus.setOnClickListener(v -> showActiveStatusPicker());
        binding.rowLanguage.setOnClickListener(v -> showLanguagePicker());
        binding.rowSettings.setOnClickListener(v -> openSettings());

        binding.actionLogout.setOnClickListener(v -> confirmLogout());
        updateLanguageLabel();
    }

    private void observeViewModel() {
        viewModel.getCurrentUser().observe(getViewLifecycleOwner(), user -> {
            if (binding == null || user == null) return;
            latestUser = user;
            bindUser(user);
        });

        viewModel.getIsLoading().observe(getViewLifecycleOwner(), loading -> {
            if (binding == null) return;
            boolean busy = Boolean.TRUE.equals(loading);
            binding.progressAvatar.setVisibility(busy ? View.VISIBLE : View.GONE);
            binding.avatarContainer.setEnabled(!busy);
            binding.actionChangeAvatar.setEnabled(!busy);
        });

        viewModel.getIsCoverLoading().observe(getViewLifecycleOwner(), loading -> {
            if (binding == null) return;
            boolean busy = Boolean.TRUE.equals(loading);
            binding.progressCover.setVisibility(busy ? View.VISIBLE : View.GONE);
            binding.coverContainer.setEnabled(!busy);
            binding.btnChangeCover.setEnabled(!busy);
        });

        viewModel.getToastMessageRes().observe(getViewLifecycleOwner(), msgRes -> {
            if (msgRes != null && getContext() != null) {
                Toast.makeText(getContext(), msgRes, Toast.LENGTH_SHORT).show();
                viewModel.clearToast();
            }
        });

        viewModel.getErrorMessage().observe(getViewLifecycleOwner(), error -> {
            if (error != null && !error.isEmpty() && getContext() != null) {
                if (authRepo.getCurrentUid() != null) {
                    Toast.makeText(getContext(), error, Toast.LENGTH_LONG).show();
                }
                viewModel.clearError();
            }
        });
    }

    private void bindUser(@NonNull User user) {
        String name = user.getDisplayName() != null ? user.getDisplayName() : "";
        binding.tvDisplayName.setText(name.isEmpty() ? getString(R.string.unknown_user) : name);

        if (user.getPhone() != null && !user.getPhone().isEmpty()) {
            String formatted = PhoneUtils.formatDisplayPhone(user.getPhone());
            binding.tvPhone.setText(formatted);
            binding.tvPhoneRowValue.setText(formatted);
        }

        String bio = user.getBio() != null ? user.getBio().trim() : "";
        if (!bio.isEmpty()) {
            binding.tvBio.setText(bio);
        } else {
            binding.tvBio.setText(R.string.profile_bio_empty_hint);
        }

        AvatarUtils.bind(binding.tvAvatarInitial, binding.imgAvatar, name, user.getAvatarUrl());

        String coverUrl = user.getCoverUrl();
        if (coverUrl != null && !coverUrl.trim().isEmpty()) {
            binding.imgCover.setVisibility(View.VISIBLE);
            binding.viewCoverScrim.setVisibility(View.VISIBLE);
            Glide.with(this)
                    .load(coverUrl)
                    .centerCrop()
                    .into(binding.imgCover);
        } else {
            binding.imgCover.setVisibility(View.GONE);
            binding.viewCoverScrim.setVisibility(View.GONE);
        }

        if (getContext() != null && user.getUid() != null) {
            UserRepo.cacheShowOnlineStatus(requireContext(), user.getUid(), user.isShowOnlineStatus());
        }
        updateActiveStatusUi(user.isShowOnlineStatus());
    }

    private void updateActiveStatusUi(boolean showOnlineStatus) {
        if (binding == null || getContext() == null) return;
        binding.viewOnlineDot.setVisibility(showOnlineStatus ? View.VISIBLE : View.GONE);
        if (showOnlineStatus) {
            binding.tvStatusValue.setText(R.string.status_online);
            binding.tvStatusValue.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.status_online_text));
        } else {
            binding.tvStatusValue.setText(R.string.status_hidden);
            binding.tvStatusValue.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.md_on_surface_variant));
        }
    }

    private void showActiveStatusPicker() {
        if (getContext() == null) return;
        String uid = authRepo.getCurrentUid();
        if (uid == null) return;

        boolean currentShow = latestUser != null
                ? latestUser.isShowOnlineStatus()
                : UserRepo.isShowOnlineStatusCached(requireContext(), uid);

        String[] options = {
                getString(R.string.status_option_active),
                getString(R.string.status_option_hidden)
        };
        int checked = currentShow ? 0 : 1;

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.status_picker_title)
                .setSingleChoiceItems(options, checked, (dialog, which) -> {
                    dialog.dismiss();
                    boolean chosenShow = (which == 0);
                    if (chosenShow == currentShow) return;

                    updateActiveStatusUi(chosenShow);
                    userRepo.updateShowOnlineStatus(uid, chosenShow, new UserRepo.CompleteCallback() {
                        @Override
                        public void onSuccess() {
                            if (!isAdded() || getContext() == null) return;
                            Toast.makeText(
                                    getContext(),
                                    chosenShow ? R.string.msg_status_updated_on : R.string.msg_status_updated_off,
                                    Toast.LENGTH_SHORT
                            ).show();
                        }

                        @Override
                        public void onError(String message) {
                            if (!isAdded() || getContext() == null) return;
                            updateActiveStatusUi(currentShow);
                            if (message != null) {
                                Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
                            }
                        }
                    });
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    private void showCoverOptions() {
        if (getContext() == null) return;
        boolean hasCover = latestUser != null
                && latestUser.getCoverUrl() != null
                && !latestUser.getCoverUrl().trim().isEmpty();

        if (!hasCover) {
            coverPicker.launch(new String[]{"image/*"});
            return;
        }

        String[] options = new String[]{
                getString(R.string.profile_change_cover),
                getString(R.string.profile_remove_cover)
        };
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.profile_cover_title)
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        coverPicker.launch(new String[]{"image/*"});
                    } else if (which == 1) {
                        String uid = authRepo.getCurrentUid();
                        if (uid != null) {
                            viewModel.removeCover(uid);
                        }
                    }
                })
                .show();
    }

    private void handleCoverPicked(@NonNull Uri uri) {
        if (getContext() == null) return;
        String uid = authRepo.getCurrentUid();
        if (uid == null) return;

        try {
            requireContext().getContentResolver().takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
            );
        } catch (SecurityException ignored) {
        }

        Toast.makeText(getContext(), R.string.msg_cover_uploading, Toast.LENGTH_SHORT).show();
        viewModel.uploadAndSaveCover(requireContext(), uid, uri);
    }

    private void showAvatarOptions() {
        if (getContext() == null) return;
        boolean hasAvatar = latestUser != null
                && latestUser.getAvatarUrl() != null
                && !latestUser.getAvatarUrl().isEmpty();

        if (!hasAvatar) {
            launchAvatarPicker();
            return;
        }

        String[] options = new String[]{
                getString(R.string.profile_change_avatar),
                getString(R.string.edit_profile_remove_avatar)
        };
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.cd_avatar)
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        launchAvatarPicker();
                    } else if (which == 1) {
                        String uid = authRepo.getCurrentUid();
                        if (uid != null) {
                            viewModel.removeAvatar(uid);
                        }
                    }
                })
                .show();
    }

    private void launchAvatarPicker() {
        avatarPicker.launch(new String[]{"image/*"});
    }

    private void handleAvatarPicked(@NonNull Uri uri) {
        if (getContext() == null) return;
        String uid = authRepo.getCurrentUid();
        if (uid == null) return;

        try {
            requireContext().getContentResolver().takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
            );
        } catch (SecurityException ignored) {
        }

        Toast.makeText(getContext(), R.string.msg_avatar_uploading, Toast.LENGTH_SHORT).show();
        viewModel.uploadAndSaveAvatar(requireContext(), uid, uri);
    }

    private void openEditProfile() {
        if (getContext() == null) return;
        Intent intent = new Intent(requireContext(), EditProfileActivity.class);
        startActivity(intent);
    }

    private void openSettings() {
        if (getContext() == null) return;
        Intent intent = new Intent(requireContext(), SettingsActivity.class);
        settingsLauncher.launch(intent);
    }

    private void updateLanguageLabel() {
        if (binding == null || getContext() == null) return;
        String current = LocaleHelper.getLanguage(requireContext());
        if (LocaleHelper.LANG_VI.equals(current)) {
            binding.tvLanguageValue.setText("Tiếng Việt");
        } else if (LocaleHelper.LANG_EN.equals(current)) {
            binding.tvLanguageValue.setText("English");
        } else {
            binding.tvLanguageValue.setText(R.string.lang_system);
        }
    }

    /** Chọn ngôn ngữ ngay trong app (giống nút ngôn ngữ ở màn hình đăng nhập). */
    private void showLanguagePicker() {
        if (getContext() == null) return;
        String[] languages = {getString(R.string.lang_system), "Tiếng Việt", "English"};
        String[] codes = {LocaleHelper.LANG_SYSTEM, LocaleHelper.LANG_VI, LocaleHelper.LANG_EN};
        String current = LocaleHelper.getLanguage(requireContext());
        int checked = 0;
        for (int i = 0; i < codes.length; i++) {
            if (codes[i].equals(current)) checked = i;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.profile_language_label)
                .setSingleChoiceItems(languages, checked, (dialog, which) -> {
                    dialog.dismiss();
                    if (!codes[which].equals(current)) {
                        LocaleHelper.changeLanguage(requireContext(), codes[which]);
                        String uid = authRepo.getCurrentUid();
                        if (uid != null) {
                            userRepo.updateLanguage(uid, LocaleHelper.getResolvedLanguage(requireContext()));
                        }
                        requireActivity().recreate();
                    }
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    private void confirmLogout() {
        if (getContext() == null) return;
        new MaterialAlertDialogBuilder(requireContext())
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

        // Đăng xuất ZEGOCLOUD
        ZegoCallManager.logout();

        // Đăng xuất Firebase
        authRepo.signOut();

        if (getActivity() != null) {
            Intent intent = new Intent(getActivity(), LoginActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            getActivity().finish();
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
