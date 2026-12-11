package com.cocotalk.application.ui.settings;

import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.cocotalk.application.R;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.data.repository.FriendRepo;
import com.cocotalk.application.databinding.ActivityBlockedUsersBinding;
import com.cocotalk.application.utils.LocaleHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.List;

/**
 * Màn hình Danh sách người dùng đã chặn (Người 1 – Tuần 5).
 */
public class BlockedUsersActivity extends AppCompatActivity {

    private ActivityBlockedUsersBinding binding;
    private AuthRepo authRepo;
    private FriendRepo friendRepo;
    private BlockedUsersAdapter adapter;
    private ListenerRegistration blockedListener;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityBlockedUsersBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        authRepo = new AuthRepo();
        friendRepo = new FriendRepo();

        binding.toolbar.setNavigationOnClickListener(v -> finish());

        adapter = new BlockedUsersAdapter(this::confirmUnblock);
        binding.rvBlockedUsers.setAdapter(adapter);

        String myUid = authRepo.getCurrentUid();
        if (myUid != null) {
            blockedListener = friendRepo.listenBlockedUsers(myUid, new FriendRepo.BlockedListCallback() {
                @Override
                public void onResult(@NonNull List<FriendRepo.FriendItem> blockedUsers) {
                    adapter.submitList(blockedUsers);
                    binding.layoutEmpty.setVisibility(blockedUsers.isEmpty() ? View.VISIBLE : View.GONE);
                }

                @Override
                public void onError(String message) {
                    if (message != null && !message.isEmpty()) {
                        Toast.makeText(BlockedUsersActivity.this, message, Toast.LENGTH_SHORT).show();
                    }
                }
            });
        } else {
            binding.layoutEmpty.setVisibility(View.VISIBLE);
        }
    }

    private void confirmUnblock(@NonNull FriendRepo.FriendItem item, @NonNull String displayName) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.blocked_unblock_confirm_title)
                .setMessage(getString(R.string.blocked_unblock_confirm_msg, displayName))
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.blocked_btn_unblock, (dialog, which) -> {
                    String myUid = authRepo.getCurrentUid();
                    if (myUid == null) return;
                    friendRepo.unblockUser(myUid, item.getRequest().getFriendUid(), new FriendRepo.CompleteCallback() {
                        @Override
                        public void onSuccess() {
                            Toast.makeText(BlockedUsersActivity.this, R.string.msg_user_unblocked, Toast.LENGTH_SHORT).show();
                        }

                        @Override
                        public void onError(String message) {
                            if (message != null) {
                                Toast.makeText(BlockedUsersActivity.this, message, Toast.LENGTH_SHORT).show();
                            }
                        }
                    });
                })
                .show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (blockedListener != null) {
            blockedListener.remove();
            blockedListener = null;
        }
    }
}
