package com.cocotalk.application.ui.main;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import com.cocotalk.application.R;
import com.cocotalk.application.databinding.ActivityMainBinding;
import com.cocotalk.application.notification.FriendNotifier;
import com.cocotalk.application.ui.contacts.ContactsFragment;
import com.cocotalk.application.ui.conversations.ConversationsFragment;
import com.cocotalk.application.ui.profile.ProfileFragment;
import com.cocotalk.application.utils.LocaleHelper;
import com.cocotalk.application.ZegoCallManager;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.data.repository.UserRepo;
import com.google.android.material.badge.BadgeDrawable;
import com.google.firebase.auth.FirebaseUser;

public class MainActivity extends AppCompatActivity {
    public static final String EXTRA_OPEN_TAB = "extra_open_tab";
    public static final String TAB_CONTACTS = "contacts";

    private ActivityMainBinding binding;

    // Android 13+: phải xin quyền mới hiện được thông báo tin nhắn
    private final ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> { });

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        initializeZegoCall();
        requestNotificationPermission();

        if (savedInstanceState == null) {
            if (TAB_CONTACTS.equals(getIntent().getStringExtra(EXTRA_OPEN_TAB))) {
                binding.bottomNavigation.setSelectedItemId(R.id.nav_contacts);
                loadFragment(new ContactsFragment());
            } else {
                loadFragment(new ConversationsFragment());
            }
        }

        // Gắn badge đỏ số lời mời kết bạn mới lên tab Danh bạ
        FriendNotifier.get(this).getPendingIncomingCount().observe(this, count -> {
            if (count != null && count > 0) {
                BadgeDrawable badge = binding.bottomNavigation.getOrCreateBadge(R.id.nav_contacts);
                badge.setVisible(true);
                badge.setNumber(count);
            } else {
                binding.bottomNavigation.removeBadge(R.id.nav_contacts);
            }
        });

        binding.bottomNavigation.setOnItemSelectedListener(item -> {
            Fragment selectedFragment = null;
            int id = item.getItemId();
            if (id == R.id.nav_conversations) {
                selectedFragment = new ConversationsFragment();
            } else if (id == R.id.nav_contacts) {
                selectedFragment = new ContactsFragment();
            } else if (id == R.id.nav_profile) {
                selectedFragment = new ProfileFragment();
            }

            if (selectedFragment != null) {
                loadFragment(selectedFragment);
                return true;
            }
            return false;
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        String deletedConvId = com.cocotalk.application.utils.ChatVisibilityHelper.consumePendingUndoConversationId();
        String uid = new AuthRepo().getCurrentUid();
        if (deletedConvId != null && uid != null && binding != null) {
            com.google.android.material.snackbar.Snackbar
                    .make(binding.getRoot(), R.string.msg_conversation_deleted,
                            com.google.android.material.snackbar.Snackbar.LENGTH_LONG)
                    .setAnchorView(binding.bottomNavigation)
                    .setAction(R.string.action_undo, v -> {
                        com.cocotalk.application.utils.ChatVisibilityHelper
                                .restoreConversation(this, uid, deletedConvId);
                        android.widget.Toast.makeText(this, R.string.msg_conversation_restored,
                                android.widget.Toast.LENGTH_SHORT).show();
                    })
                    .show();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (TAB_CONTACTS.equals(intent.getStringExtra(EXTRA_OPEN_TAB))) {
            binding.bottomNavigation.setSelectedItemId(R.id.nav_contacts);
        }
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    private void loadFragment(Fragment fragment) {
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.fragmentContainer, fragment)
                .commit();
    }

    private void initializeZegoCall() {

        FirebaseUser firebaseUser =
                new AuthRepo().getCurrentUser();

        if (firebaseUser == null) {
            return;
        }

        String uid = firebaseUser.getUid();

        new UserRepo().getUserByUid(uid, new UserRepo.UserCallback() {

            @Override
            public void onResult(User user) {

                if (user == null || isFinishing() || isDestroyed()) {
                    return;
                }

                String displayName = user.getDisplayName();

                if (displayName == null || displayName.trim().isEmpty()) {
                    displayName = uid;
                }

                ZegoCallManager.init(uid, displayName);
            }

            @Override
            public void onError(String message) {
                android.util.Log.e(
                        "MainActivity",
                        "Cannot load user for ZEGOCLOUD: " + message
                );
            }
        });
    }
}
