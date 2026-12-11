package com.cocotalk.application.ui.group;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.EditText;
import android.view.View;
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
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.databinding.ActivityGroupInfoBinding;
import com.cocotalk.application.ui.main.MainActivity;
import com.cocotalk.application.utils.AvatarUtils;
import com.cocotalk.application.utils.LocaleHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Màn hình Thông tin nhóm:
 *  - Ảnh nhóm (bấm để đổi / gỡ, upload qua Cloudinary)
 *  - Tên nhóm (bấm để đổi tên) + số thành viên
 *  - Nút "Thêm thành viên" → CreateGroupActivity ở chế độ thêm
 *  - Danh sách thành viên (RecyclerView); bấm một người để đặt biệt danh;
 *    trưởng nhóm có nút xóa từng người
 *  - Nút "Rời nhóm"
 */
public class GroupInfoActivity extends AppCompatActivity {

    public static final String EXTRA_CONVERSATION_ID = "extra_conversation_id";

    private ActivityGroupInfoBinding binding;
    private GroupInfoViewModel viewModel;
    private GroupMemberAdapter adapter;
    private String conversationId;
    private String myUid;
    private boolean leaving;

    // Chọn ảnh nhóm mới từ thiết bị
    private final ActivityResultLauncher<String[]> avatarPicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null && viewModel != null) {
                    Toast.makeText(this, R.string.group_photo_uploading, Toast.LENGTH_SHORT).show();
                    viewModel.changeAvatar(this, uri);
                }
            });

    public static void start(@NonNull Context context, @NonNull String conversationId) {
        Intent intent = new Intent(context, GroupInfoActivity.class);
        intent.putExtra(EXTRA_CONVERSATION_ID, conversationId);
        context.startActivity(intent);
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

        adapter = new GroupMemberAdapter(myUid, this::confirmRemove, this::editNickname);
        binding.rvMembers.setAdapter(adapter);

        binding.btnAddMember.setOnClickListener(v -> {
            Conversation g = viewModel.getGroup().getValue();
            CreateGroupActivity.startAddMembers(this, conversationId,
                    g != null ? g.getMembers() : null);
        });
        binding.btnLeave.setOnClickListener(v -> confirmLeave());
        binding.btnDisband.setOnClickListener(v -> confirmDisband());
        binding.tvGroupName.setOnClickListener(v -> showRenameDialog());
        // Bấm vào bất kỳ đâu trên vòng tròn ảnh (ảnh, chữ cái, biểu tượng máy ảnh) đều mở chọn ảnh
        View.OnClickListener avatarClick = v -> showAvatarOptions();
        binding.avatarContainer.setOnClickListener(avatarClick);
        binding.imgAvatar.setOnClickListener(avatarClick);
        binding.tvAvatarInitial.setOnClickListener(avatarClick);
        binding.imgCameraBadge.setOnClickListener(avatarClick);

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
    }

    private void showGroup(@Nullable Conversation g) {
        if (g == null) return;
        String name = g.getGroupName() != null && !g.getGroupName().isEmpty()
                ? g.getGroupName() : getString(R.string.action_new_group);
        binding.tvGroupName.setText(name);
        AvatarUtils.bind(binding.tvAvatarInitial, binding.imgAvatar, name, g.getGroupAvatar());
        int count = g.getMembers() != null ? g.getMembers().size() : 0;
        binding.tvMemberCount.setText(getResources().getQuantityString(R.plurals.group_member_count, count, count));
        binding.btnDisband.setVisibility(viewModel.isAdmin() ? View.VISIBLE : View.GONE);
        adapter.setNicknames(g.getNicknames());
        adapter.submit(g.getMembers(), g.getAdmins(), viewModel.getUsers().getValue());
    }

    // ===================== ẢNH NHÓM =====================

    /** Chưa có ảnh → mở trình chọn ảnh luôn; có rồi → hỏi đổi hay gỡ. */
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

    // ===================== BIỆT DANH =====================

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

        // Nếu mình là trưởng nhóm duy nhất và vẫn còn thành viên khác → chọn người truyền quyền trước khi rời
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
            String nick = g.nicknameOf(uid);
            String realName = userMap != null ? GroupMemberAdapter.displayName(userMap.get(uid)) : "";
            String label = (nick != null && !nick.isEmpty())
                    ? nick
                    : (!realName.isEmpty() ? realName : getString(R.string.unknown_user));
            candidateNames.add(label);
        }

        if (candidateUids.isEmpty()) {
            leaving = true;
            viewModel.leaveGroup();
            return;
        }

        final int[] selectedIndex = {0};
        String[] labels = candidateNames.toArray(new String[0]);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.group_transfer_admin_title)
                .setSingleChoiceItems(labels, 0, (dialog, which) -> selectedIndex[0] = which)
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
