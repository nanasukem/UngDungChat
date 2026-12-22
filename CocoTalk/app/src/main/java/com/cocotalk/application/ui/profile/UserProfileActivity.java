package com.cocotalk.application.ui.profile;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.cocotalk.application.R;
import com.cocotalk.application.data.model.Attachment;
import com.cocotalk.application.data.model.FriendRequest;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.data.repository.FriendRepo;
import com.cocotalk.application.data.repository.UserRepo;
import com.cocotalk.application.databinding.ActivityUserProfileBinding;
import com.cocotalk.application.ui.chat.ChatActivity;
import com.cocotalk.application.ui.chat.MediaViewerActivity;
import com.cocotalk.application.utils.AvatarUtils;
import com.cocotalk.application.utils.Constants;
import com.cocotalk.application.utils.LocaleHelper;
import com.cocotalk.application.utils.PhoneUtils;
import com.cocotalk.application.utils.TimeUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.List;

public class UserProfileActivity extends AppCompatActivity {

    private static final String EXTRA_UID = "extra_uid";
    private static final String EXTRA_FROM_CHAT = "extra_from_chat";

    private ActivityUserProfileBinding binding;
    private final FriendRepo friendRepo = new FriendRepo();
    private final List<ListenerRegistration> registrations = new ArrayList<>();

    private String uid;
    private String myUid;
    @Nullable private User user;
    @Nullable private FriendRequest relation;
    private boolean iBlocked;
    private boolean theyBlocked;

    public static void start(@NonNull Context context, @NonNull String uid, boolean fromChat) {
        Intent intent = new Intent(context, UserProfileActivity.class);
        intent.putExtra(EXTRA_UID, uid);
        intent.putExtra(EXTRA_FROM_CHAT, fromChat);
        context.startActivity(intent);
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityUserProfileBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        uid = getIntent().getStringExtra(EXTRA_UID);
        myUid = new AuthRepo().getCurrentUid();
        if (uid == null || myUid == null) {
            finish();
            return;
        }

        binding.btnBack.setOnClickListener(v -> finish());
        binding.btnMessage.setOnClickListener(v -> openChat());
        binding.avatarContainer.setOnClickListener(v -> viewAvatar());
        render();

        registrations.add(new UserRepo().listenUser(uid, new UserRepo.UserCallback() {
            @Override
            public void onResult(@Nullable User u) {
                user = u;
                render();
            }

            @Override
            public void onError(String message) { }
        }));

        if (!uid.equals(myUid)) {
            registrations.add(friendRepo.listenFriendRelation(myUid, uid, new FriendRepo.FriendRelationCallback() {
                @Override
                public void onResult(@Nullable FriendRequest r) {
                    relation = r;
                    render();
                }

                @Override
                public void onError(String message) { }
            }));
            registrations.add(friendRepo.listenBlockState(myUid, uid, (iBlockedThem, theyBlockedMe) -> {
                iBlocked = iBlockedThem;
                theyBlocked = theyBlockedMe;
                render();
            }));
        }
    }

    @Override
    protected void onDestroy() {
        for (ListenerRegistration r : registrations) r.remove();
        registrations.clear();
        super.onDestroy();
    }

    @NonNull
    private String nameOf(@Nullable User u) {
        if (u != null && u.getDisplayName() != null && !u.getDisplayName().trim().isEmpty()) {
            return u.getDisplayName().trim();
        }
        if (u != null && u.getPhone() != null) return PhoneUtils.formatDisplayPhone(u.getPhone());
        return getString(R.string.unknown_user);
    }

    private void render() {
        String name = nameOf(user);
        binding.tvName.setText(name);
        AvatarUtils.bind(binding.tvAvatarInitial, binding.imgAvatar, name,
                user != null ? user.getAvatarUrl() : null);

        String cover = user != null ? user.getCoverUrl() : null;
        if (cover != null && !cover.isEmpty()) {
            binding.imgCover.setVisibility(View.VISIBLE);
            Glide.with(binding.imgCover).load(cover).centerCrop().into(binding.imgCover);
        } else {
            binding.imgCover.setVisibility(View.GONE);
        }

        if (user == null) {
            binding.tvBio.setText(R.string.profile_user_unavailable);
            binding.statusPill.setVisibility(View.GONE);
            binding.tvPhone.setText("—");
        } else {
            String bio = user.getBio();
            binding.tvBio.setText(bio != null && !bio.trim().isEmpty()
                    ? bio.trim() : getString(R.string.profile_no_bio));
            String phone = user.getPhone();
            binding.tvPhone.setText(phone != null && !phone.isEmpty()
                    ? PhoneUtils.formatDisplayPhone(phone) : "—");
            renderStatus();
        }
        renderFriendButton();
    }

    private void renderStatus() {
        boolean canSee = user != null && !theyBlocked && user.isShowOnlineStatus();
        if (!canSee || (!user.isOnline() && user.getLastSeen() <= 0)) {
            binding.statusPill.setVisibility(View.GONE);
            return;
        }
        binding.statusPill.setVisibility(View.VISIBLE);
        binding.viewOnlineDot.setVisibility(user.isOnline() ? View.VISIBLE : View.GONE);
        if (user.isOnline()) {
            binding.tvStatus.setText(R.string.status_online);
            binding.tvStatus.setTextColor(ContextCompat.getColor(this, R.color.status_online_text));
        } else {
            binding.tvStatus.setText(getString(R.string.status_last_seen,
                    TimeUtils.formatConversationTime(this, user.getLastSeen())));
        }
    }

    private boolean isFriend() {
        return relation != null && Constants.FRIEND_STATUS_ACCEPTED.equals(relation.getStatus());
    }

    private boolean isPending() {
        return relation != null && Constants.FRIEND_STATUS_PENDING.equals(relation.getStatus());
    }

    private void renderFriendButton() {
        if (uid.equals(myUid) || user == null || iBlocked || theyBlocked) {
            binding.btnFriend.setVisibility(View.GONE);
            binding.tvRelation.setText(iBlocked ? R.string.chat_info_block_on : R.string.profile_relation_none);
            return;
        }
        binding.btnFriend.setVisibility(View.VISIBLE);
        binding.btnFriend.setEnabled(true);
        if (isFriend()) {
            binding.btnFriend.setText(R.string.profile_friends);
            binding.btnFriend.setIconResource(R.drawable.ic_check);
            binding.tvRelation.setText(R.string.profile_relation_friends);
            binding.btnFriend.setOnClickListener(v -> confirmUnfriend());
        } else if (isPending() && myUid.equals(relation.getSenderUid())) {
            binding.btnFriend.setText(R.string.btn_cancel_request);
            binding.btnFriend.setIconResource(R.drawable.ic_close);
            binding.tvRelation.setText(R.string.profile_relation_sent);
            binding.btnFriend.setOnClickListener(v -> run(
                    cb -> friendRepo.declineOrCancelFriendRequest(myUid, uid, cb),
                    R.string.msg_friend_request_canceled));
        } else if (isPending()) {
            binding.btnFriend.setText(R.string.btn_accept);
            binding.btnFriend.setIconResource(R.drawable.ic_check);
            binding.tvRelation.setText(R.string.profile_relation_received);
            binding.btnFriend.setOnClickListener(v -> run(
                    cb -> friendRepo.acceptFriendRequest(myUid, uid, cb), 0));
        } else {
            binding.btnFriend.setText(R.string.profile_friend_add);
            binding.btnFriend.setIconResource(R.drawable.ic_person_add);
            binding.tvRelation.setText(R.string.profile_relation_none);
            binding.btnFriend.setOnClickListener(v -> run(
                    cb -> friendRepo.sendFriendRequest(myUid, uid, cb),
                    R.string.msg_friend_request_sent));
        }
    }

    private interface FriendAction {
        void run(@NonNull FriendRepo.CompleteCallback callback);
    }

    private void run(@NonNull FriendAction action, @StringRes int successMsg) {
        binding.btnFriend.setEnabled(false);
        action.run(new FriendRepo.CompleteCallback() {
            @Override
            public void onSuccess() {
                binding.btnFriend.setEnabled(true);
                if (successMsg != 0) {
                    Toast.makeText(UserProfileActivity.this, successMsg, Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(UserProfileActivity.this,
                            getString(R.string.msg_became_friends, nameOf(user)), Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onError(String message) {
                binding.btnFriend.setEnabled(true);
                if (message != null) Toast.makeText(UserProfileActivity.this, message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void confirmUnfriend() {
        new MaterialAlertDialogBuilder(this)
                .setMessage(getString(R.string.profile_unfriend_confirm, nameOf(user)))
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.profile_unfriend, (d, w) -> run(
                        cb -> friendRepo.unfriend(myUid, uid, cb), R.string.profile_unfriended))
                .show();
    }

    private void openChat() {
        if (getIntent().getBooleanExtra(EXTRA_FROM_CHAT, false)) {
            finish();
            return;
        }
        ChatActivity.startDirect(this, myUid, uid, nameOf(user), user != null ? user.getAvatarUrl() : null);
    }

    private void viewAvatar() {
        String url = user != null ? user.getAvatarUrl() : null;
        if (url == null || url.isEmpty()) return;
        MediaViewerActivity.open(this, new Attachment(url, nameOf(user), "image/jpeg", 0),
                Constants.MSG_TYPE_IMAGE);
    }
}
