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
import com.cocotalk.application.ui.profile.UserProfileActivity;
import com.cocotalk.application.utils.PhoneUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.cocotalk.application.notification.MessageNotifier;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Collections;
import java.util.Map;

import com.zegocloud.uikit.service.defines.ZegoUIKitUser;


public class ChatActivity extends AppCompatActivity {

    public static final String EXTRA_CONVERSATION_ID = "extra_conversation_id";
    public static final String EXTRA_CONVERSATION_TYPE = "extra_conversation_type";
    public static final String EXTRA_MEMBERS = "extra_members";
    public static final String EXTRA_OTHER_UID = "extra_other_uid";
    public static final String EXTRA_TITLE = "extra_title";
    public static final String EXTRA_AVATAR_URL = "extra_avatar_url";
    private static final String EXTRA_PIN_VERIFIED = "extra_pin_verified";
    private static final String STATE_PIN_PENDING = "state_pin_pending";

    private ActivityChatBinding binding;
    private ChatViewModel viewModel;
    private MessageAdapter adapter;
    private LinearLayoutManager layoutManager;
    private String title;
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
    private boolean pinPending;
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

    private final ActivityResultLauncher<Intent> openHiddenLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() == RESULT_OK) {
                            pinPending = false;
                            getIntent().putExtra(EXTRA_PIN_VERIFIED, true);
                            recreate();
                        } else {
                            finish();
                        }
                    }
            );

    private final ActivityResultLauncher<String[]> imagePicker =
            registerForActivityResult(
                    new ActivityResultContracts.OpenDocument(),
                    uri -> {
                        if (uri != null) {
                            uploadImage(uri);
                        }
                    }
            );

    private final ActivityResultLauncher<String[]> videoPicker =
            registerForActivityResult(
                    new ActivityResultContracts.OpenDocument(),
                    uri -> {
                        if (uri != null) {
                            uploadVideo(uri);
                        }
                    }
            );

    private final ActivityResultLauncher<String[]> filePicker =
            registerForActivityResult(
                    new ActivityResultContracts.OpenDocument(),
                    uri -> {
                        if (uri != null) {
                            uploadFile(uri);
                        }
                    }
            );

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

        if (requireHiddenPin(savedInstanceState)) return;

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

        setupSearchBar();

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

            displayedMessages = list;
            runSearch(false);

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

    private boolean requireHiddenPin(@Nullable Bundle savedInstanceState) {
        String uid = SampleData.ENABLED ? SampleData.MY_UID : new AuthRepo().getCurrentUid();
        String id = getIntent().getStringExtra(EXTRA_CONVERSATION_ID);
        if (uid == null || getIntent().getBooleanExtra(EXTRA_PIN_VERIFIED, false)
                || !com.cocotalk.application.utils.ChatVisibilityHelper.isHidden(this, uid, id)) {
            return false;
        }
        boolean alreadyAsking = savedInstanceState != null
                && savedInstanceState.getBoolean(STATE_PIN_PENDING, false);
        pinPending = true;
        if (!alreadyAsking) {
            openHiddenLauncher.launch(com.cocotalk.application.ui.settings.PinLockActivity
                    .createHiddenVerifyIntent(this, uid));
        }
        return true;
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_PIN_PENDING, pinPending);
    }

    @Override
    protected void onPause() {

        super.onPause();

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

        finishVoiceRecording(false);
        voiceHandler.removeCallbacksAndMessages(null);
        if (adapter != null) {
            adapter.releaseAudio();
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

        binding.callVoiceContainer.setVisibility(restricted ? View.GONE : View.VISIBLE);
        binding.callVideoContainer.setVisibility(restricted ? View.GONE : View.VISIBLE);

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

    private final Runnable typingRecheck =
            this::updateTypingIndicator;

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

        MessageNotifier.setActiveConversation(conversationId);
        MessageNotifier.cancel(this, conversationId);

        if (viewModel != null) {
            viewModel.markAsRead();
        }
    }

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
            actions.add(() -> {
                if (m.isPinned()) viewModel.setPinned(m, false);
                else pinWithLimit(m);
            });
        }

        if (!text) {
            labels.add(getString(R.string.action_show_time));
            actions.add(() -> adapter.toggleTime(m));
        }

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

    private static final int MAX_PINNED = 3;

    @NonNull
    private List<Message> pinnedMessages(@Nullable List<Message> list) {
        List<Message> out = new ArrayList<>();
        if (list == null) return out;
        for (Message m : list) {
            if (m.isPinned() && !m.isRecalled()) out.add(m);
        }
        Collections.sort(out, (x, y) -> Long.compare(y.getPinnedAt(), x.getPinnedAt()));
        return out;
    }

    private void pinWithLimit(@NonNull Message m) {
        List<Message> pinned = pinnedMessages(displayedMessages);
        if (pinned.size() < MAX_PINNED) {
            viewModel.setPinned(m, true);
            return;
        }
        String[] items = new String[pinned.size()];
        for (int i = 0; i < pinned.size(); i++) {
            Message p = pinned.get(i);
            items[i] = pinnedSenderName(p) + ": " + ChatRepo.previewFor(this, p);
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.pinned_limit_choose, MAX_PINNED))
                .setItems(items, (d, which) -> {
                    viewModel.setPinned(pinned.get(which), false);
                    viewModel.setPinned(m, true);
                    Toast.makeText(this, R.string.pinned_replaced, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    @NonNull
    private String pinnedSenderName(@NonNull Message m) {
        String uid = m.getSenderId();
        if (uid == null || uid.isEmpty()) return getString(R.string.unknown_user);
        if (viewModel != null && uid.equals(viewModel.getMyUid())) return getString(R.string.pinned_sender_you);
        String nick = nicknameOf(uid);
        if (nick != null) return nick;
        if (viewModel != null && viewModel.isGroup()) {
            Map<String, User> users = viewModel.getMemberUsers().getValue();
            User u = users != null ? users.get(uid) : null;
            if (u != null && u.getDisplayName() != null && !u.getDisplayName().trim().isEmpty()) {
                return u.getDisplayName().trim();
            }
            return getString(R.string.unknown_user);
        }
        if (otherRealName != null) return otherRealName;
        return title != null ? title : getString(R.string.unknown_user);
    }

    private void scrollToMessage(@NonNull Message m) {
        int pos = adapter.positionOf(m.getMessageId());
        if (pos >= 0) {
            layoutManager.scrollToPositionWithOffset(pos, binding.rvMessages.getHeight() / 3);
        }
    }

    private void setPinnedListExpanded(boolean expanded) {
        binding.pinnedList.setVisibility(expanded ? View.VISIBLE : View.GONE);
        binding.imgPinnedExpand.setRotation(expanded ? 180f : 0f);
        binding.btnUnpin.setVisibility(expanded ? View.GONE : View.VISIBLE);
    }

    private void updatePinnedBar(@Nullable List<Message> list) {

        List<Message> pinned = pinnedMessages(list);
        if (pinned.size() > MAX_PINNED) pinned = new ArrayList<>(pinned.subList(0, MAX_PINNED));

        if (pinned.isEmpty()) {
            binding.pinnedBar.setVisibility(View.GONE);
            setPinnedListExpanded(false);
            return;
        }

        final Message target = pinned.get(0);
        int count = pinned.size();
        boolean multiple = count > 1;

        binding.pinnedBar.setVisibility(View.VISIBLE);
        binding.tvPinnedTitle.setText(multiple
                ? getString(R.string.pinned_message_title_count, count)
                : getString(R.string.pinned_message_title));
        binding.tvPinnedText.setText(pinnedSenderName(target) + ": " + ChatRepo.previewFor(this, target));
        binding.imgPinnedExpand.setVisibility(multiple ? View.VISIBLE : View.GONE);

        binding.pinnedList.removeAllViews();
        for (Message m : pinned) {
            com.cocotalk.application.databinding.ItemPinnedMessageBinding row =
                    com.cocotalk.application.databinding.ItemPinnedMessageBinding.inflate(
                            getLayoutInflater(), binding.pinnedList, false);
            row.tvPinnedSender.setText(pinnedSenderName(m));
            row.tvPinnedPreview.setText(ChatRepo.previewFor(this, m));
            row.getRoot().setOnClickListener(v -> {
                setPinnedListExpanded(false);
                scrollToMessage(m);
            });
            row.btnUnpinItem.setOnClickListener(v -> viewModel.setPinned(m, false));
            binding.pinnedList.addView(row.getRoot());
        }
        if (!multiple) setPinnedListExpanded(false);
        else setPinnedListExpanded(binding.pinnedList.getVisibility() == View.VISIBLE);

        binding.pinnedBar.setOnClickListener(v -> {
            if (multiple) {
                setPinnedListExpanded(binding.pinnedList.getVisibility() != View.VISIBLE);
            } else {
                scrollToMessage(target);
            }
        });

        binding.btnUnpin.setOnClickListener(v -> viewModel.setPinned(target, false));
    }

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

        binding.edtMessage.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) hideStickerPanel();
        });
        binding.edtMessage.setOnClickListener(v -> hideStickerPanel());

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

    private void setupDirectNicknames() {

        if (otherUid == null || otherUid.trim().isEmpty()) {
            return;
        }

        binding.btnGroupInfo.setVisibility(View.VISIBLE);
        binding.btnGroupInfo.setContentDescription(getString(R.string.cd_chat_info));
        binding.btnGroupInfo.setOnClickListener(v -> openChatInfo());

        View.OnClickListener openProfile = v -> openOtherProfile();
        binding.tvTitle.setOnClickListener(openProfile);
        binding.tvStatus.setOnClickListener(openProfile);
        binding.tvAvatarInitial.setOnClickListener(openProfile);
        binding.imgAvatar.setOnClickListener(openProfile);
    }

    private void openChatInfo() {
        if (otherUid == null || conversationId == null) return;
        chatInfoLauncher.launch(ChatInfoActivity.createIntent(this, conversationId, otherUid, title,
                getIntent().getStringExtra(EXTRA_AVATAR_URL)));
    }

    private void openOtherProfile() {
        if (otherUid == null || otherUid.trim().isEmpty()) return;
        UserProfileActivity.start(this, otherUid, true);
    }

    @Nullable
    private List<Message> displayedMessages;
    private final List<String> searchMatches = new ArrayList<>();
    private int searchIndex = -1;

    private final ActivityResultLauncher<Intent> chatInfoLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        Intent data = result.getData();
                        if (result.getResultCode() != RESULT_OK || data == null) return;
                        String action = data.getStringExtra(ChatInfoActivity.EXTRA_RESULT_ACTION);
                        if (ChatInfoActivity.ACTION_SEARCH.equals(action)) {
                            openSearchBar();
                        } else if (ChatInfoActivity.ACTION_DELETED.equals(action)) {
                            finish();
                        } else if (ConversationInfoUi.ACTION_JUMP.equals(action)) {
                            int pos = adapter.positionOf(data.getStringExtra(ConversationInfoUi.EXTRA_MESSAGE_ID));
                            if (pos >= 0) {
                                binding.rvMessages.post(() -> layoutManager.scrollToPositionWithOffset(
                                        pos, binding.rvMessages.getHeight() / 3));
                            }
                        }
                    }
            );

    private final OnBackPressedCallback searchBackCallback = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            closeSearchBar();
        }
    };

    private void setupSearchBar() {
        binding.edtSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) { }

            @Override
            public void afterTextChanged(Editable s) {
                runSearch(true);
            }
        });
        binding.edtSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideSearchKeyboard();
                return true;
            }
            return false;
        });
        binding.btnSearchPrev.setOnClickListener(v -> moveSearch(-1));
        binding.btnSearchNext.setOnClickListener(v -> moveSearch(1));
        binding.btnSearchClose.setOnClickListener(v -> closeSearchBar());
        getOnBackPressedDispatcher().addCallback(this, searchBackCallback);
    }

    private void openSearchBar() {
        hideStickerPanel();
        binding.searchBar.setVisibility(View.VISIBLE);
        searchBackCallback.setEnabled(true);
        binding.edtSearch.requestFocus();
        binding.edtSearch.post(() -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(binding.edtSearch, InputMethodManager.SHOW_IMPLICIT);
        });
        runSearch(true);
    }

    private void closeSearchBar() {
        hideSearchKeyboard();
        binding.searchBar.setVisibility(View.GONE);
        searchBackCallback.setEnabled(false);
        binding.edtSearch.setText("");
        searchMatches.clear();
        searchIndex = -1;
    }

    private void hideSearchKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(binding.edtSearch.getWindowToken(), 0);
        binding.edtSearch.clearFocus();
    }

    @NonNull
    private static String normalizeForSearch(@Nullable String text) {
        if (text == null) return "";
        String s = java.text.Normalizer.normalize(text.trim(), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd').replace('Đ', 'D');
        return s.toLowerCase(java.util.Locale.ROOT);
    }

    private void runSearch(boolean jumpToNewest) {
        if (binding == null || binding.searchBar.getVisibility() != View.VISIBLE) return;
        String query = normalizeForSearch(binding.edtSearch.getText() != null
                ? binding.edtSearch.getText().toString() : "");
        String previous = searchIndex >= 0 && searchIndex < searchMatches.size()
                ? searchMatches.get(searchIndex) : null;
        searchMatches.clear();
        if (!query.isEmpty() && displayedMessages != null) {
            for (Message m : displayedMessages) {
                if (m == null || m.isRecalled() || m.getText() == null) continue;
                String type = m.getType();
                if (type != null && !Constants.MSG_TYPE_TEXT.equals(type)) continue;
                if (normalizeForSearch(m.getText()).contains(query)) searchMatches.add(m.getMessageId());
            }
        }
        if (searchMatches.isEmpty()) {
            searchIndex = -1;
            updateSearchCount(query.isEmpty());
            return;
        }
        if (!jumpToNewest && previous != null && searchMatches.contains(previous)) {
            searchIndex = searchMatches.indexOf(previous);
            updateSearchCount(false);
            return;
        }
        searchIndex = searchMatches.size() - 1;
        updateSearchCount(false);
        scrollToSearchMatch();
    }

    private void moveSearch(int delta) {
        if (searchMatches.isEmpty()) return;
        int next = searchIndex + delta;
        if (next < 0 || next >= searchMatches.size()) return;
        searchIndex = next;
        hideSearchKeyboard();
        updateSearchCount(false);
        scrollToSearchMatch();
    }

    private void updateSearchCount(boolean emptyQuery) {
        boolean has = !searchMatches.isEmpty();
        if (emptyQuery) {
            binding.tvSearchCount.setText("");
        } else if (!has) {
            binding.tvSearchCount.setText(R.string.chat_search_no_result);
        } else {
            binding.tvSearchCount.setText(getString(R.string.chat_search_count,
                    searchIndex + 1, searchMatches.size()));
        }
        boolean canPrev = has && searchIndex > 0;
        boolean canNext = has && searchIndex < searchMatches.size() - 1;
        binding.btnSearchPrev.setEnabled(canPrev);
        binding.btnSearchPrev.setAlpha(canPrev ? 1f : 0.35f);
        binding.btnSearchNext.setEnabled(canNext);
        binding.btnSearchNext.setAlpha(canNext ? 1f : 0.35f);
    }

    private void scrollToSearchMatch() {
        if (searchIndex < 0 || searchIndex >= searchMatches.size()) return;
        int pos = adapter.positionOf(searchMatches.get(searchIndex));
        if (pos < 0) return;
        layoutManager.scrollToPositionWithOffset(pos, binding.rvMessages.getHeight() / 3);
        binding.rvMessages.postDelayed(() -> {
            if (binding == null) return;
            View row = layoutManager.findViewByPosition(pos);
            if (row == null) return;
            row.animate().cancel();
            row.setAlpha(1f);
            row.animate().alpha(0.3f).setDuration(160).withEndAction(() ->
                    row.animate().alpha(1f).setDuration(260).start()).start();
        }, 150);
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

    private void setupGroup() {

        binding.btnGroupInfo.setVisibility(View.VISIBLE);

        View.OnClickListener openInfo = v ->
                chatInfoLauncher.launch(GroupInfoActivity.createIntent(this, conversationId));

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

    private void setupZegoCallButtons(
            String otherUid,
            String otherName,
            String type) {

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

        List<ZegoUIKitUser> invitees =
                Collections.singletonList(
                        new ZegoUIKitUser(otherUid, displayName)
                );

        binding.btnVoiceCall.setIsVideoCall(false);

        binding.btnVoiceCall.setInvitees(invitees);
        binding.btnVoiceCall.setResourceID(Constants.ZEGO_PUSH_RESOURCE_ID);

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

        binding.btnVideoCall.setIsVideoCall(true);

        binding.btnVideoCall.setInvitees(invitees);
        binding.btnVideoCall.setResourceID(Constants.ZEGO_PUSH_RESOURCE_ID);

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

    private void setupMessageList(@NonNull String myUid) {

        adapter = new MessageAdapter(myUid);

        layoutManager = new LinearLayoutManager(this);

        layoutManager.setStackFromEnd(true);

        binding.rvMessages.setLayoutManager(layoutManager);

        binding.rvMessages.setAdapter(adapter);

        adapter.setOnMessageActionListener(this::showMessageActions);
    }

    private void setupInputBar() {

        updateSendButton(false);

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

    public ChatViewModel getChatViewModel() {
        return viewModel;
    }

    private String getFileName(@NonNull Uri uri) {

        String fileName = "unknown_file";

        try (Cursor cursor = getContentResolver().query(
                uri, null, null, null, null)) {

            if (cursor != null && cursor.moveToFirst()) {

                int index = cursor.getColumnIndex(
                        OpenableColumns.DISPLAY_NAME
                );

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

    private void uploadImage(@NonNull Uri uri) {

        uploadMedia(
                uri,
                "image",
                Constants.MSG_TYPE_IMAGE
        );
    }

    private void uploadVideo(@NonNull Uri uri) {

        uploadMedia(
                uri,
                "video",
                Constants.MSG_TYPE_VIDEO
        );
    }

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
                getString(R.string.attach_option_file),
                getString(R.string.attach_option_voice),
                getString(R.string.attach_option_location)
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

                        case 3:
                            requestVoiceRecording();
                            break;

                        case 4:
                            requestShareLocation();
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

                            Attachment attachment = new Attachment(
                                    url,
                                    fileName,
                                    fileType,
                                    fileSize
                            );

                            attachment.setDuration(duration);

                            Message message = new Message();

                            message.setType(messageType);
                            message.setText("");

                            message.getAttachments().add(
                                    attachment
                            );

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

    private static final long VOICE_MAX_MS = 5 * 60 * 1000L;

    @Nullable
    private android.media.MediaRecorder voiceRecorder;
    @Nullable
    private java.io.File voiceFile;
    private long voiceStartedAt;
    @Nullable
    private AlertDialog voiceDialog;
    private final android.os.Handler voiceHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());

    private final ActivityResultLauncher<String> audioPermissionLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.RequestPermission(),
                    granted -> {
                        if (granted) {
                            startVoiceRecording();
                        } else {
                            Toast.makeText(this, R.string.voice_permission_denied, Toast.LENGTH_LONG).show();
                        }
                    }
            );

    private void requestVoiceRecording() {
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
                == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            startVoiceRecording();
        } else {
            audioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO);
        }
    }

    @SuppressWarnings("deprecation")
    private void startVoiceRecording() {
        if (voiceRecorder != null) return;
        try {
            voiceFile = java.io.File.createTempFile("voice_", ".m4a", getCacheDir());
            android.media.MediaRecorder recorder =
                    android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
                            ? new android.media.MediaRecorder(this)
                            : new android.media.MediaRecorder();
            recorder.setAudioSource(android.media.MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioEncodingBitRate(64000);
            recorder.setAudioSamplingRate(44100);
            recorder.setMaxDuration((int) VOICE_MAX_MS);
            recorder.setOutputFile(voiceFile.getAbsolutePath());
            recorder.setOnInfoListener((mr, what, extra) -> {
                if (what == android.media.MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) {
                    finishVoiceRecording(true);
                }
            });
            recorder.prepare();
            recorder.start();
            voiceRecorder = recorder;
            voiceStartedAt = android.os.SystemClock.elapsedRealtime();
        } catch (Exception e) {
            Log.e("VoiceMessage", "Cannot start recording", e);
            releaseVoiceRecorder();
            deleteVoiceFile();
            Toast.makeText(this, R.string.voice_record_failed, Toast.LENGTH_SHORT).show();
            return;
        }

        voiceDialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.voice_recording_title)
                .setMessage(getString(R.string.voice_recording_time, "00:00"))
                .setCancelable(false)
                .setPositiveButton(R.string.voice_send, (d, w) -> finishVoiceRecording(true))
                .setNegativeButton(R.string.btn_cancel, (d, w) -> finishVoiceRecording(false))
                .show();
        voiceHandler.post(voiceTicker);
    }

    private final Runnable voiceTicker = new Runnable() {
        @Override
        public void run() {
            if (voiceRecorder == null || voiceDialog == null) return;
            long elapsed = android.os.SystemClock.elapsedRealtime() - voiceStartedAt;
            voiceDialog.setMessage(getString(R.string.voice_recording_time,
                    com.cocotalk.application.utils.MediaFileUtils.formatDuration(elapsed)));
            voiceHandler.postDelayed(this, 500);
        }
    };

    private void finishVoiceRecording(boolean send) {
        voiceHandler.removeCallbacks(voiceTicker);
        if (voiceDialog != null) {
            if (voiceDialog.isShowing()) voiceDialog.dismiss();
            voiceDialog = null;
        }
        if (voiceRecorder == null) return;
        long duration = android.os.SystemClock.elapsedRealtime() - voiceStartedAt;
        boolean ok = true;
        try {
            voiceRecorder.stop();
        } catch (RuntimeException e) {
            ok = false;
        }
        releaseVoiceRecorder();

        java.io.File file = voiceFile;
        voiceFile = null;
        if (!send || file == null) {
            if (file != null) file.delete();
            return;
        }
        if (!ok || duration < 1000) {
            file.delete();
            Toast.makeText(this, R.string.voice_too_short, Toast.LENGTH_SHORT).show();
            return;
        }
        uploadVoice(file, duration);
    }

    private void releaseVoiceRecorder() {
        if (voiceRecorder != null) {
            try {
                voiceRecorder.release();
            } catch (Exception ignored) {
            }
            voiceRecorder = null;
        }
    }

    private void deleteVoiceFile() {
        if (voiceFile != null) {
            voiceFile.delete();
            voiceFile = null;
        }
    }

    private void uploadVoice(@NonNull java.io.File file, long duration) {
        CloudinaryManager.init(getApplicationContext());
        Toast.makeText(this, R.string.voice_sending, Toast.LENGTH_SHORT).show();
        final long size = file.length();
        CloudinaryManager.upload(Uri.fromFile(file), "video", new CloudinaryManager.UploadListener() {
            @Override
            public void onSuccess(String url) {
                runOnUiThread(() -> {
                    file.delete();
                    if (isDestroyed() || isFinishing() || viewModel == null) return;
                    if (url == null || url.trim().isEmpty()) {
                        Toast.makeText(ChatActivity.this, R.string.upload_no_url, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Attachment attachment = new Attachment(url, file.getName(), "audio/mp4", size);
                    attachment.setDuration(duration);
                    Message message = new Message();
                    message.setType(Constants.MSG_TYPE_AUDIO);
                    message.setText("");
                    message.getAttachments().add(attachment);
                    viewModel.sendMessage(message, ChatRepo.previewFor(ChatActivity.this, message));
                });
            }

            @Override
            public void onError(String error) {
                runOnUiThread(() -> {
                    file.delete();
                    if (isDestroyed() || isFinishing()) return;
                    Toast.makeText(ChatActivity.this,
                            getString(R.string.upload_failed, error), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private static final long LOCATION_MAX_AGE_MS = 2 * 60 * 1000L;
    private static final long LOCATION_TIMEOUT_MS = 15_000L;
    private boolean locatingInProgress;

    private final ActivityResultLauncher<String[]> locationPermissionLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.RequestMultiplePermissions(),
                    result -> {
                        if (hasLocationPermission()) {
                            shareLocation();
                        } else {
                            Toast.makeText(this, R.string.location_permission_denied, Toast.LENGTH_LONG).show();
                        }
                    }
            );

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION)
                == android.content.pm.PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_COARSE_LOCATION)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private void requestShareLocation() {
        if (hasLocationPermission()) {
            shareLocation();
        } else {
            locationPermissionLauncher.launch(new String[]{
                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION
            });
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    @SuppressWarnings("deprecation")
    private void shareLocation() {
        if (locatingInProgress || !hasLocationPermission()) return;
        android.location.LocationManager lm =
                (android.location.LocationManager) getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) {
            Toast.makeText(this, R.string.location_failed, Toast.LENGTH_SHORT).show();
            return;
        }

        String provider = null;
        if (lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)) {
            provider = android.location.LocationManager.GPS_PROVIDER;
        } else if (lm.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER)) {
            provider = android.location.LocationManager.NETWORK_PROVIDER;
        }
        if (provider == null) {
            new MaterialAlertDialogBuilder(this)
                    .setMessage(R.string.location_disabled)
                    .setPositiveButton(R.string.location_open_settings, (d, w) -> {
                        try {
                            startActivity(new Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS));
                        } catch (Exception ignored) {
                        }
                    })
                    .setNegativeButton(R.string.btn_cancel, null)
                    .show();
            return;
        }

        android.location.Location best = null;
        for (String p : lm.getProviders(true)) {
            try {
                android.location.Location l = lm.getLastKnownLocation(p);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            } catch (SecurityException ignored) {
            }
        }
        if (best != null && System.currentTimeMillis() - best.getTime() < LOCATION_MAX_AGE_MS) {
            confirmSendLocation(best);
            return;
        }

        locatingInProgress = true;
        Toast.makeText(this, R.string.location_finding, Toast.LENGTH_SHORT).show();
        final android.location.Location fallback = best;
        final boolean[] done = {false};
        final android.location.LocationListener[] legacy = {null};

        Runnable timeout = () -> {
            if (done[0]) return;
            done[0] = true;
            locatingInProgress = false;
            if (legacy[0] != null) lm.removeUpdates(legacy[0]);
            if (isDestroyed() || isFinishing()) return;
            if (fallback != null) {
                confirmSendLocation(fallback);
            } else {
                Toast.makeText(this, R.string.location_failed, Toast.LENGTH_LONG).show();
            }
        };
        voiceHandler.postDelayed(timeout, LOCATION_TIMEOUT_MS);

        java.util.function.Consumer<android.location.Location> onLocation = location -> {
            if (done[0]) return;
            done[0] = true;
            locatingInProgress = false;
            voiceHandler.removeCallbacks(timeout);
            if (isDestroyed() || isFinishing()) return;
            android.location.Location use = location != null ? location : fallback;
            if (use != null) {
                confirmSendLocation(use);
            } else {
                Toast.makeText(this, R.string.location_failed, Toast.LENGTH_LONG).show();
            }
        };

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            lm.getCurrentLocation(provider, null, ContextCompat.getMainExecutor(this), onLocation::accept);
        } else {
            legacy[0] = new android.location.LocationListener() {
                @Override
                public void onLocationChanged(@NonNull android.location.Location location) {
                    lm.removeUpdates(this);
                    onLocation.accept(location);
                }

                @Override
                public void onStatusChanged(String p, int status, Bundle extras) { }

                @Override
                public void onProviderEnabled(@NonNull String p) { }

                @Override
                public void onProviderDisabled(@NonNull String p) { }
            };
            lm.requestSingleUpdate(provider, legacy[0], android.os.Looper.getMainLooper());
        }
    }

    private void confirmSendLocation(@NonNull android.location.Location location) {
        double lat = location.getLatitude();
        double lng = location.getLongitude();
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.location_send_title)
                .setMessage(String.format(java.util.Locale.US, "%.5f, %.5f", lat, lng))
                .setPositiveButton(R.string.location_send, (d, w) -> {
                    if (viewModel == null) return;
                    Message message = new Message();
                    message.setType(Constants.MSG_TYPE_LOCATION);
                    message.setText("");
                    message.setLatitude(lat);
                    message.setLongitude(lng);
                    viewModel.sendMessage(message, ChatRepo.previewFor(this, message));
                })
                .setNeutralButton(R.string.location_open_map, (d, w) ->
                        MessageAdapter.openMap(this, lat, lng))
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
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
