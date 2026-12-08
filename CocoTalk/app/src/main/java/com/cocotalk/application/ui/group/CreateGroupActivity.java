package com.cocotalk.application.ui.group;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.cocotalk.application.R;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.databinding.ActivityCreateGroupBinding;
import com.cocotalk.application.ui.chat.ChatActivity;
import com.cocotalk.application.utils.Constants;
import com.cocotalk.application.utils.LocaleHelper;
import com.bumptech.glide.Glide;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

/**
 * Màn hình Tạo nhóm (chọn bạn bè + đặt tên nhóm + ảnh nhóm tùy chọn).
 * Dùng lại cho "Thêm thành viên" khi truyền EXTRA_CONVERSATION_ID: ẩn ô tên nhóm,
 * bỏ những người đã ở trong nhóm khỏi danh sách.
 */
public class CreateGroupActivity extends AppCompatActivity {

    public static final String EXTRA_CONVERSATION_ID = "extra_conversation_id";
    public static final String EXTRA_EXISTING_MEMBERS = "extra_existing_members";

    private ActivityCreateGroupBinding binding;
    private CreateGroupViewModel viewModel;
    private SelectFriendAdapter adapter;
    private String conversationId; // null = tạo nhóm mới
    private boolean busy;
    /** Ảnh nhóm đã chọn (chưa upload); null = không đặt ảnh. */
    @Nullable
    private Uri avatarUri;

    private final ActivityResultLauncher<String[]> avatarPicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    avatarUri = uri;
                    renderAvatar();
                }
            });

    /** Mở màn hình tạo nhóm mới. */
    public static void startCreate(@NonNull Context context) {
        context.startActivity(new Intent(context, CreateGroupActivity.class));
    }

    /** Mở màn hình thêm thành viên vào nhóm có sẵn. */
    public static void startAddMembers(@NonNull Context context,
                                       @NonNull String conversationId,
                                       @Nullable List<String> existingMembers) {
        Intent intent = new Intent(context, CreateGroupActivity.class);
        intent.putExtra(EXTRA_CONVERSATION_ID, conversationId);
        if (existingMembers != null) {
            intent.putStringArrayListExtra(EXTRA_EXISTING_MEMBERS, new ArrayList<>(existingMembers));
        }
        context.startActivity(intent);
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityCreateGroupBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        String myUid = new AuthRepo().getCurrentUid();
        if (myUid == null) {
            Toast.makeText(this, R.string.msg_not_logged_in, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        conversationId = getIntent().getStringExtra(EXTRA_CONVERSATION_ID);
        boolean addMode = conversationId != null;

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.toolbar.setTitle(addMode ? R.string.group_add_title : R.string.group_create_title);
        binding.tilGroupName.setVisibility(addMode ? View.GONE : View.VISIBLE);
        binding.avatarPicker.setVisibility(addMode ? View.GONE : View.VISIBLE);
        View.OnClickListener avatarClick = v -> onAvatarClick();
        binding.avatarPicker.setOnClickListener(avatarClick);
        binding.imgGroupAvatar.setOnClickListener(avatarClick);
        binding.imgAvatarPlaceholder.setOnClickListener(avatarClick);
        binding.btnConfirm.setText(addMode ? R.string.group_add_button : R.string.group_create_button);

        adapter = new SelectFriendAdapter(this::onSelectionChanged);
        binding.rvFriends.setAdapter(adapter);

        binding.btnConfirm.setOnClickListener(v -> confirm());

        viewModel = new ViewModelProvider(this).get(CreateGroupViewModel.class);
        viewModel.getFriends().observe(this, list -> {
            adapter.submitList(list);
            boolean empty = list == null || list.isEmpty();
            binding.tvEmpty.setVisibility(empty && !busy ? View.VISIBLE : View.GONE);
        });
        viewModel.getLoading().observe(this, loading -> {
            busy = Boolean.TRUE.equals(loading);
            binding.progressBar.setVisibility(busy ? View.VISIBLE : View.GONE);
            if (busy) binding.tvEmpty.setVisibility(View.GONE);
            onSelectionChanged(adapter.getSelectedIds().size());
        });
        viewModel.getError().observe(this, msg -> {
            if (msg != null) {
                Toast.makeText(this, getString(R.string.group_action_failed, msg), Toast.LENGTH_LONG).show();
            }
        });
        viewModel.getDone().observe(this, id -> {
            if (id == null) return;
            if (conversationId == null) {
                // Tạo xong → mở luôn màn hình chat của nhóm
                String name = textOf();
                List<String> members = new ArrayList<>(adapter.getSelectedIds());
                members.add(0, myUid);
                ChatActivity.start(this, id, Constants.CONVERSATION_TYPE_GROUP, members, null, name,
                        viewModel.getCreatedAvatarUrl());
            } else {
                Toast.makeText(this, R.string.group_members_added, Toast.LENGTH_SHORT).show();
            }
            finish();
        });

        viewModel.start(myUid, getIntent().getStringArrayListExtra(EXTRA_EXISTING_MEMBERS));
    }

    private void onSelectionChanged(int count) {
        binding.tvSelectedCount.setText(count > 0
                ? getString(R.string.group_selected_count, count)
                : getString(R.string.group_select_members));
        int min = conversationId == null ? Constants.GROUP_MIN_FRIENDS : 1;
        binding.btnConfirm.setEnabled(!busy && count >= min);
    }

    private void confirm() {
        List<String> ids = adapter.getSelectedIds();
        if (conversationId != null) {
            if (ids.isEmpty()) return;
            viewModel.addMembers(conversationId, ids, adapter.getSelectedNames());
            return;
        }

        String name = textOf();
        if (name.isEmpty()) {
            binding.tilGroupName.setError(getString(R.string.group_error_name_required));
            return;
        }
        binding.tilGroupName.setError(null);
        if (ids.size() < Constants.GROUP_MIN_FRIENDS) {
            Toast.makeText(this, getString(R.string.group_error_min_members, Constants.GROUP_MIN_FRIENDS),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        viewModel.createGroup(this, name, ids, avatarUri);
    }

    // ===================== ẢNH NHÓM =====================

    private void onAvatarClick() {
        if (busy) return;
        if (avatarUri == null) {
            avatarPicker.launch(new String[]{"image/*"});
            return;
        }
        String[] options = {getString(R.string.group_photo_change), getString(R.string.group_photo_remove)};
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.group_photo_title)
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        avatarPicker.launch(new String[]{"image/*"});
                    } else {
                        avatarUri = null;
                        renderAvatar();
                    }
                })
                .show();
    }

    private void renderAvatar() {
        if (avatarUri != null) {
            binding.imgGroupAvatar.setVisibility(View.VISIBLE);
            binding.imgAvatarPlaceholder.setVisibility(View.INVISIBLE);
            Glide.with(this).load(avatarUri).into(binding.imgGroupAvatar);
        } else {
            binding.imgGroupAvatar.setVisibility(View.GONE);
            binding.imgGroupAvatar.setImageDrawable(null);
            binding.imgAvatarPlaceholder.setVisibility(View.VISIBLE);
        }
    }

    @NonNull
    private String textOf() {
        return binding.edtGroupName.getText() != null
                ? binding.edtGroupName.getText().toString().trim()
                : "";
    }
}
