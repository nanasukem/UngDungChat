package com.cocotalk.application.ui.chat;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Toast;
import android.net.Uri;
import android.util.Log;
import android.database.Cursor;
import android.provider.OpenableColumns;
import android.media.MediaMetadataRetriever;
import android.view.inputmethod.InputMethodManager;
import android.content.ClipData;
import android.content.ClipboardManager;


import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;

import com.cocotalk.application.R;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.data.repository.ChatRepo;
import com.cocotalk.application.data.repository.FriendRepo;
import com.cocotalk.application.databinding.ActivityChatBinding;
import com.google.firebase.firestore.ListenerRegistration;
import com.cocotalk.application.utils.AvatarUtils;
import com.cocotalk.application.utils.Constants;
import com.cocotalk.application.utils.LocaleHelper;
import com.cocotalk.application.utils.SampleData;
import com.cocotalk.application.utils.TimeUtils;
import com.cocotalk.application.CloudinaryManager;
import com.cocotalk.application.data.model.Attachment;
import com.cocotalk.application.data.model.Message;
import com.cocotalk.application.CallHistoryManager;
import com.cocotalk.application.ZegoCallManager;
import com.cocotalk.application.data.model.Conversation;
import com.cocotalk.application.ui.group.GroupInfoActivity;
import com.cocotalk.application.ui.group.NicknameDialog;
import com.cocotalk.application.utils.PhoneUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.cocotalk.application.notification.MessageNotifier;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Collections;
import java.util.Map;

import com.zegocloud.uikit.service.defines.ZegoUIKitUser;


/** Màn hình Chat (1-1 và nhóm) – theo mockup Figma "02 – Chat". */
public class ChatActivity extends AppCompatActivity {

    public static final String EXTRA_CONVERSATION_ID = "extra_conversation_id";
    public static final String EXTRA_CONVERSATION_TYPE = "extra_conversation_type";
    public static final String EXTRA_MEMBERS = "extra_members";
    public static final String EXTRA_OTHER_UID = "extra_other_uid";
    public static final String EXTRA_TITLE = "extra_title";
    public static final String EXTRA_AVATAR_URL = "extra_avatar_url";

    private ActivityChatBinding binding;
    private ChatViewModel viewModel;
    private MessageAdapter adapter;
    private LinearLayoutManager layoutManager;
    private String title;
    /** Chat 1-1: uid người kia, tên thật (từ intent / Firestore) và biệt danh hiện tại. */
    @Nullable
    private String otherUid;
    @Nullable
    private String otherRealName;
    private String conversationId;
    @Nullable
    private ListenerRegistration blockStateListener;
    @Nullable
    private ListenerRegistration friendRelationListener;
    @Nullable
    private com.cocotalk.application.data.model.FriendRequest currentFriendRelation;
    private boolean friendRelationLoaded;
    @Nullable
    private String currentMyUid;
    @Nullable
    private Runnable pendingPinAction;
    private boolean iBlockedOther;
    private boolean otherBlockedMe;
    private boolean otherUserDeleted;

    private final ActivityResultLauncher<Intent> hiddenPinLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        Runnable action = pendingPinAction;
                        pendingPinAction = null;
                        if (result.getResultCode() == RESULT_OK && action != null && !isFinishing() && !isDestroyed()) {
                            action.run();
                        }
                    }
            );

    // Trình chọn ảnh từ thiết bị
    private final ActivityResultLauncher<String[]> imagePicker =
            registerForActivityResult(
                    new ActivityResultContracts.OpenDocument(),
                    uri -> {
                        if (uri != null) {
                            uploadImage(uri);
                        }
                    }
            );

    // Chọn video từ thiết bị
    private final ActivityResultLauncher<String[]> videoPicker =
            registerForActivityResult(
                    new ActivityResultContracts.OpenDocument(),
                    uri -> {
                        if (uri != null) {
                            uploadVideo(uri);
                        }
                    }
            );

    // Chọn file từ thiết bị
    private final ActivityResultLauncher<String[]> filePicker =
            registerForActivityResult(
                    new ActivityResultContracts.OpenDocument(),
                    uri -> {
                        if (uri != null) {
                            uploadFile(uri);
                        }
                    }
            );

    /** Mở chat 1-1 với một người (VD từ màn hình Danh bạ).
     * Cuộc trò chuyện được tạo khi gửi tin đầu tiên.
     */
    public static void startDirect(
            @NonNull Context context,
            @NonNull String myUid,
            @NonNull String otherUid,
            @Nullable String title,
            @Nullable String avatarUrl) {

        start(
                context,
                ChatRepo.directConversationId(myUid, otherUid),
                Constants.CONVERSATION_TYPE_DIRECT,
                Arrays.asList(myUid, otherUid),
                otherUid,
                title,
                avatarUrl
        );
    }

    /** Mở một cuộc trò chuyện có sẵn (VD từ danh sách chat). */
    public static void start(
            @NonNull Context context,
            @NonNull String conversationId,
            @Nullable String type,
            @Nullable List<String> members,
            @Nullable String otherUid,
            @Nullable String title,
            @Nullable String avatarUrl) {

        Intent intent = new Intent(context, ChatActivity.class);

        intent.putExtra(EXTRA_CONVERSATION_ID, conversationId);

        intent.putExtra(
                EXTRA_CONVERSATION_TYPE,
                type != null ? type : Constants.CONVERSATION_TYPE_DIRECT
        );

        if (members != null) {
            intent.putStringArrayListExtra(
                    EXTRA_MEMBERS,
                    new ArrayList<>(members)
            );
        }

        intent.putExtra(EXTRA_OTHER_UID, otherUid);
        intent.putExtra(EXTRA_TITLE, title);
        intent.putExtra(EXTRA_AVATAR_URL, avatarUrl);

        context.startActivity(intent);
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);

        binding = ActivityChatBinding.inflate(getLayoutInflater());

        setContentView(binding.getRoot());

        String myUid = SampleData.ENABLED
                ? SampleData.MY_UID
                : new AuthRepo().getCurrentUid();

        conversationId =
                getIntent().getStringExtra(EXTRA_CONVERSATION_ID);

        if (myUid == null || conversationId == null) {

            Toast.makeText(
                    this,
                    R.string.msg_not_logged_in,
                    Toast.LENGTH_SHORT
            ).show();

            finish();
            return;
        }

        String type =
                getIntent().getStringExtra(EXTRA_CONVERSATION_TYPE);

        if (type == null) {
            type = Constants.CONVERSATION_TYPE_DIRECT;
        }

        List<String> members =
                getIntent().getStringArrayListExtra(EXTRA_MEMBERS);

        otherUid =
                getIntent().getStringExtra(EXTRA_OTHER_UID);

        title =
                getIntent().getStringExtra(EXTRA_TITLE);

        String avatarUrl =
                getIntent().getStringExtra(EXTRA_AVATAR_URL);

        setupHeader(title, avatarUrl);

        setupZegoCallButtons(otherUid, title, type);

        setupMessageList(myUid);

        setupInputBar();

        setupStickerPanel();

        viewModel = new ViewModelProvider(this)
                .get(ChatViewModel.class);

        viewModel.init(
                conversationId,
                type,
                myUid,
                otherUid,
                members
        );

        viewModel.getMessages().observe(this, rawList -> {
            long deletedAt = com.cocotalk.application.utils.ChatVisibilityHelper
                    .getDeletedAt(this, myUid, conversationId);
            List<Message> list;
            if (deletedAt > 0L && rawList != null) {
                list = new ArrayList<>();
                for (Message m : rawList) {
                    if (m.getCreatedAt() == 0L || m.getCreatedAt() > deletedAt) {
                        list.add(m);
                    }
                }
            } else {
                list = rawList;
            }

            int oldCount = adapter.getItemCount();

            boolean wasAtBottom = oldCount == 0
                    || layoutManager.findLastVisibleItemPosition()
                    >= oldCount - 2;

            adapter.submitList(list);

            updatePinnedBar(list);

            boolean empty = list == null || list.isEmpty();

            binding.tvEmpty.setVisibility(
                    empty ? View.VISIBLE : View.GONE
            );

            if (!empty) {

                boolean lastIsMine = myUid.equals(
                        list.get(list.size() - 1).getSenderId()
                );

                if (wasAtBottom || lastIsMine) {

                    binding.rvMessages.scrollToPosition(
                            list.size() - 1
                    );
                }
            }

            if (getLifecycle().getCurrentState()
                    .isAtLeast(Lifecycle.State.RESUMED)) {

                viewModel.markAsRead();
            }
        });

        viewModel.getOtherUser().observe(
                this,
                this::showOtherUser
        );

        viewModel.getDeliveredAt().observe(
                this,
                adapter::setDeliveredAt
        );

        viewModel.getTypingAt().observe(
                this,
                typing -> updateTypingIndicator()
        );

        viewModel.getNicknames().observe(this, nicks -> {
            adapter.setNicknames(nicks);
            if (!viewModel.isGroup()) refreshDirectTitle();
        });

        if (viewModel.isGroup()) {
            setupGroup();
        } else {
            setupDirectNicknames();
            setupBlockListener(myUid);
        }

        viewModel.getError().observe(this, msg -> {

            if (msg != null) {

                Toast.makeText(
                        this,
                        getString(R.string.msg_send_failed, msg),
                        Toast.LENGTH_LONG
                ).show();
            }
        });
    }

    @Override
    protected void onPause() {

        super.onPause();

        // Rời màn hình chat → tin mới của cuộc trò chuyện này lại được hiện thông báo
        MessageNotifier.setActiveConversation(null);

        if (viewModel != null) {
            viewModel.stopTyping();
        }
    }

    @Override
    protected void onDestroy() {

        if (blockStateListener != null) {
            blockStateListener.remove();
            blockStateListener = null;
        }
        if (friendRelationListener != null) {
            friendRelationListener.remove();
            friendRelationListener = null;
        }

        if (binding != null) {
            binding.rvMessages.removeCallbacks(typingRecheck);
        }

        super.onDestroy();
    }

    private void setupBlockListener(@NonNull String myUid) {
        if (otherUid == null || SampleData.ENABLED) return;
        currentMyUid = myUid;
        FriendRepo friendRepo = new FriendRepo();
        binding.btnUnblockInChat.setOnClickListener(v ->
                friendRepo.unblockUser(myUid, otherUid, new FriendRepo.CompleteCallback() {
                    @Override
                    public void onSuccess() {
                        Toast.makeText(ChatActivity.this, R.string.msg_user_unblocked, Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onError(String message) {
                        if (message != null) {
                            Toast.makeText(ChatActivity.this, message, Toast.LENGTH_SHORT).show();
                        }
                    }
                }));
        blockStateListener = friendRepo.listenBlockState(myUid, otherUid, this::updateBlockUi);
        friendRelationListener = friendRepo.listenFriendRelation(myUid, otherUid, new FriendRepo.FriendRelationCallback() {
            @Override
            public void onResult(@Nullable com.cocotalk.application.data.model.FriendRequest relation) {
                currentFriendRelation = relation;
                friendRelationLoaded = true;
                refreshNotFriendBanner();
            }

            @Override
            public void onError(String message) { }
        });
    }

    private void refreshNotFriendBanner() {
        if (binding == null || isFinishing() || isDestroyed()) return;
        boolean restricted = otherUserDeleted || iBlockedOther || otherBlockedMe;
        if (otherUid == null || currentMyUid == null || !friendRelationLoaded || restricted) {
            binding.notFriendBanner.setVisibility(View.GONE);
            return;
        }
        if (currentFriendRelation != null
                && Constants.FRIEND_STATUS_ACCEPTED.equals(currentFriendRelation.getStatus())) {
            binding.notFriendBanner.setVisibility(View.GONE);
            return;
        }

        binding.notFriendBanner.setVisibility(View.VISIBLE);
        FriendRepo friendRepo = new FriendRepo();
        if (currentFriendRelation != null
                && Constants.FRIEND_STATUS_PENDING.equals(currentFriendRelation.getStatus())) {
            if (currentMyUid.equals(currentFriendRelation.getSenderUid())) {
                binding.tvNotFriendMessage.setText(R.string.chat_friend_request_sent_banner);
                binding.btnFriendActionInChat.setText(R.string.btn_cancel_request);
                binding.btnFriendActionInChat.setOnClickListener(v -> {
                    binding.btnFriendActionInChat.setEnabled(false);
                    friendRepo.declineOrCancelFriendRequest(currentMyUid, otherUid, new FriendRepo.CompleteCallback() {
                        @Override
                        public void onSuccess() {
                            binding.btnFriendActionInChat.setEnabled(true);
                            Toast.makeText(ChatActivity.this, R.string.msg_friend_request_canceled, Toast.LENGTH_SHORT).show();
                        }

                        @Override
                        public void onError(String message) {
                            binding.btnFriendActionInChat.setEnabled(true);
                            if (message != null) Toast.makeText(ChatActivity.this, message, Toast.LENGTH_SHORT).show();
                        }
                    });
                });
            } else {
                binding.tvNotFriendMessage.setText(R.string.chat_friend_request_received_banner);
                binding.btnFriendActionInChat.setText(R.string.btn_accept);
                binding.btnFriendActionInChat.setOnClickListener(v -> {
                    binding.btnFriendActionInChat.setEnabled(false);
                    friendRepo.acceptFriendRequest(currentMyUid, otherUid, new FriendRepo.CompleteCallback() {
                        @Override
                        public void onSuccess() {
                            binding.btnFriendActionInChat.setEnabled(true);
                            String name = title != null && !title.trim().isEmpty()
                                    ? title.trim() : getString(R.string.unknown_user);
                            Toast.makeText(ChatActivity.this,
                                    getString(R.string.msg_became_friends, name), Toast.LENGTH_LONG).show();
                            com.cocotalk.application.notification.FriendNotifier.showBecameFriends(
                                    getApplicationContext(), currentMyUid, otherUid, name);
                        }

                        @Override
                        public void onError(String message) {
                            binding.btnFriendActionInChat.setEnabled(true);
                            if (message != null) Toast.makeText(ChatActivity.this, message, Toast.LENGTH_SHORT).show();
                        }
                    });
                });
            }
        } else {
            binding.tvNotFriendMessage.setText(R.string.chat_not_friends_banner);
            binding.btnFriendActionInChat.setText(R.string.btn_send_friend_request);
            binding.btnFriendActionInChat.setOnClickListener(v -> {
                binding.btnFriendActionInChat.setEnabled(false);
                friendRepo.sendFriendRequest(currentMyUid, otherUid, new FriendRepo.CompleteCallback() {
                    @Override
                    public void onSuccess() {
                        binding.btnFriendActionInChat.setEnabled(true);
                        Toast.makeText(ChatActivity.this, R.string.msg_friend_request_sent, Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onError(String message) {
                        binding.btnFriendActionInChat.setEnabled(true);
                        if (message != null) Toast.makeText(ChatActivity.this, message, Toast.LENGTH_SHORT).show();
                    }
                });
            });
        }
    }

    private void updateBlockUi(boolean iBlockedThem, boolean theyBlockedMe) {
        this.iBlockedOther = iBlockedThem;
        this.otherBlockedMe = theyBlockedMe;
        refreshChatRestrictionUi();
    }

    private void refreshChatRestrictionUi() {
        if (binding == null || isFinishing() || isDestroyed()) return;
        boolean restricted = otherUserDeleted || iBlockedOther || otherBlockedMe;

        binding.inputBar.setVisibility(restricted ? View.GONE : View.VISIBLE);
        if (restricted) {
            binding.rvStickers.setVisibility(View.GONE);
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && binding.edtMessage.getWindowToken() != null) {
                imm.hideSoftInputFromWindow(binding.edtMessage.getWindowToken(), 0);
            }
        }

        // Ẩn nút gọi thoại / gọi video khi tài khoản đã bị xóa hoặc đang bị chặn
        binding.callVoiceContainer.setVisibility(restricted ? View.GONE : View.VISIBLE);
        binding.callVideoContainer.setVisibility(restricted ? View.GONE : View.VISIBLE);

        // Ẩn trạng thái online / hoạt động gần đây khi tài khoản đã xóa hoặc bị chặn
        if (otherUserDeleted || otherBlockedMe) {
            binding.viewOnline.setVisibility(View.GONE);
            binding.tvStatus.setVisibility(View.GONE);
        }

        if (!restricted) {
            binding.blockedBanner.setVisibility(View.GONE);
            refreshNotFriendBanner();
            return;
        }

        binding.notFriendBanner.setVisibility(View.GONE);
        binding.blockedBanner.setVisibility(View.VISIBLE);
        if (otherUserDeleted) {
            binding.tvBlockedMessage.setText(R.string.chat_user_deleted);
            binding.btnUnblockInChat.setVisibility(View.GONE);
        } else if (iBlockedOther) {
            binding.tvBlockedMessage.setText(R.string.chat_blocked_by_me);
            binding.btnUnblockInChat.setVisibility(View.VISIBLE);
        } else {
            binding.tvBlockedMessage.setText(R.string.chat_blocked_by_other);
            binding.btnUnblockInChat.setVisibility(View.GONE);
        }
    }

    // ===================== ĐANG NHẬP =====================

    private final Runnable typingRecheck =
            this::updateTypingIndicator;

    /** Hiện/ẩn bong bóng 3 chấm khi người kia đang nhập;
     * tự kiểm tra lại để ẩn khi hết hạn.
     */
    private void updateTypingIndicator() {

        if (viewModel == null || adapter == null) {
            return;
        }

        binding.rvMessages.removeCallbacks(typingRecheck);

        boolean typing = ChatRepo.someoneElseTyping(
                viewModel.getTypingAt().getValue(),
                viewModel.getMyUid()
        );

        if (viewModel.isGroup()) {

            String typingUid = typingUidInGroup();

            Map<String, User> users =
                    viewModel.getMemberUsers().getValue();

            adapter.setTypingUser(
                    typingUid != null && users != null
                            ? users.get(typingUid)
                            : null
            );
        }

        boolean wasAtBottom = adapter.getItemCount() == 0
                || layoutManager.findLastVisibleItemPosition()
                >= adapter.getItemCount() - 2;

        if (typing != adapter.isOtherTyping()) {

            adapter.setOtherTyping(typing);

            // Vẽ lại tin cuối để chuyển avatar nhỏ giữa
            // tin cuối và bong bóng đang nhập
            if (adapter.getMessageCount() > 0) {

                adapter.notifyItemChanged(
                        adapter.getMessageCount() - 1
                );
            }

            if (typing && wasAtBottom) {

                binding.rvMessages.scrollToPosition(
                        adapter.getItemCount() - 1
                );
            }
        }

        if (typing) {

            binding.rvMessages.postDelayed(
                    typingRecheck,
                    2_000L
            );
        }
    }

    @Override
    protected void onResume() {

        super.onResume();

        // Đang mở cuộc trò chuyện này → không hiện thông báo cho nó, xóa thông báo cũ
        MessageNotifier.setActiveConversation(conversationId);
        MessageNotifier.cancel(this, conversationId);

        if (viewModel != null) {
            viewModel.markAsRead();
        }
    }

    // ===================== MENU NHẤN GIỮ TIN: SAO CHÉP / GHIM / THU HỒI =====================

    private void showMessageActions(@NonNull Message m, boolean isMine) {

        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        boolean text = Constants.MSG_TYPE_TEXT.equals(m.getType());

        if (!m.isRecalled() && text) {
            labels.add(getString(R.string.action_copy));
            actions.add(() -> copyText(m));
        }

        if (!m.isRecalled()) {
            labels.add(getString(m.isPinned()
                    ? R.string.action_unpin_message
                    : R.string.action_pin_message));
            actions.add(() -> viewModel.setPinned(m, !m.isPinned()));
        }

        if (!text) {
            labels.add(getString(R.string.action_show_time));
            actions.add(() -> adapter.toggleTime(m));
        }

        // Chỉ thu hồi được tin của mình (tin cuộc gọi do hệ thống tạo thì không)
        if (isMine && !m.isRecalled()
                && !Constants.MSG_TYPE_CALL.equals(m.getType())) {
            labels.add(getString(R.string.action_recall));
            actions.add(() -> confirmRecall(m));
        }

        if (labels.isEmpty()) {
            return;
        }

        new AlertDialog.Builder(this)
                .setItems(labels.toArray(new String[0]),
                        (dialog, which) -> actions.get(which).run())
                .show();
    }

    private void copyText(@NonNull Message m) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null && m.getText() != null) {
            cm.setPrimaryClip(ClipData.newPlainText("message", m.getText()));
            Toast.makeText(this, R.string.message_copied, Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmRecall(@NonNull Message m) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.recall_confirm_title)
                .setMessage(R.string.recall_confirm_message)
                .setPositiveButton(R.string.action_recall, (d, w) ->
                        viewModel.recallMessage(m, getString(R.string.message_recalled)))
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    // ===================== THANH TIN ĐÃ GHIM =====================

    /** Hiện tin được ghim gần nhất ở đầu màn hình; bấm để cuộn tới, bấm X để bỏ ghim. */
    private void updatePinnedBar(@Nullable List<Message> list) {

        Message pinned = null;

        if (list != null) {
            for (int i = list.size() - 1; i >= 0; i--) {
                Message m = list.get(i);
                if (m.isPinned() && !m.isRecalled()) {
                    pinned = m;
                    break;
                }
            }
        }

        if (pinned == null) {
            binding.pinnedBar.setVisibility(View.GONE);
            return;
        }

        int count = 0;
        for (Message m : list) {
            if (m.isPinned() && !m.isRecalled()) count++;
        }

        final Message target = pinned;

        binding.pinnedBar.setVisibility(View.VISIBLE);
        binding.tvPinnedTitle.setText(count > 1
                ? getString(R.string.pinned_message_title_count, count)
                : getString(R.string.pinned_message_title));
        binding.tvPinnedText.setText(ChatRepo.previewFor(this, target));

        binding.pinnedBar.setOnClickListener(v -> {
            int pos = adapter.positionOf(target.getMessageId());
            if (pos >= 0) {
                layoutManager.scrollToPositionWithOffset(pos, binding.rvMessages.getHeight() / 3);
            }
        });

        binding.btnUnpin.setOnClickListener(v -> viewModel.setPinned(target, false));
    }

    // ===================== STICKER =====================

    private void setupStickerPanel() {

        binding.rvStickers.setLayoutManager(new GridLayoutManager(this, 4));

        binding.rvStickers.setAdapter(new StickerAdapter(stickerId -> {
            Message preview = new Message();
            preview.setType(Constants.MSG_TYPE_STICKER);
            viewModel.sendSticker(stickerId, ChatRepo.previewFor(this, preview));
        }));

        binding.btnSticker.setOnClickListener(v -> {
            if (binding.rvStickers.getVisibility() == View.VISIBLE) {
                hideStickerPanel();
            } else {
                hideKeyboard();
                binding.rvStickers.setVisibility(View.VISIBLE);
                if (adapter.getItemCount() > 0) {
                    binding.rvMessages.scrollToPosition(adapter.getItemCount() - 1);
                }
            }
        });

        // Bấm vào ô nhập để gõ chữ → đóng bảng sticker
        binding.edtMessage.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) hideStickerPanel();
        });
        binding.edtMessage.setOnClickListener(v -> hideStickerPanel());

        // Nút Back: đóng bảng sticker trước khi thoát màn hình
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (binding.rvStickers.getVisibility() == View.VISIBLE) {
                    hideStickerPanel();
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });
    }

    private void hideStickerPanel() {
        binding.rvStickers.setVisibility(View.GONE);
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(binding.edtMessage.getWindowToken(), 0);
        }
        binding.edtMessage.clearFocus();
    }

    // ===================== THANH TIÊU ĐỀ =====================

    private void setupHeader(
            @Nullable String name,
            @Nullable String avatarUrl) {

        binding.btnBack.setOnClickListener(v -> finish());

        binding.tvTitle.setText(
                name != null
                        ? name
                        : getString(R.string.unknown_user)
        );

        AvatarUtils.bind(
                binding.tvAvatarInitial,
                binding.imgAvatar,
                name,
                avatarUrl
        );
    }

    // ===================== BIỆT DANH (CHAT 1-1) =====================

    /** Chat 1-1: nút (i) mở tùy chọn cuộc trò chuyện (Biệt danh, Ẩn/Bỏ ẩn, Chặn, Xóa); tiêu đề mở Biệt danh. */
    private void setupDirectNicknames() {

        if (otherUid == null || otherUid.trim().isEmpty()) {
            return;
        }

        binding.btnGroupInfo.setVisibility(View.VISIBLE);
        binding.btnGroupInfo.setContentDescription(getString(R.string.chat_options_title));

        binding.btnGroupInfo.setOnClickListener(v -> showDirectChatInfoDialog());
        binding.tvTitle.setOnClickListener(v -> showDirectNicknames());
    }

    private void showDirectChatInfoDialog() {
        if (otherUid == null || currentMyUid == null || conversationId == null) {
            showDirectNicknames();
            return;
        }
        boolean isHidden = com.cocotalk.application.utils.ChatVisibilityHelper
                .isHidden(this, currentMyUid, conversationId);

        String[] items = new String[]{
                getString(R.string.nickname_title),
                getString(isHidden ? R.string.action_unhide_conversation : R.string.action_hide_conversation),
                getString(iBlockedOther ? R.string.conversations_action_unblock : R.string.contacts_action_block),
                getString(R.string.action_delete_conversation)
        };

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.chat_options_title)
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        showDirectNicknames();
                    } else if (which == 1) {
                        handleHideOrUnhideInChat(isHidden);
                    } else if (which == 2) {
                        handleBlockOrUnblockInChat();
                    } else if (which == 3) {
                        confirmDeleteConversationInChat();
                    }
                })
                .show();
    }

    private void handleHideOrUnhideInChat(boolean currentlyHidden) {
        if (currentMyUid == null || conversationId == null) return;
        if (currentlyHidden) {
            pendingPinAction = () -> {
                com.cocotalk.application.utils.ChatVisibilityHelper
                        .unhideConversation(this, currentMyUid, conversationId);
                Toast.makeText(this, R.string.msg_conversation_unhidden, Toast.LENGTH_SHORT).show();
            };
            hiddenPinLauncher.launch(
                    com.cocotalk.application.ui.settings.PinLockActivity
                            .createHiddenVerifyIntent(this, currentMyUid));
            return;
        }
        if (!com.cocotalk.application.utils.ChatVisibilityHelper.hasHiddenPin(this, currentMyUid)) {
            pendingPinAction = () -> {
                com.cocotalk.application.utils.ChatVisibilityHelper
                        .hideConversation(this, currentMyUid, conversationId);
                Toast.makeText(this, R.string.msg_conversation_hidden, Toast.LENGTH_LONG).show();
            };
            hiddenPinLauncher.launch(
                    com.cocotalk.application.ui.settings.PinLockActivity
                            .createHiddenSetupIntent(this, currentMyUid));
        } else {
            com.cocotalk.application.utils.ChatVisibilityHelper
                    .hideConversation(this, currentMyUid, conversationId);
            Toast.makeText(this, R.string.msg_conversation_hidden, Toast.LENGTH_LONG).show();
        }
    }

    private void handleBlockOrUnblockInChat() {
        if (currentMyUid == null || otherUid == null) return;
        FriendRepo friendRepo = new FriendRepo();
        if (iBlockedOther) {
            friendRepo.unblockUser(currentMyUid, otherUid, new FriendRepo.CompleteCallback() {
                @Override
                public void onSuccess() {
                    Toast.makeText(ChatActivity.this, R.string.msg_user_unblocked, Toast.LENGTH_SHORT).show();
                }

                @Override
                public void onError(String message) {
                    if (message != null) Toast.makeText(ChatActivity.this, message, Toast.LENGTH_SHORT).show();
                }
            });
            return;
        }
        String displayName = title != null && !title.trim().isEmpty()
                ? title.trim() : getString(R.string.unknown_user);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.contacts_block_confirm_title)
                .setMessage(getString(R.string.contacts_block_confirm_msg, displayName))
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.contacts_action_block, (d, w) ->
                        friendRepo.blockUser(currentMyUid, otherUid, new FriendRepo.CompleteCallback() {
                            @Override
                            public void onSuccess() {
                                Toast.makeText(ChatActivity.this, R.string.msg_user_blocked, Toast.LENGTH_SHORT).show();
                            }

                            @Override
                            public void onError(String message) {
                                if (message != null) Toast.makeText(ChatActivity.this, message, Toast.LENGTH_SHORT).show();
                            }
                        }))
                .show();
    }

    private void confirmDeleteConversationInChat() {
        if (currentMyUid == null || conversationId == null) return;
        String displayName = title != null && !title.trim().isEmpty()
                ? title.trim() : getString(R.string.unknown_user);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.delete_conversation_title)
                .setMessage(getString(R.string.delete_conversation_confirm_msg, displayName))
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.action_delete_conversation, (d, w) -> {
                    com.cocotalk.application.utils.ChatVisibilityHelper
                            .deleteConversation(this, currentMyUid, conversationId);
                    com.cocotalk.application.utils.ChatVisibilityHelper
                            .setPendingUndoConversationId(conversationId);
                    finish();
                })
                .show();
    }

    /** Tiêu đề chat 1-1 = biệt danh của người kia nếu có, không thì tên thật. */
    private void refreshDirectTitle() {

        if (viewModel == null || viewModel.isGroup()) {
            return;
        }

        String nick = nicknameOf(otherUid);

        if (nick != null) {
            title = nick;
        } else if (otherRealName != null) {
            title = otherRealName;
        }

        binding.tvTitle.setText(
                title != null
                        ? title
                        : getString(R.string.unknown_user)
        );
    }

    @Nullable
    private String nicknameOf(@Nullable String uid) {

        Map<String, String> nicks = viewModel != null
                ? viewModel.getNicknames().getValue()
                : null;

        if (uid == null || nicks == null) {
            return null;
        }

        String nick = nicks.get(uid);

        return nick != null && !nick.trim().isEmpty() ? nick : null;
    }

    /** Hộp chọn: đặt biệt danh cho người kia hoặc cho chính mình. */
    private void showDirectNicknames() {

        String myUid = viewModel.getMyUid();

        String otherName = otherRealName != null
                ? otherRealName
                : (getIntent().getStringExtra(EXTRA_TITLE) != null
                ? getIntent().getStringExtra(EXTRA_TITLE)
                : getString(R.string.unknown_user));

        String myName = viewModel.getMyName() != null
                && !viewModel.getMyName().isEmpty()
                ? viewModel.getMyName()
                : getString(R.string.unknown_user);

        String[] uids = {otherUid, myUid};
        String[] realNames = {otherName, myName};
        String[] items = new String[2];

        for (int i = 0; i < 2; i++) {

            String label = i == 1
                    ? getString(R.string.group_you_suffix, realNames[i])
                    : realNames[i];

            String nick = nicknameOf(uids[i]);

            items[i] = getString(
                    R.string.nickname_list_item,
                    label,
                    nick != null ? nick : getString(R.string.nickname_none)
            );
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.nickname_title)
                .setItems(items, (d, which) -> NicknameDialog.show(
                        this,
                        realNames[which],
                        nicknameOf(uids[which]),
                        nick -> viewModel.setNickname(
                                uids[which],
                                realNames[which],
                                nick
                        )
                ))
                .show();
    }

    // ===================== CHAT NHÓM =====================

    /** Nhóm: tiêu đề = tên nhóm, dòng phụ = số thành viên, bấm tiêu đề / nút (i) → Thông tin nhóm. */
    private void setupGroup() {

        binding.btnGroupInfo.setVisibility(View.VISIBLE);

        View.OnClickListener openInfo = v ->
                GroupInfoActivity.start(this, conversationId);

        binding.btnGroupInfo.setOnClickListener(openInfo);
        binding.tvTitle.setOnClickListener(openInfo);
        binding.imgAvatar.setOnClickListener(openInfo);
        binding.tvAvatarInitial.setOnClickListener(openInfo);

        viewModel.getGroup().observe(this, this::showGroup);

        viewModel.getMemberUsers().observe(
                this,
                users -> {
                    adapter.setGroupMembers(users);
                    updateTypingIndicator();
                }
        );

        viewModel.getRemovedFromGroup().observe(this, removed -> {

            if (Boolean.TRUE.equals(removed)) {

                Toast.makeText(
                        this,
                        R.string.group_removed_msg,
                        Toast.LENGTH_SHORT
                ).show();

                finish();
            }
        });
    }

    private void showGroup(@Nullable Conversation group) {

        if (group == null) {
            return;
        }

        if (group.getGroupName() != null
                && !group.getGroupName().isEmpty()) {

            title = group.getGroupName();

            binding.tvTitle.setText(title);
        }

        AvatarUtils.bind(
                binding.tvAvatarInitial,
                binding.imgAvatar,
                title,
                group.getGroupAvatar()
        );

        binding.viewOnline.setVisibility(View.GONE);

        binding.tvStatus.setVisibility(View.VISIBLE);

        binding.tvStatus.setTextColor(
                ContextCompat.getColor(
                        this,
                        R.color.md_on_surface_variant
                )
        );

        int memberCount = group.getMembers() != null
                ? group.getMembers().size()
                : 0;
        binding.tvStatus.setText(
                getResources().getQuantityString(
                        R.plurals.group_member_count,
                        memberCount,
                        memberCount
                )
        );
    }

    /** Nhóm: uid người đang nhập gần nhất (khác mình, chưa hết hạn), null nếu không có. */
    @Nullable
    private String typingUidInGroup() {

        Map<String, Long> typing = viewModel.getTypingAt().getValue();

        if (typing == null) {
            return null;
        }

        long now = System.currentTimeMillis();

        for (Map.Entry<String, Long> e : typing.entrySet()) {

            if (e.getKey().equals(viewModel.getMyUid())
                    || e.getValue() == null) {
                continue;
            }

            if (now - e.getValue() < ChatRepo.TYPING_TIMEOUT_MS) {
                return e.getKey();
            }
        }

        return null;
    }

    // ===================== ZEGO CLOUD CALL =====================
    private void setupZegoCallButtons(
            String otherUid,
            String otherName,
            String type) {

        // Chỉ hỗ trợ cuộc gọi cá nhân 1-1
        if (!Constants.CONVERSATION_TYPE_DIRECT.equals(type)
                || otherUid == null
                || otherUid.trim().isEmpty()) {

            binding.callVoiceContainer.setVisibility(View.GONE);

            binding.callVideoContainer.setVisibility(View.GONE);

            return;
        }

        String displayName =
                otherName == null || otherName.trim().isEmpty()
                        ? otherUid
                        : otherName;

        // Sử dụng Firebase UID làm Zego userID
        List<ZegoUIKitUser> invitees =
                Collections.singletonList(
                        new ZegoUIKitUser(otherUid, displayName)
                );

        // ==================== GỌI THOẠI ====================

        binding.btnVoiceCall.setIsVideoCall(false);

        binding.btnVoiceCall.setInvitees(invitees);

        binding.btnVoiceCall.setOnClickListener(
                (errorCode, errorMessage, errorInvitees) -> {

                    if (errorCode == 0
                            && (errorInvitees == null
                            || errorInvitees.isEmpty())) {

                        CallHistoryManager.startOutgoing(
                                ZegoCallManager.getCurrentUserId(),
                                otherUid,
                                Constants.CALL_TYPE_VOICE
                        );

                        Log.d(
                                "CallHistory",
                                "Voice invitation sent"
                        );

                    } else {

                        Log.e(
                                "CallHistory",
                                "Voice invitation failed: "
                                        + errorCode
                                        + " - "
                                        + errorMessage
                        );
                    }
                }
        );

        // ==================== GỌI VIDEO ====================

        binding.btnVideoCall.setIsVideoCall(true);

        binding.btnVideoCall.setInvitees(invitees);

        binding.btnVideoCall.setOnClickListener(
                (errorCode, errorMessage, errorInvitees) -> {

                    if (errorCode == 0
                            && (errorInvitees == null
                            || errorInvitees.isEmpty())) {

                        CallHistoryManager.startOutgoing(
                                ZegoCallManager.getCurrentUserId(),
                                otherUid,
                                Constants.CALL_TYPE_VIDEO
                        );

                        Log.d(
                                "CallHistory",
                                "Video invitation sent"
                        );

                    } else {

                        Log.e(
                                "CallHistory",
                                "Video invitation failed: "
                                        + errorCode
                                        + " - "
                                        + errorMessage
                        );
                    }
                }
        );
    }

    private void showOtherUser(@Nullable User user) {

        adapter.setOtherUser(user);

        if (user == null) {
            otherUserDeleted = true;
            binding.tvStatus.setVisibility(View.GONE);
            binding.viewOnline.setVisibility(View.GONE);
            refreshChatRestrictionUi();
            return;
        }

        otherUserDeleted = false;
        refreshChatRestrictionUi();

        if (user.getDisplayName() != null
                && !user.getDisplayName().trim().isEmpty()) {
            otherRealName = user.getDisplayName();
        } else if (user.getPhone() != null) {
            otherRealName = PhoneUtils.formatDisplayPhone(user.getPhone());
        }

        refreshDirectTitle();

        AvatarUtils.bind(
                binding.tvAvatarInitial,
                binding.imgAvatar,
                title,
                user.getAvatarUrl()
        );

        if (otherBlockedMe) {
            binding.tvStatus.setVisibility(View.GONE);
            binding.viewOnline.setVisibility(View.GONE);
            return;
        }

        binding.tvStatus.setVisibility(View.VISIBLE);

        binding.viewOnline.setVisibility(
                user.isOnline() ? View.VISIBLE : View.GONE
        );

        if (user.isOnline()) {

            binding.tvStatus.setText(R.string.status_online);

            binding.tvStatus.setTextColor(
                    ContextCompat.getColor(
                            this,
                            R.color.status_online_text
                    )
            );

        } else if (user.getLastSeen() > 0) {

            binding.tvStatus.setText(
                    getString(
                            R.string.status_last_seen,
                            TimeUtils.formatConversationTime(
                                    this,
                                    user.getLastSeen()
                            )
                    )
            );

            binding.tvStatus.setTextColor(
                    ContextCompat.getColor(
                            this,
                            R.color.md_on_surface_variant
                    )
            );

        } else {

            binding.tvStatus.setVisibility(View.GONE);
        }
    }

    // ===================== DANH SÁCH TIN NHẮN =====================

    private void setupMessageList(@NonNull String myUid) {

        adapter = new MessageAdapter(myUid);

        layoutManager = new LinearLayoutManager(this);

        // Tin mới nằm sát ô nhập
        layoutManager.setStackFromEnd(true);

        binding.rvMessages.setLayoutManager(layoutManager);

        binding.rvMessages.setAdapter(adapter);

        // Nhấn giữ một tin → menu sao chép / ghim / thu hồi
        adapter.setOnMessageActionListener(this::showMessageActions);
    }

    // ===================== Ô NHẬP TIN =====================

    private void setupInputBar() {

        updateSendButton(false);

        // Bấm Enter là gửi
        // Ô nhập vẫn tự xuống dòng khi tin dài
        binding.edtMessage.setRawInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        );

        binding.edtMessage.setImeOptions(
                EditorInfo.IME_ACTION_SEND
        );

        binding.edtMessage.setOnEditorActionListener(
                (v, actionId, event) -> {

                    boolean enterKey = event != null
                            && event.getKeyCode()
                            == KeyEvent.KEYCODE_ENTER;

                    if (actionId == EditorInfo.IME_ACTION_SEND
                            || enterKey) {

                        if (event == null
                                || event.getAction()
                                == KeyEvent.ACTION_DOWN) {

                            sendCurrentText();
                        }

                        return true;
                    }

                    return false;
                }
        );

        binding.edtMessage.setOnKeyListener(
                (v, keyCode, event) -> {

                    if (keyCode == KeyEvent.KEYCODE_ENTER) {

                        if (event.getAction()
                                == KeyEvent.ACTION_DOWN) {

                            sendCurrentText();
                        }

                        return true;
                    }

                    return false;
                }
        );

        binding.edtMessage.addTextChangedListener(
                new TextWatcher() {

                    private boolean enterTyped;

                    @Override
                    public void beforeTextChanged(
                            CharSequence s,
                            int start,
                            int count,
                            int after) {
                    }

                    @Override
                    public void onTextChanged(
                            CharSequence s,
                            int start,
                            int before,
                            int count) {

                        // Một số bàn phím gửi Enter
                        // dưới dạng ký tự xuống dòng
                        enterTyped = count == 1
                                && before == 0
                                && start < s.length()
                                && s.charAt(start) == '\n';
                    }

                    @Override
                    public void afterTextChanged(Editable s) {

                        if (enterTyped) {

                            enterTyped = false;

                            int idx = s.toString()
                                    .lastIndexOf('\n');

                            if (idx >= 0) {
                                s.delete(idx, idx + 1);
                            }

                            binding.edtMessage.post(
                                    ChatActivity.this::sendCurrentText
                            );

                            return;
                        }

                        boolean hasText =
                                s.toString().trim().length() > 0;

                        updateSendButton(hasText);

                        if (viewModel != null) {

                            if (hasText) {
                                viewModel.onUserTyping();
                            } else {
                                viewModel.stopTyping();
                            }
                        }
                    }
                }
        );

        // Ô trống → nút like
        // Có chữ → nút gửi
        binding.btnSend.setOnClickListener(v -> {

            String text = binding.edtMessage.getText() != null
                    ? binding.edtMessage.getText()
                    .toString().trim()
                    : "";

            if (text.isEmpty()) {

                viewModel.sendText("\uD83D\uDC4D");

            } else {

                sendCurrentText();
            }
        });

        binding.btnAttach.setOnClickListener(v ->
                showAttachmentMenu()
        );

        // Chọn ảnh từ thiết bị
        binding.btnImage.setOnClickListener(v ->

                imagePicker.launch(
                        new String[]{"image/*"}
                )
        );
    }

    private void sendCurrentText() {

        String text = binding.edtMessage.getText() != null
                ? binding.edtMessage.getText().toString().trim()
                : "";

        if (text.isEmpty()) {
            return;
        }

        viewModel.sendText(text);

        binding.edtMessage.setText("");
    }

    private void updateSendButton(boolean hasText) {

        binding.btnSend.setImageResource(
                hasText
                        ? R.drawable.ic_send
                        : R.drawable.ic_thumb_up
        );

        binding.btnSend.setContentDescription(
                getString(
                        hasText
                                ? R.string.cd_send
                                : R.string.cd_like
                )
        );
    }

    /** Người 3 gọi hàm này sau khi upload xong để gửi tin media. */
    public ChatViewModel getChatViewModel() {
        return viewModel;
    }

    // ===================== CLOUDINARY MEDIA =====================

    // Hàm lấy tên file
    private String getFileName(@NonNull Uri uri) {

        String fileName = "unknown_file";

        try (Cursor cursor = getContentResolver().query(
                uri, null, null, null, null)) {

            if (cursor != null && cursor.moveToFirst()) {

                int index = cursor.getColumnIndex(
                        OpenableColumns.DISPLAY_NAME
                );

                // CHỈNH SỬA 1:
                // Kiểm tra tên file không bị null
                if (index >= 0 && !cursor.isNull(index)) {

                    fileName = cursor.getString(index);
                }
            }

        } catch (Exception e) {

            Log.e(
                    "MediaFile",
                    "Cannot get file name",
                    e
            );
        }

        return fileName;
    }

    // Hàm lấy dung lượng file
    private long getFileSize(@NonNull Uri uri) {

        long fileSize = 0;

        try (Cursor cursor = getContentResolver().query(
                uri, null, null, null, null)) {

            if (cursor != null && cursor.moveToFirst()) {

                int index = cursor.getColumnIndex(
                        OpenableColumns.SIZE
                );

                if (index >= 0 && !cursor.isNull(index)) {

                    fileSize = cursor.getLong(index);
                }
            }

        } catch (Exception e) {

            Log.e(
                    "MediaFile",
                    "Cannot get file size",
                    e
            );
        }

        return fileSize;
    }

    // Upload và gửi ảnh
    private void uploadImage(@NonNull Uri uri) {

        uploadMedia(
                uri,
                "image",
                Constants.MSG_TYPE_IMAGE
        );
    }

    // Upload và gửi video
    private void uploadVideo(@NonNull Uri uri) {

        uploadMedia(
                uri,
                "video",
                Constants.MSG_TYPE_VIDEO
        );
    }

    // Upload và gửi file
    private void uploadFile(@NonNull Uri uri) {

        uploadMedia(
                uri,
                "raw",
                Constants.MSG_TYPE_FILE
        );
    }

    private void showAttachmentMenu() {

        String[] options = {
                getString(R.string.attach_option_image),
                getString(R.string.attach_option_video),
                getString(R.string.attach_option_file)
        };

        new AlertDialog.Builder(this)
                .setTitle(R.string.attach_dialog_title)
                .setItems(options, (dialog, which) -> {

                    switch (which) {

                        case 0:
                            imagePicker.launch(
                                    new String[]{"image/*"}
                            );
                            break;

                        case 1:
                            videoPicker.launch(
                                    new String[]{"video/*"}
                            );
                            break;

                        case 2:
                            filePicker.launch(
                                    new String[]{"*/*"}
                            );
                            break;
                    }
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    private long getVideoDuration(@NonNull Uri uri) {

        MediaMetadataRetriever retriever =
                new MediaMetadataRetriever();

        try {

            retriever.setDataSource(this, uri);

            String duration = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_DURATION
            );

            if (duration != null) {
                return Long.parseLong(duration);
            }

        } catch (Exception e) {

            Log.e("MediaFile",
                    "Cannot get video duration", e);

        } finally {

            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }

        return 0L;
    }

    private void uploadMedia(
            @NonNull Uri uri,
            @NonNull String resourceType,
            @NonNull String messageType
    ) {

        CloudinaryManager.init(getApplicationContext());

        // Giữ quyền đọc file khi Cloudinary upload bất đồng bộ
        try {
            getContentResolver().takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
            );
        } catch (SecurityException e) {
            Log.w("MediaUpload", "Cannot persist URI permission", e);
        }

        final String fileName = getFileName(uri);
        final long fileSize = getFileSize(uri);

        String mimeType = getContentResolver().getType(uri);

        final String fileType = mimeType != null
                ? mimeType
                : "application/octet-stream";

        final long duration =
                Constants.MSG_TYPE_VIDEO.equals(messageType)
                        ? getVideoDuration(uri)
                        : 0L;

        Toast.makeText(
                this,
                getString(R.string.upload_in_progress, fileName),
                Toast.LENGTH_SHORT
        ).show();

        // Không cho chọn thêm media khi đang upload
        binding.btnImage.setEnabled(false);
        binding.btnAttach.setEnabled(false);

        Log.d("MEDIA_UPLOAD",
                "File name: " + fileName
                        + " | MIME: " + fileType
                        + " | Resource type: " + resourceType
                        + " | Size: " + fileSize);

        CloudinaryManager.upload(
                uri,
                resourceType,
                new CloudinaryManager.UploadListener() {

                    @Override
                    public void onSuccess(String url) {

                        runOnUiThread(() -> {

                            releaseMediaPermission(uri);

                            if (isDestroyed() || isFinishing()) {
                                return;
                            }

                            binding.btnImage.setEnabled(true);
                            binding.btnAttach.setEnabled(true);

                            if (url == null || url.trim().isEmpty()) {

                                Toast.makeText(
                                        ChatActivity.this,
                                        R.string.upload_no_url,
                                        Toast.LENGTH_SHORT
                                ).show();

                                return;
                            }

                            // Tạo dữ liệu đính kèm
                            Attachment attachment = new Attachment(
                                    url,
                                    fileName,
                                    fileType,
                                    fileSize
                            );

                            attachment.setDuration(duration);

                            // Tạo tin nhắn
                            Message message = new Message();

                            message.setType(messageType);
                            message.setText("");

                            message.getAttachments().add(
                                    attachment
                            );

                            // Gửi tin nhắn lên Firestore
                            viewModel.sendMessage(
                                    message,
                                    ChatRepo.previewFor(
                                            ChatActivity.this,
                                            message
                                    )
                            );

                            Toast.makeText(
                                    ChatActivity.this,
                                    getString(R.string.upload_done, fileName),
                                    Toast.LENGTH_SHORT
                            ).show();
                        });
                    }

                    @Override
                    public void onError(String error) {

                        runOnUiThread(() -> {

                            releaseMediaPermission(uri);

                            if (isDestroyed() || isFinishing()) {
                                return;
                            }

                            binding.btnImage.setEnabled(true);
                            binding.btnAttach.setEnabled(true);

                            Log.e("MediaUpload", error);

                            Toast.makeText(
                                    ChatActivity.this,
                                    getString(R.string.upload_failed, error),
                                    Toast.LENGTH_LONG
                            ).show();
                        });
                    }
                }
        );
    }

    private void releaseMediaPermission(Uri uri) {

        try {
            getContentResolver().releasePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
            );
        } catch (SecurityException ignored) {
        }
    }


}
