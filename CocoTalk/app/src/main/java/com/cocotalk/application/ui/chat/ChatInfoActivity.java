package com.cocotalk.application.ui.chat;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.bumptech.glide.Glide;
import com.cocotalk.application.R;
import com.cocotalk.application.data.model.Conversation;
import com.cocotalk.application.data.model.ConversationLabel;
import com.cocotalk.application.data.model.Message;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.data.repository.ChatRepo;
import com.cocotalk.application.data.repository.FriendRepo;
import com.cocotalk.application.data.repository.GroupRepo;
import com.cocotalk.application.data.repository.LabelRepo;
import com.cocotalk.application.data.repository.UserRepo;
import com.cocotalk.application.databinding.ActivityChatInfoBinding;
import com.cocotalk.application.databinding.ItemInfoRowBinding;
import com.cocotalk.application.ui.conversations.ConversationAdapter;
import com.cocotalk.application.ui.group.CreateGroupActivity;
import com.cocotalk.application.ui.group.NicknameDialog;
import com.cocotalk.application.ui.labels.ManageLabelsActivity;
import com.cocotalk.application.ui.profile.UserProfileActivity;
import com.cocotalk.application.ui.settings.BlockedUsersActivity;
import com.cocotalk.application.utils.AvatarUtils;
import com.cocotalk.application.utils.ChatVisibilityHelper;
import com.cocotalk.application.utils.Constants;
import com.cocotalk.application.utils.LocaleHelper;
import com.cocotalk.application.utils.MuteHelper;
import com.cocotalk.application.utils.PhoneUtils;
import com.cocotalk.application.utils.TimeUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ChatInfoActivity extends AppCompatActivity {

    private static final String EXTRA_CONVERSATION_ID = "extra_conversation_id";
    private static final String EXTRA_OTHER_UID = "extra_other_uid";
    private static final String EXTRA_TITLE = "extra_title";
    private static final String EXTRA_AVATAR_URL = "extra_avatar_url";

    public static final String EXTRA_RESULT_ACTION = ConversationInfoUi.EXTRA_RESULT_ACTION;
    public static final String ACTION_SEARCH = ConversationInfoUi.ACTION_SEARCH;
    public static final String ACTION_DELETED = ConversationInfoUi.ACTION_DELETED;

    private ActivityChatInfoBinding binding;

    private final ChatRepo chatRepo = new ChatRepo();
    private final GroupRepo groupRepo = new GroupRepo();
    private final FriendRepo friendRepo = new FriendRepo();
    private final UserRepo userRepo = new UserRepo();
    private final LabelRepo labelRepo = new LabelRepo();

    private final List<ListenerRegistration> registrations = new ArrayList<>();

    private String conversationId;
    private String myUid;
    private String otherUid;

    @Nullable private String fallbackTitle;
    @Nullable private String realName;
    @Nullable private String myName;
    @Nullable private User otherUser;
    @NonNull private Map<String, String> nicknames = new HashMap<>();
    @Nullable private Conversation conversation;
    @NonNull private List<ConversationLabel> labels = new ArrayList<>();
    @Nullable private List<Conversation> myGroups;
    @Nullable private SharedMedia media;
    private boolean iBlockedOther;
    private boolean otherBlockedMe;

    @NonNull
    public static Intent createIntent(@NonNull Context context,
                                      @NonNull String conversationId,
                                      @NonNull String otherUid,
                                      @Nullable String title,
                                      @Nullable String avatarUrl) {
        Intent intent = new Intent(context, ChatInfoActivity.class);
        intent.putExtra(EXTRA_CONVERSATION_ID, conversationId);
        intent.putExtra(EXTRA_OTHER_UID, otherUid);
        intent.putExtra(EXTRA_TITLE, title);
        intent.putExtra(EXTRA_AVATAR_URL, avatarUrl);
        return intent;
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityChatInfoBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        conversationId = getIntent().getStringExtra(EXTRA_CONVERSATION_ID);
        otherUid = getIntent().getStringExtra(EXTRA_OTHER_UID);
        fallbackTitle = getIntent().getStringExtra(EXTRA_TITLE);
        myUid = new AuthRepo().getCurrentUid();
        if (conversationId == null || otherUid == null || myUid == null) {
            finish();
            return;
        }

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.btnEditNickname.setOnClickListener(v -> editNickname());

        AvatarUtils.bind(binding.tvAvatarInitial, binding.imgAvatar, fallbackTitle,
                getIntent().getStringExtra(EXTRA_AVATAR_URL));
        setupStaticRows();
        setupActions();
        renderAll();
        startListening();
        loadSharedMedia();
        loadGroups();
    }

    @Override
    protected void onResume() {
        super.onResume();
        renderMute();
    }

    @Override
    protected void onDestroy() {
        for (ListenerRegistration r : registrations) r.remove();
        registrations.clear();
        super.onDestroy();
    }

    private void startListening() {
        registrations.add(userRepo.listenUser(otherUid, new UserRepo.UserCallback() {
            @Override
            public void onResult(@Nullable User user) {
                otherUser = user;
                if (user != null) {
                    if (user.getDisplayName() != null && !user.getDisplayName().trim().isEmpty()) {
                        realName = user.getDisplayName().trim();
                    } else if (user.getPhone() != null) {
                        realName = PhoneUtils.formatDisplayPhone(user.getPhone());
                    }
                }
                renderHeader();
            }

            @Override
            public void onError(String message) { }
        }));

        registrations.add(chatRepo.listenMeta(conversationId, (deliveredAt, typing, nicks) -> {
            nicknames = nicks;
            renderHeader();
        }));

        registrations.add(chatRepo.listenConversation(conversationId, c -> {
            conversation = c;
            renderSort();
        }));

        registrations.add(friendRepo.listenBlockState(myUid, otherUid, (iBlocked, theyBlocked) -> {
            iBlockedOther = iBlocked;
            otherBlockedMe = theyBlocked;
            renderBlock();
            renderHeader();
        }));

        registrations.add(labelRepo.listenLabels(myUid, new LabelRepo.LabelsCallback() {
            @Override
            public void onResult(@NonNull List<ConversationLabel> list) {
                labels = list;
                renderSort();
            }

            @Override
            public void onError(String message) { }
        }));

        userRepo.getUserByUid(myUid, new UserRepo.UserCallback() {
            @Override
            public void onResult(@Nullable User user) {
                if (user != null) myName = user.getDisplayName();
            }

            @Override
            public void onError(String message) { }
        });
    }

    private void loadSharedMedia() {
        ConversationInfoUi.loadMedia(this, myUid, conversationId, (m, all) -> {
            media = m;
            renderMedia();
        });
    }

    private void loadGroups() {
        chatRepo.getMyGroups(myUid, new ChatRepo.ConversationsCallback() {
            @Override
            public void onResult(@NonNull List<Conversation> conversations) {
                if (isFinishing() || isDestroyed()) return;
                myGroups = conversations;
                renderGroups();
            }

            @Override
            public void onError(String message) {
                if (isFinishing() || isDestroyed()) return;
                myGroups = new ArrayList<>();
                renderGroups();
            }
        });
    }

    @NonNull
    private String displayName() {
        String nick = nicknames.get(otherUid);
        if (nick != null && !nick.trim().isEmpty()) return nick.trim();
        if (realName != null && !realName.isEmpty()) return realName;
        if (fallbackTitle != null && !fallbackTitle.trim().isEmpty()) return fallbackTitle.trim();
        return getString(R.string.unknown_user);
    }

    @NonNull
    private String realNameOrDefault() {
        if (realName != null && !realName.isEmpty()) return realName;
        return displayName();
    }

    private void renderAll() {
        renderHeader();
        renderMute();
        renderMedia();
        renderGroups();
        renderSort();
        renderBlock();
    }

    private void renderHeader() {
        String name = displayName();
        binding.tvName.setText(name);
        if (otherUser != null) {
            AvatarUtils.bind(binding.tvAvatarInitial, binding.imgAvatar, name, otherUser.getAvatarUrl());
        }
        binding.rowAddToGroup.tvRowTitle.setText(getString(R.string.chat_info_add_to_group, name));

        String bio = otherUser != null ? otherUser.getBio() : null;
        boolean hasBio = bio != null && !bio.trim().isEmpty();
        binding.tvBio.setVisibility(hasBio ? View.VISIBLE : View.GONE);
        if (hasBio) binding.tvBio.setText(bio.trim());

        boolean canSeeStatus = otherUser != null && !otherBlockedMe && otherUser.isShowOnlineStatus();
        boolean online = canSeeStatus && otherUser.isOnline();
        binding.viewOnline.setVisibility(online ? View.VISIBLE : View.GONE);
        if (otherUser == null && realName == null) {
            binding.tvStatus.setVisibility(View.GONE);
        } else if (online) {
            binding.tvStatus.setVisibility(View.VISIBLE);
            binding.tvStatus.setText(R.string.status_online);
        } else if (canSeeStatus && otherUser.getLastSeen() > 0) {
            binding.tvStatus.setVisibility(View.VISIBLE);
            binding.tvStatus.setText(getString(R.string.status_last_seen,
                    TimeUtils.formatConversationTime(this, otherUser.getLastSeen())));
        } else {
            binding.tvStatus.setVisibility(View.GONE);
        }
    }

    private void renderMute() {
        boolean muted = MuteHelper.isMuted(this, conversationId);
        binding.actionMuteIcon.setImageResource(muted ? R.drawable.ic_notifications_off : R.drawable.ic_notifications);
        binding.tvActionMute.setText(muted ? R.string.chat_info_unmute : R.string.chat_info_mute);
        ConversationInfoUi.showSubtitle(binding.rowNotifications, ConversationInfoUi.muteState(this, conversationId));
    }

    private void renderMedia() {
        ConversationInfoUi.bindMedia(this, binding.mediaBlock, conversationId, media);
    }

    @NonNull
    private List<Conversation> commonGroups() {
        List<Conversation> out = new ArrayList<>();
        if (myGroups == null) return out;
        for (Conversation g : myGroups) {
            if (g.getMembers() != null && g.getMembers().contains(otherUid)) out.add(g);
        }
        return out;
    }

    private void renderGroups() {
        if (myGroups == null) {
            binding.rowCommonGroups.tvRowTitle.setText(R.string.chat_info_common_groups_loading);
        } else {
            binding.rowCommonGroups.tvRowTitle.setText(
                    getString(R.string.chat_info_common_groups, commonGroups().size()));
        }
    }

    private void renderSort() {
        ConversationInfoUi.showSubtitle(binding.rowSort,
                ConversationInfoUi.sortState(this, myUid, conversationId, conversation, labels));
    }

    private void renderBlock() {
        ConversationInfoUi.showSubtitle(binding.rowBlock, iBlockedOther ? getString(R.string.chat_info_block_on) : null);
    }

    private void setupStaticRows() {
        ConversationInfoUi.setupRow(binding.rowCommonGroups, R.drawable.ic_people, null, true, v -> showCommonGroups());
        ConversationInfoUi.setupRow(binding.rowAddToGroup, R.drawable.ic_person_add, null, false, v -> showAddToGroup());
        ConversationInfoUi.setupRow(binding.rowNotifications, R.drawable.ic_notifications,
                getString(R.string.chat_info_notifications), true, v -> ConversationInfoUi.showMuteDialog(this, conversationId, this::renderMute));
        ConversationInfoUi.setupRow(binding.rowSort, R.drawable.ic_sort,
                getString(R.string.chat_info_sort), true, v -> ConversationInfoUi.showSortDialog(this, myUid, conversationId, conversation, labels));
        ConversationInfoUi.setupRow(binding.rowBlock, R.drawable.ic_block,
                getString(R.string.chat_info_block), true, v -> showBlockDialog());
        ConversationInfoUi.setupRow(binding.rowDelete, R.drawable.ic_delete,
                getString(R.string.chat_info_delete), false, v -> ConversationInfoUi.confirmDelete(this, myUid, conversationId, displayName()));

        ConversationInfoUi.makeDanger(this, binding.rowDelete);
    }

    private void setupActions() {
        binding.actionSearch.setOnClickListener(v ->
                ConversationInfoUi.finishWith(this, ConversationInfoUi.ACTION_SEARCH, null));
        View.OnClickListener openProfile = v -> UserProfileActivity.start(this, otherUid, true);
        binding.actionProfile.setOnClickListener(openProfile);
        binding.avatarContainer.setOnClickListener(openProfile);
        binding.actionMute.setOnClickListener(v ->
                ConversationInfoUi.toggleMute(this, conversationId, this::renderMute));
    }

    private void editNickname() {
        String nick = nicknames.get(otherUid);
        String targetName = realNameOrDefault();
        NicknameDialog.show(this, targetName,
                nick != null && !nick.trim().isEmpty() ? nick : null,
                newNick -> groupRepo.setNickname(conversationId, Constants.CONVERSATION_TYPE_DIRECT,
                        Arrays.asList(myUid, otherUid), myUid, myName != null ? myName : "",
                        otherUid, targetName, newNick, ConversationInfoUi.toastOnError(this)));
    }

    private void showCommonGroups() {
        if (myGroups == null) return;
        List<Conversation> common = commonGroups();
        if (common.isEmpty()) {
            Toast.makeText(this, R.string.chat_info_common_groups_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[common.size()];
        for (int i = 0; i < common.size(); i++) names[i] = groupNameOf(common.get(i));
        new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.chat_info_common_groups, common.size()))
                .setItems(names, (d, which) -> {
                    Conversation g = common.get(which);
                    ChatActivity.start(this, g.getId(), Constants.CONVERSATION_TYPE_GROUP,
                            g.getMembers(), null, groupNameOf(g), g.getGroupAvatar());
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    @NonNull
    private String groupNameOf(@NonNull Conversation g) {
        return g.getGroupName() != null && !g.getGroupName().trim().isEmpty()
                ? g.getGroupName().trim() : getString(R.string.action_new_group);
    }

    private void showAddToGroup() {
        if (myGroups == null) return;
        String name = displayName();
        List<Conversation> candidates = new ArrayList<>();
        for (Conversation g : myGroups) {
            if (g.getMembers() == null || !g.getMembers().contains(otherUid)) candidates.add(g);
        }
        String[] items = new String[candidates.size() + 1];
        items[0] = getString(R.string.chat_info_create_group_with, name);
        for (int i = 0; i < candidates.size(); i++) items[i + 1] = groupNameOf(candidates.get(i));

        new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.chat_info_add_to_group, name))
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        CreateGroupActivity.startCreateWith(this, otherUid);
                        return;
                    }
                    Conversation g = candidates.get(which - 1);
                    String groupName = groupNameOf(g);
                    new MaterialAlertDialogBuilder(this)
                            .setMessage(getString(R.string.chat_info_add_to_group_confirm, name, groupName))
                            .setNegativeButton(R.string.action_cancel, null)
                            .setPositiveButton(R.string.group_add_button, (d2, w2) ->
                                    groupRepo.addMembers(g.getId(), myName != null ? myName : "",
                                            Collections.singletonList(otherUid),
                                            Collections.singletonList(realNameOrDefault()),
                                            new ChatRepo.CompleteCallback() {
                                                @Override
                                                public void onSuccess() {
                                                    Toast.makeText(ChatInfoActivity.this,
                                                            getString(R.string.chat_info_added_to_group, name, groupName),
                                                            Toast.LENGTH_SHORT).show();
                                                    loadGroups();
                                                }

                                                @Override
                                                public void onError(String message) {
                                                    Toast.makeText(ChatInfoActivity.this,
                                                            getString(R.string.group_action_failed, message),
                                                            Toast.LENGTH_LONG).show();
                                                }
                                            }))
                            .show();
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void showBlockDialog() {
        String[] items = {
                getString(iBlockedOther ? R.string.conversations_action_unblock : R.string.chat_info_block_messages),
                getString(R.string.blocked_users_title)
        };
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.chat_info_block)
                .setItems(items, (d, which) -> {
                    if (which == 1) {
                        startActivity(new Intent(this, BlockedUsersActivity.class));
                    } else if (iBlockedOther) {
                        friendRepo.unblockUser(myUid, otherUid, friendCallback(R.string.msg_user_unblocked));
                    } else {
                        new MaterialAlertDialogBuilder(this)
                                .setTitle(R.string.contacts_block_confirm_title)
                                .setMessage(getString(R.string.contacts_block_confirm_msg, displayName()))
                                .setNegativeButton(R.string.btn_cancel, null)
                                .setPositiveButton(R.string.contacts_action_block, (d2, w2) ->
                                        friendRepo.blockUser(myUid, otherUid,
                                                friendCallback(R.string.msg_user_blocked)))
                                .show();
                    }
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    @NonNull
    private FriendRepo.CompleteCallback friendCallback(int successMsg) {
        return new FriendRepo.CompleteCallback() {
            @Override
            public void onSuccess() {
                Toast.makeText(ChatInfoActivity.this, successMsg, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onError(String message) {
                if (message != null) Toast.makeText(ChatInfoActivity.this, message, Toast.LENGTH_SHORT).show();
            }
        };
    }
}
