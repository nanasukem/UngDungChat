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


import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;

import com.cocotalk.application.R;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.data.repository.ChatRepo;
import com.cocotalk.application.databinding.ActivityChatBinding;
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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Collections;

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

        String conversationId =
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

        String otherUid =
                getIntent().getStringExtra(EXTRA_OTHER_UID);

        title =
                getIntent().getStringExtra(EXTRA_TITLE);

        String avatarUrl =
                getIntent().getStringExtra(EXTRA_AVATAR_URL);

        setupHeader(title, avatarUrl);

        setupZegoCallButtons(otherUid, title, type);

        setupMessageList(myUid);

        setupInputBar();

        viewModel = new ViewModelProvider(this)
                .get(ChatViewModel.class);

        viewModel.init(
                conversationId,
                type,
                myUid,
                otherUid,
                members
        );

        viewModel.getMessages().observe(this, list -> {

            int oldCount = adapter.getItemCount();

            boolean wasAtBottom = oldCount == 0
                    || layoutManager.findLastVisibleItemPosition()
                    >= oldCount - 2;

            adapter.submitList(list);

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

        if (viewModel != null) {
            viewModel.stopTyping();
        }
    }

    @Override
    protected void onDestroy() {

        if (binding != null) {
            binding.rvMessages.removeCallbacks(typingRecheck);
        }

        super.onDestroy();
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

        if (viewModel != null) {
            viewModel.markAsRead();
        }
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

            binding.tvStatus.setVisibility(View.GONE);

            binding.viewOnline.setVisibility(View.GONE);

            return;
        }

        if ((title == null || title.isEmpty())
                && user.getDisplayName() != null) {

            title = user.getDisplayName();

            binding.tvTitle.setText(title);
        }

        AvatarUtils.bind(
                binding.tvAvatarInitial,
                binding.imgAvatar,
                title,
                user.getAvatarUrl()
        );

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
                "Hình ảnh",
                "Video",
                "File đính kèm"
        };

        new AlertDialog.Builder(this)
                .setTitle("Chọn nội dung đính kèm")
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
                .setNegativeButton("Hủy", null)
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
                "Đang tải lên: " + fileName,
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
                                        "Không nhận được URL",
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
                                    "Đã tải lên: " + fileName,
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
                                    "Upload thất bại: " + error,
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
