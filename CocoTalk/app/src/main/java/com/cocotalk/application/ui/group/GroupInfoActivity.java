package com.cocotalk.application.ui.group;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.cocotalk.application.R;
import com.cocotalk.application.data.model.Conversation;
import com.cocotalk.application.data.model.ConversationLabel;
import com.cocotalk.application.data.model.Message;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.data.repository.ChatRepo;
import com.cocotalk.application.data.repository.LabelRepo;
import com.cocotalk.application.databinding.ActivityGroupInfoBinding;
import com.cocotalk.application.databinding.ItemInfoActionBinding;
import com.cocotalk.application.ui.chat.ConversationInfoUi;
import com.cocotalk.application.ui.chat.SharedMedia;
import com.cocotalk.application.ui.main.MainActivity;
import com.cocotalk.application.utils.AvatarUtils;
import com.cocotalk.application.utils.LocaleHelper;
import com.cocotalk.application.utils.MuteHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class GroupInfoActivity extends AppCompatActivity {

    public static final String EXTRA_CONVERSATION_ID = "extra_conversation_id";

    private ActivityGroupInfoBinding binding;
    private GroupInfoViewModel viewModel;
    private GroupMemberAdapter adapter;
    private String conversationId;
    private String myUid;
    private boolean leaving;

    @Nullable private SharedMedia media;
    @NonNull private final List<Message> pinnedMessages = new ArrayList<>();
    private boolean mediaLoaded;
    @NonNull private List<ConversationLabel> labels = new ArrayList<>();
    @Nullable private ListenerRegistration labelsRegistration;

    private final ActivityResultLauncher<String[]> avatarPicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null && viewModel != null) {
                    Toast.makeText(this, R.string.group_photo_uploading, Toast.LENGTH_SHORT).show();
                    viewModel.changeAvatar(this, uri);
                }
            });

    public static void start(@NonNull Context context, @NonNull String conversationId) {
        context.startActivity(createIntent(context, conversationId));
    }

    @NonNull
    public static Intent createIntent(@NonNull Context context, @NonNull String conversationId) {
        Intent intent = new Intent(context, GroupInfoActivity.class);
        intent.putExtra(EXTRA_CONVERSATION_ID, conversationId);
        return intent;
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityGroupInfoBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        myUid = new AuthRepo().getCurrentUid();
        conversationId = getIntent().getStringExtra(EXTRA_CONVERSATION_ID);
        if (myUid == null || conversationId == null) {
            Toast.makeText(this, R.string.msg_not_logged_in, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.btnRename.setOnClickListener(v -> showRenameDialog());
        binding.tvGroupName.setOnClickListener(v -> showRenameDialog());

        adapter = new GroupMemberAdapter(myUid, this::confirmRemove, this::editNickname);
        binding.rvMembers.setAdapter(adapter);

        View.OnClickListener avatarClick = v -> showAvatarOptions();
        binding.avatarContainer.setOnClickListener(avatarClick);
        binding.imgAvatar.setOnClickListener(avatarClick);
        binding.tvAvatarInitial.setOnClickListener(avatarClick);
        binding.imgCameraBadge.setOnClickListener(avatarClick);

        setupActions();
        setupRows();

        viewModel = new ViewModelProvider(this).get(GroupInfoViewModel.class);
        viewModel.getGroup().observe(this, this::showGroup);
        viewModel.getUsers().observe(this, users -> {
            Conversation g = viewModel.getGroup().getValue();
            if (g != null) adapter.submit(g.getMembers(), g.getAdmins(), users);
        });
        viewModel.getToastRes().observe(this, res -> {
            if (res != null) Toast.makeText(this, res, Toast.LENGTH_SHORT).show();
        });
        viewModel.getError().observe(this, msg -> {
            if (msg != null) {
                leaving = false;
                Toast.makeText(this, getString(R.string.group_action_failed, msg), Toast.LENGTH_LONG).show();
            }
        });
        viewModel.getUploadingAvatar().observe(this, uploading -> {
            boolean busy = Boolean.TRUE.equals(uploading);
            binding.progressAvatar.setVisibility(busy ? View.VISIBLE : View.GONE);
            binding.avatarContainer.setEnabled(!busy);
            binding.imgAvatar.setEnabled(!busy);
            binding.tvAvatarInitial.setEnabled(!busy);
            binding.imgCameraBadge.setEnabled(!busy);
        });
        viewModel.getNotMember().observe(this, notMember -> {
            if (Boolean.TRUE.equals(notMember)) {
                if (!leaving) {
                    Toast.makeText(this, R.string.group_removed_msg, Toast.LENGTH_SHORT).show();
                }
                Intent intent = new Intent(this, MainActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(intent);
                finish();
            }
        });

        viewModel.start(conversationId, myUid);

        labelsRegistration = new LabelRepo().listenLabels(myUid, new LabelRepo.LabelsCallback() {
            @Override
            public void onResult(@NonNull List<ConversationLabel> list) {
                labels = list;
                renderSort();
            }

            @Override
            public void onError(String message) { }
        });

        ConversationInfoUi.bindMedia(this, binding.mediaBlock, conversationId, null);
        ConversationInfoUi.loadMedia(this, myUid, conversationId, (m, all) -> {
            media = m;
            mediaLoaded = true;
            pinnedMessages.clear();
            for (int i = all.size() - 1; i >= 0; i--) {
                Message msg = all.get(i);
                if (msg.isPinned() && !msg.isRecalled()) pinnedMessages.add(msg);
            }
            java.util.Collections.sort(pinnedMessages, (x, y) -> Long.compare(y.getPinnedAt(), x.getPinnedAt()));
            while (pinnedMessages.size() > 3) pinnedMessages.remove(pinnedMessages.size() - 1);
            ConversationInfoUi.bindMedia(this, binding.mediaBlock, conversationId, media);
            renderPinned();
        });
        renderPinned();
    }

    @Override
    protected void onResume() {
        super.onResume();
        renderMute();
    }

    @Override
    protected void onDestroy() {
        if (labelsRegistration != null) labelsRegistration.remove();
        super.onDestroy();
    }

    private void setupAction(@NonNull ItemInfoActionBinding action, int icon, int label,
                             @NonNull View.OnClickListener click) {
        action.imgActionIcon.setImageResource(icon);
        action.tvActionLabel.setText(label);
        action.getRoot().setOnClickListener(click);
    }

    private void setupActions() {
        setupAction(binding.actionSearch, R.drawable.ic_search, R.string.chat_info_search, v ->
                ConversationInfoUi.finishWith(this, ConversationInfoUi.ACTION_SEARCH, null));
        setupAction(binding.actionAddMember, R.drawable.ic_person_add, R.string.group_add_member, v -> {
            Conversation g = viewModel.getGroup().getValue();
            CreateGroupActivity.startAddMembers(this, conversationId, g != null ? g.getMembers() : null);
        });
        setupAction(binding.actionManage, R.drawable.ic_settings, R.string.group_manage, v -> showManageDialog());
        setupAction(binding.actionMute, R.drawable.ic_notifications, R.string.chat_info_mute, v ->
                ConversationInfoUi.toggleMute(this, conversationId, this::renderMute));
    }

    private void setupRows() {
        ConversationInfoUi.setupRow(binding.rowMembers, R.drawable.ic_people, null, true, v -> toggleMembers());
        ConversationInfoUi.setupRow(binding.rowPinned, R.drawable.ic_pin,
                getString(R.string.group_pinned_board), true, v -> showPinnedBoard());
        ConversationInfoUi.setupRow(binding.rowNotifications, R.drawable.ic_notifications,
                getString(R.string.chat_info_notifications), true,
                v -> ConversationInfoUi.showMuteDialog(this, conversationId, this::renderMute));
        ConversationInfoUi.setupRow(binding.rowNicknames, R.drawable.ic_edit,
                getString(R.string.group_nicknames), true, v -> showNicknames());
        ConversationInfoUi.setupRow(binding.rowSort, R.drawable.ic_sort,
                getString(R.string.chat_info_sort), true,
                v -> ConversationInfoUi.showSortDialog(this, myUid, conversationId,
                        viewModel.getGroup().getValue(), labels));
        ConversationInfoUi.setupRow(binding.rowDelete, R.drawable.ic_delete,
                getString(R.string.chat_info_delete), false,
                v -> ConversationInfoUi.confirmDelete(this, myUid, conversationId, groupName()));
        ConversationInfoUi.setupRow(binding.rowLeave, R.drawable.ic_logout,
                getString(R.string.group_leave), false, v -> confirmLeave());
        ConversationInfoUi.setupRow(binding.rowDisband, R.drawable.ic_close,
                getString(R.string.group_disband), false, v -> confirmDisband());
        ConversationInfoUi.makeDanger(this, binding.rowDelete);
        ConversationInfoUi.makeDanger(this, binding.rowLeave);
        ConversationInfoUi.makeDanger(this, binding.rowDisband);
        binding.rowDisband.getRoot().setVisibility(View.GONE);
    }

    @NonNull
    private String groupName() {
        Conversation g = viewModel != null ? viewModel.getGroup().getValue() : null;
        return g != null && g.getGroupName() != null && !g.getGroupName().isEmpty()
                ? g.getGroupName() : getString(R.string.action_new_group);
    }

    private void showGroup(@Nullable Conversation g) {
        if (g == null) return;
        String name = groupName();
        binding.tvGroupName.setText(name);
        AvatarUtils.bind(binding.tvAvatarInitial, binding.imgAvatar, name, g.getGroupAvatar());
        int count = g.getMembers() != null ? g.getMembers().size() : 0;
        binding.tvMemberCount.setText(getResources().getQuantityString(R.plurals.group_member_count, count, count));
        binding.rowMembers.tvRowTitle.setText(getString(R.string.group_members_row, count));
        binding.rowDisband.getRoot().setVisibility(viewModel.isAdmin() ? View.VISIBLE : View.GONE);
        adapter.setNicknames(g.getNicknames());
        adapter.submit(g.getMembers(), g.getAdmins(), viewModel.getUsers().getValue());
        renderSort();
    }

    private void renderMute() {
        boolean muted = MuteHelper.isMuted(this, conversationId);
        binding.actionMute.imgActionIcon.setImageResource(
                muted ? R.drawable.ic_notifications_off : R.drawable.ic_notifications);
        binding.actionMute.tvActionLabel.setText(muted ? R.string.chat_info_unmute : R.string.chat_info_mute);
        ConversationInfoUi.showSubtitle(binding.rowNotifications, ConversationInfoUi.muteState(this, conversationId));
    }

    private void renderSort() {
        if (viewModel == null) return;
        ConversationInfoUi.showSubtitle(binding.rowSort, ConversationInfoUi.sortState(this, myUid,
                conversationId, viewModel.getGroup().getValue(), labels));
    }

    private void renderPinned() {
        ConversationInfoUi.showSubtitle(binding.rowPinned, !mediaLoaded
                ? getString(R.string.chat_info_loading)
                : pinnedMessages.isEmpty()
                ? getString(R.string.group_pinned_empty)
                : getString(R.string.group_pinned_count, pinnedMessages.size()));
    }

    private void toggleMembers() {
        boolean show = binding.rvMembers.getVisibility() != View.VISIBLE;
        binding.rvMembers.setVisibility(show ? View.VISIBLE : View.GONE);
        binding.rowMembers.imgRowChevron.animate().rotation(show ? 90f : 0f).setDuration(150).start();
    }

    private void showPinnedBoard() {
        if (!mediaLoaded) return;
        if (pinnedMessages.isEmpty()) {
            Toast.makeText(this, R.string.group_pinned_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        Map<String, User> users = viewModel.getUsers().getValue();
        Conversation g = viewModel.getGroup().getValue();
        String[] items = new String[pinnedMessages.size()];
        for (int i = 0; i < pinnedMessages.size(); i++) {
            Message m = pinnedMessages.get(i);
            String sender = memberName(m.getSenderId(), g, users);
            items[i] = sender + ": " + ChatRepo.previewFor(this, m);
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.group_pinned_board)
                .setItems(items, (d, which) -> ConversationInfoUi.finishWith(this,
                        ConversationInfoUi.ACTION_JUMP, pinnedMessages.get(which).getMessageId()))
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    @NonNull
    private String memberName(@Nullable String uid, @Nullable Conversation g, @Nullable Map<String, User> users) {
        if (uid == null) return getString(R.string.unknown_user);
        String nick = g != null ? g.nicknameOf(uid) : null;
        if (nick != null && !nick.isEmpty()) return nick;
        String real = users != null ? GroupMemberAdapter.displayName(users.get(uid)) : "";
        return !real.isEmpty() ? real : getString(R.string.unknown_user);
    }

    private void showManageDialog() {
        List<String> items = new ArrayList<>();
        items.add(getString(R.string.group_rename_title));
        items.add(getString(R.string.group_photo_title));
        items.add(getString(R.string.group_add_member));
        boolean admin = viewModel.isAdmin();
        if (admin) items.add(getString(R.string.group_disband));
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.group_manage)
                .setItems(items.toArray(new String[0]), (d, which) -> {
                    if (which == 0) {
                        showRenameDialog();
                    } else if (which == 1) {
                        showAvatarOptions();
                    } else if (which == 2) {
                        binding.actionAddMember.getRoot().performClick();
                    } else if (admin) {
                        confirmDisband();
                    }
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void showAvatarOptions() {
        Conversation g = viewModel.getGroup().getValue();
        boolean hasAvatar = g != null && g.getGroupAvatar() != null && !g.getGroupAvatar().isEmpty();
        if (!hasAvatar) {
            pickAvatar();
            return;
        }
        String[] options = {getString(R.string.group_photo_change), getString(R.string.group_photo_remove)};
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.group_photo_title)
                .setItems(options, (d, which) -> {
                    if (which == 0) pickAvatar();
                    else viewModel.removeAvatar();
                })
                .show();
    }

    private void pickAvatar() {
        avatarPicker.launch(new String[]{"image/*"});
    }

    private void showNicknames() {
        Conversation g = viewModel.getGroup().getValue();
        if (g == null || g.getMembers() == null) return;
        Map<String, User> users = viewModel.getUsers().getValue();
        List<String> uids = new ArrayList<>();
        List<String> realNames = new ArrayList<>();
        List<String> items = new ArrayList<>();
        List<String> ordered = new ArrayList<>(g.getMembers());
        if (ordered.remove(myUid)) ordered.add(0, myUid);
        for (String uid : ordered) {
            if (uid == null) continue;
            String real = users != null ? GroupMemberAdapter.displayName(users.get(uid)) : "";
            if (real.isEmpty()) real = getString(R.string.unknown_user);
            String label = uid.equals(myUid) ? getString(R.string.group_you_suffix, real) : real;
            String nick = g.nicknameOf(uid);
            uids.add(uid);
            realNames.add(real);
            items.add(getString(R.string.nickname_list_item, label,
                    nick != null && !nick.isEmpty() ? nick : getString(R.string.nickname_none)));
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.group_nicknames)
                .setItems(items.toArray(new String[0]), (d, which) -> {
                    String uid = uids.get(which);
                    editNickname(uid, realNames.get(which), g.nicknameOf(uid));
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void editNickname(@NonNull String uid, @NonNull String realName, @Nullable String nickname) {
        NicknameDialog.show(this, realName, nickname,
                nick -> viewModel.setNickname(uid, realName, nick));
    }

    private void confirmRemove(@NonNull String uid, @NonNull String name) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.group_remove_member)
                .setMessage(getString(R.string.group_remove_confirm, name))
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_remove, (d, w) -> viewModel.removeMember(uid, name))
                .show();
    }

    private void confirmLeave() {
        boolean last = viewModel.memberCount() <= 1;
        if (last) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.group_leave)
                    .setMessage(R.string.group_leave_confirm_last)
                    .setNegativeButton(R.string.action_cancel, null)
                    .setPositiveButton(R.string.action_leave, (d, w) -> {
                        leaving = true;
                        viewModel.leaveGroup();
                    })
                    .show();
            return;
        }

        if (viewModel.isSoleAdmin()) {
            showTransferAdminAndLeaveDialog();
            return;
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.group_leave)
                .setMessage(R.string.group_leave_confirm)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_leave, (d, w) -> {
                    leaving = true;
                    viewModel.leaveGroup();
                })
                .show();
    }

    private void showTransferAdminAndLeaveDialog() {
        Conversation g = viewModel.getGroup().getValue();
        if (g == null || g.getMembers() == null) return;
        Map<String, User> userMap = viewModel.getUsers().getValue();

        List<String> candidateUids = new ArrayList<>();
        List<String> candidateNames = new ArrayList<>();
        for (String uid : g.getMembers()) {
            if (uid == null || uid.equals(myUid)) continue;
            candidateUids.add(uid);
            candidateNames.add(memberName(uid, g, userMap));
        }

        if (candidateUids.isEmpty()) {
            leaving = true;
            viewModel.leaveGroup();
            return;
        }

        final int[] selectedIndex = {0};
        String[] labelsArr = candidateNames.toArray(new String[0]);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.group_transfer_admin_title)
                .setSingleChoiceItems(labelsArr, 0, (dialog, which) -> selectedIndex[0] = which)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.group_transfer_and_leave, (dialog, which) -> {
                    int idx = selectedIndex[0];
                    leaving = true;
                    viewModel.leaveGroup(candidateUids.get(idx), candidateNames.get(idx));
                })
                .show();
    }

    private void confirmDisband() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.group_disband_confirm_title)
                .setMessage(R.string.group_disband_confirm_msg)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.group_disband, (d, w) -> {
                    leaving = true;
                    viewModel.disbandGroup();
                })
                .show();
    }

    private void showRenameDialog() {
        Conversation g = viewModel.getGroup().getValue();
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(50)});
        input.setSingleLine(true);
        if (g != null && g.getGroupName() != null) {
            input.setText(g.getGroupName());
            input.setSelection(input.getText().length());
        }
        FrameLayout container = new FrameLayout(this);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(input);

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.group_rename_title)
                .setView(container)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_save, (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (!name.isEmpty() && (g == null || !name.equals(g.getGroupName()))) {
                        viewModel.renameGroup(name);
                    }
                })
                .create();
        dialog.show();
    }
}
