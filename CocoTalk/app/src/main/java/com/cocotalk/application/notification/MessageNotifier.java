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

public final class MessageNotifier {

    public static final String CHANNEL_ID = Constants.NOTIFICATION_CHANNEL_MESSAGES;

    @Nullable
    private static String activeConversationId;

    private static MessageNotifier instance;

    private final Context appContext;
    private final UserRepo userRepo = new UserRepo();
    private final Map<String, String> nameCache = new HashMap<>();
    private final Map<String, Long> lastSeenTime = new HashMap<>();
    private ListenerRegistration registration;
    private String myUid;
    private boolean initialLoaded;

    private MessageNotifier(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
    }

    @NonNull
    public static synchronized MessageNotifier get(@NonNull Context context) {
        if (instance == null) instance = new MessageNotifier(context);
        return instance;
    }

    public static void setActiveConversation(@Nullable String conversationId) {
        activeConversationId = conversationId;
    }

    @Nullable
    public static String getActiveConversation() {
        return activeConversationId;
    }

    public static void cancel(@NonNull Context context, @Nullable String conversationId) {
        if (conversationId == null) return;
        NotificationManagerCompat.from(context).cancel(conversationId, 0);
    }

    public static void createChannel(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                context.getString(R.string.notification_channel_messages),
                NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(context.getString(R.string.notification_channel_messages_desc));
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm != null) nm.createNotificationChannel(channel);
    }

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
        if (doc.getMetadata().hasPendingWrites()) return;
        Conversation c = ChatRepo.parseConversation(doc);
        long time = c.getLastMessageTime();
        Long known = lastSeenTime.put(c.getId(), time);
        if (known == null && !initialLoaded) return;
        if (known != null && time <= known) return;

        String sender = c.getLastSenderId();
        if (sender == null || sender.isEmpty() || sender.equals(myUid)) return;
        Integer unread = c.getUnreadCount() != null ? c.getUnreadCount().get(myUid) : null;
        if (unread == null || unread <= 0) return;
        if (c.getId().equals(activeConversationId)) return;

        boolean group = Constants.CONVERSATION_TYPE_GROUP.equals(c.getType());
        String body = MessageText.conversationPreview(appContext, c);
        String senderNick = c.nicknameOf(sender);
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

    public static void show(@NonNull Context context,
                            @NonNull String conversationId,
                            @Nullable String type,
                            @Nullable ArrayList<String> members,
                            @Nullable String otherUid,
                            @NonNull String title,
                            @NonNull String text,
                            int unread) {
        if (conversationId.equals(activeConversationId)) return;
        if (com.cocotalk.application.utils.MuteHelper.isMuted(context, conversationId)) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        createChannel(context);

        String shownTitle = title;
        String shownText = text;
        if (com.cocotalk.application.utils.ChatVisibilityHelper.isHidden(
                context, new com.cocotalk.application.data.repository.AuthRepo().getCurrentUid(), conversationId)) {
            shownTitle = context.getString(R.string.app_name);
            shownText = context.getString(R.string.hidden_chat_notification);
        }

        Intent chat = new Intent(context, ChatActivity.class);
        chat.putExtra(ChatActivity.EXTRA_CONVERSATION_ID, conversationId);
        chat.putExtra(ChatActivity.EXTRA_CONVERSATION_TYPE,
                type != null ? type : Constants.CONVERSATION_TYPE_DIRECT);
        if (members != null) chat.putStringArrayListExtra(ChatActivity.EXTRA_MEMBERS, members);
        chat.putExtra(ChatActivity.EXTRA_OTHER_UID, otherUid);
        chat.putExtra(ChatActivity.EXTRA_TITLE, title);

        PendingIntent pending = TaskStackBuilder.create(context)
                .addNextIntent(new Intent(context, MainActivity.class))
                .addNextIntent(chat)
                .getPendingIntent(conversationId.hashCode(),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_chat)
                .setContentTitle(shownTitle)
                .setContentText(shownText)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(shownText))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setColor(ContextCompat.getColor(context, R.color.md_primary))
                .setAutoCancel(true)
                .setContentIntent(pending);
        if (unread > 1) builder.setNumber(unread);

        try {
            NotificationManagerCompat.from(context).notify(conversationId, 0, builder.build());
        } catch (SecurityException ignored) {
        }
    }
}
