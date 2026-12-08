package com.cocotalk.application.notification;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.TaskStackBuilder;
import androidx.core.content.ContextCompat;

import com.cocotalk.application.R;
import com.cocotalk.application.utils.MessageText;
import com.cocotalk.application.data.model.Conversation;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.ChatRepo;
import com.cocotalk.application.data.repository.UserRepo;
import com.cocotalk.application.ui.chat.ChatActivity;
import com.cocotalk.application.ui.conversations.ConversationsViewModel;
import com.cocotalk.application.ui.main.MainActivity;
import com.cocotalk.application.utils.Constants;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/**
 * Thông báo tin nhắn mới khi app đang mở hoặc đang chạy nền (tiến trình app còn sống).
 *
 * Cách làm (không cần server): lắng nghe realtime các cuộc trò chuyện có mình tham gia.
 * Khi lastMessageTime của một cuộc trò chuyện tăng lên, tin cuối do người khác gửi và mình
 * chưa đọc → hiện thông báo. Không hiện cho cuộc trò chuyện đang mở trên màn hình.
 *
 * Giới hạn: khi app bị vuốt tắt hẳn (tiến trình bị hủy) thì listener cũng dừng. Muốn nhận
 * thông báo cả lúc đó phải có server gửi FCM (Cloud Function) → xem CocoTalkMessagingService.
 */
public final class MessageNotifier {

    public static final String CHANNEL_ID = Constants.NOTIFICATION_CHANNEL_MESSAGES;

    @Nullable
    private static String activeConversationId;

    private static MessageNotifier instance;

    private final Context appContext;
    private final UserRepo userRepo = new UserRepo();
    private final Map<String, String> nameCache = new HashMap<>();
    /** conversationId → lastMessageTime đã biết (để chỉ báo tin MỚI). */
    private final Map<String, Long> lastSeenTime = new HashMap<>();
    private ListenerRegistration registration;
    private String myUid;
    /** false cho tới khi nhận xong lần dữ liệu đầu tiên (các tin cũ lúc mở app không được báo). */
    private boolean initialLoaded;

    private MessageNotifier(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
    }

    @NonNull
    public static synchronized MessageNotifier get(@NonNull Context context) {
        if (instance == null) instance = new MessageNotifier(context);
        return instance;
    }

    /** ChatActivity gọi trong onResume (id) / onPause (null). */
    public static void setActiveConversation(@Nullable String conversationId) {
        activeConversationId = conversationId;
    }

    @Nullable
    public static String getActiveConversation() {
        return activeConversationId;
    }

    /** Xóa thông báo của một cuộc trò chuyện (khi mở cuộc trò chuyện đó). */
    public static void cancel(@NonNull Context context, @Nullable String conversationId) {
        if (conversationId == null) return;
        NotificationManagerCompat.from(context).cancel(conversationId, 0);
    }

    /** Tạo kênh thông báo "Tin nhắn" (Android 8+). Gọi một lần khi app khởi động. */
    public static void createChannel(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                context.getString(R.string.notification_channel_messages),
                NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(context.getString(R.string.notification_channel_messages_desc));
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm != null) nm.createNotificationChannel(channel);
    }

    // ===================== LẮNG NGHE =====================

    /** Bắt đầu lắng nghe cho tài khoản đang đăng nhập (gọi lại nhiều lần không sao). */
    public synchronized void start(@NonNull String uid) {
        if (registration != null && uid.equals(myUid)) return;
        stop();
        myUid = uid;
        lastSeenTime.clear();
        initialLoaded = false;
        registration = FirebaseFirestore.getInstance()
                .collection(Constants.KEY_COLLECTION_CONVERSATIONS)
                .whereArrayContains("members", uid)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null || snapshots == null) return;
                    for (DocumentChange change : snapshots.getDocumentChanges()) {
                        if (change.getType() == DocumentChange.Type.REMOVED) continue;
                        handle(change.getDocument());
                    }
                    initialLoaded = true;
                });
    }

    public synchronized void stop() {
        if (registration != null) {
            registration.remove();
            registration = null;
        }
        myUid = null;
    }

    private void handle(@NonNull DocumentSnapshot doc) {
        if (doc.getMetadata().hasPendingWrites()) return; // thay đổi do chính máy mình ghi
        Conversation c = ChatRepo.parseConversation(doc);
        long time = c.getLastMessageTime();
        Long known = lastSeenTime.put(c.getId(), time);
        // Lúc mở app → chỉ ghi nhớ, không báo tin cũ. Sau đó, cuộc trò chuyện mới xuất hiện
        // (VD ai đó nhắn mình lần đầu / thêm mình vào nhóm) thì vẫn báo.
        if (known == null && !initialLoaded) return;
        if (known != null && time <= known) return;

        String sender = c.getLastSenderId();
        if (sender == null || sender.isEmpty() || sender.equals(myUid)) return; // tin của mình / tin hệ thống
        Integer unread = c.getUnreadCount() != null ? c.getUnreadCount().get(myUid) : null;
        if (unread == null || unread <= 0) return; // đã đọc trên máy khác
        if (c.getId().equals(activeConversationId)) return; // đang mở cuộc trò chuyện này

        boolean group = Constants.CONVERSATION_TYPE_GROUP.equals(c.getType());
        String body = MessageText.conversationPreview(appContext, c); // theo ngôn ngữ máy nhận
        String senderNick = c.nicknameOf(sender); // biệt danh trong cuộc trò chuyện này (nếu có)
        withName(sender, realName -> {
            String senderName = senderNick != null ? senderNick : realName;
            String title;
            String text;
            if (group) {
                title = c.getGroupName() != null && !c.getGroupName().isEmpty()
                        ? c.getGroupName() : appContext.getString(R.string.action_new_group);
                text = senderName != null ? senderName + ": " + body : body;
            } else {
                title = senderName != null ? senderName : appContext.getString(R.string.unknown_user);
                text = body;
            }
            String otherUid = group ? null : ConversationsViewModel.otherMember(c, myUid);
            show(appContext, c.getId(), c.getType(), new ArrayList<>(c.getMembers()),
                    otherUid, title, text, unread);
        });
    }

    private interface NameCallback {
        void onName(@Nullable String name);
    }

    private void withName(@NonNull String uid, @NonNull NameCallback cb) {
        if (nameCache.containsKey(uid)) {
            cb.onName(nameCache.get(uid));
            return;
        }
        userRepo.getUserByUid(uid, new UserRepo.UserCallback() {
            @Override
            public void onResult(@Nullable User user) {
                String name = user != null ? user.getDisplayName() : null;
                if (name != null && !name.isEmpty()) nameCache.put(uid, name);
                cb.onName(name);
            }

            @Override
            public void onError(String message) {
                cb.onName(null);
            }
        });
    }

    // ===================== HIỆN THÔNG BÁO =====================

    /**
     * Hiện (hoặc cập nhật) thông báo của một cuộc trò chuyện. Mỗi cuộc trò chuyện một thông báo
     * (tag = conversationId), tin mới thay thế tin cũ. Bấm vào → mở đúng màn hình Chat.
     * Dùng chung cho listener ở trên và cho FCM (CocoTalkMessagingService).
     */
    public static void show(@NonNull Context context,
                            @NonNull String conversationId,
                            @Nullable String type,
                            @Nullable ArrayList<String> members,
                            @Nullable String otherUid,
                            @NonNull String title,
                            @NonNull String text,
                            int unread) {
        if (conversationId.equals(activeConversationId)) return;
        // Android 13+: chưa được cấp quyền thông báo thì bỏ qua
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        createChannel(context);

        Intent chat = new Intent(context, ChatActivity.class);
        chat.putExtra(ChatActivity.EXTRA_CONVERSATION_ID, conversationId);
        chat.putExtra(ChatActivity.EXTRA_CONVERSATION_TYPE,
                type != null ? type : Constants.CONVERSATION_TYPE_DIRECT);
        if (members != null) chat.putStringArrayListExtra(ChatActivity.EXTRA_MEMBERS, members);
        chat.putExtra(ChatActivity.EXTRA_OTHER_UID, otherUid);
        chat.putExtra(ChatActivity.EXTRA_TITLE, title);

        // Bấm Back từ màn hình Chat sẽ về màn hình chính thay vì thoát app
        PendingIntent pending = TaskStackBuilder.create(context)
                .addNextIntent(new Intent(context, MainActivity.class))
                .addNextIntent(chat)
                .getPendingIntent(conversationId.hashCode(),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_chat)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setColor(ContextCompat.getColor(context, R.color.md_primary))
                .setAutoCancel(true)
                .setContentIntent(pending);
        if (unread > 1) builder.setNumber(unread);

        try {
            NotificationManagerCompat.from(context).notify(conversationId, 0, builder.build());
        } catch (SecurityException ignored) {
            // người dùng vừa tắt quyền thông báo
        }
    }
}
