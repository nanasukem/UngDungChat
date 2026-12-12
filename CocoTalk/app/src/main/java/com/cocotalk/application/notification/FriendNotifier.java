package com.cocotalk.application.notification;

import android.Manifest;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.TaskStackBuilder;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.cocotalk.application.R;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.ChatRepo;
import com.cocotalk.application.data.repository.UserRepo;
import com.cocotalk.application.ui.chat.ChatActivity;
import com.cocotalk.application.ui.main.MainActivity;
import com.cocotalk.application.utils.Constants;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Thông báo kết bạn realtime:
 * - Người gửi lời mời kết bạn: khi đối phương bấm "Chấp nhận", nhận thông báo
 *   "<Tên> đã chấp nhận lời mời kết bạn của bạn".
 * - Người đồng ý kết bạn: nhận thông báo "Bạn và <Tên> đã trở thành bạn bè".
 */
public final class FriendNotifier {

    private static final String PREF_NOTIFIED_REQ_PREFIX = "notified_friend_reqs_";
    private static FriendNotifier instance;

    private final Context appContext;
    private final UserRepo userRepo = new UserRepo();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Map<String, String> knownStatus = new HashMap<>();
    private final MutableLiveData<Integer> pendingIncomingCount = new MutableLiveData<>(0);
    private ListenerRegistration registration;
    private String myUid;
    private boolean initialLoaded;

    private FriendNotifier(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
    }

    @NonNull
    public static synchronized FriendNotifier get(@NonNull Context context) {
        if (instance == null) instance = new FriendNotifier(context);
        return instance;
    }

    public LiveData<Integer> getPendingIncomingCount() {
        return pendingIncomingCount;
    }

    public synchronized void start(@NonNull String uid) {
        if (registration != null && uid.equals(myUid)) return;
        stop();
        myUid = uid;
        knownStatus.clear();
        initialLoaded = false;

        registration = FirebaseFirestore.getInstance()
                .collection(Constants.KEY_COLLECTION_USERS)
                .document(uid)
                .collection(Constants.KEY_SUBCOLLECTION_FRIENDS)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null || snapshots == null) return;

                    // Đếm tổng lời mời kết bạn đang chờ để gắn badge đỏ lên tab Danh bạ
                    int incomingCount = 0;
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        String st = doc.getString("status");
                        String sender = doc.getString("senderUid");
                        if (Constants.FRIEND_STATUS_PENDING.equals(st)
                                && sender != null && !uid.equals(sender)) {
                            incomingCount++;
                        }
                    }
                    pendingIncomingCount.postValue(incomingCount);

                    for (DocumentChange change : snapshots.getDocumentChanges()) {
                        DocumentSnapshot doc = change.getDocument();
                        String friendUid = doc.getId();
                        if (change.getType() == DocumentChange.Type.REMOVED) {
                            knownStatus.remove(friendUid);
                            continue;
                        }
                        String newStatus = doc.getString("status");
                        String senderUid = doc.getString("senderUid");
                        Long createdAtObj = doc.getLong("createdAt");
                        long createdAt = createdAtObj != null ? createdAtObj : 0L;
                        String prevStatus = knownStatus.put(friendUid, newStatus);

                        if (doc.getMetadata().hasPendingWrites()) continue;

                        // Thông báo cho NGƯỜI NHẬN khi có lời mời kết bạn mới (kể cả vừa đăng nhập lại)
                        if (Constants.FRIEND_STATUS_PENDING.equals(newStatus)
                                && senderUid != null
                                && !uid.equals(senderUid)) {
                            String reqKey = friendUid + "_" + createdAt;
                            if (markRequestNotifiedIfNew(uid, reqKey)) {
                                notifyReceiverIncomingRequest(friendUid);
                            }
                        }

                        if (!initialLoaded) continue;

                        // Thông báo cho NGƯỜI GỬI lời mời khi trạng thái vừa chuyển sang accepted
                        if (Constants.FRIEND_STATUS_ACCEPTED.equals(newStatus)
                                && !Constants.FRIEND_STATUS_ACCEPTED.equals(prevStatus)
                                && uid.equals(senderUid)) {
                            notifySenderRequestAccepted(uid, friendUid);
                        }
                    }
                    initialLoaded = true;
                });
    }

    private boolean markRequestNotifiedIfNew(@NonNull String uid, @NonNull String reqKey) {
        SharedPreferences prefs = appContext.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE);
        String prefKey = PREF_NOTIFIED_REQ_PREFIX + uid;
        Set<String> existing = prefs.getStringSet(prefKey, null);
        if (existing != null && existing.contains(reqKey)) {
            return false;
        }
        Set<String> updated = existing != null ? new HashSet<>(existing) : new HashSet<>();
        updated.add(reqKey);
        prefs.edit().putStringSet(prefKey, updated).apply();
        return true;
    }

    public synchronized void stop() {
        if (registration != null) {
            registration.remove();
            registration = null;
        }
        myUid = null;
        knownStatus.clear();
        initialLoaded = false;
        pendingIncomingCount.postValue(0);
    }

    private void notifyReceiverIncomingRequest(@NonNull String senderUid) {
        userRepo.getUserByUid(senderUid, new UserRepo.UserCallback() {
            @Override
            public void onResult(@Nullable User user) {
                String name = (user != null && user.getDisplayName() != null && !user.getDisplayName().trim().isEmpty())
                        ? user.getDisplayName().trim()
                        : appContext.getString(R.string.unknown_user);
                String title = appContext.getString(R.string.notif_friend_request_title);
                String body = appContext.getString(R.string.notif_friend_request_body, name);
                mainHandler.post(() -> Toast.makeText(appContext, body, Toast.LENGTH_LONG).show());
                showIncomingRequestNotification(appContext, senderUid, title, body);
            }

            @Override
            public void onError(String message) {
                String name = appContext.getString(R.string.unknown_user);
                String title = appContext.getString(R.string.notif_friend_request_title);
                String body = appContext.getString(R.string.notif_friend_request_body, name);
                mainHandler.post(() -> Toast.makeText(appContext, body, Toast.LENGTH_LONG).show());
                showIncomingRequestNotification(appContext, senderUid, title, body);
            }
        });
    }

    private static void showIncomingRequestNotification(@NonNull Context context,
                                                        @NonNull String senderUid,
                                                        @NonNull String title,
                                                        @NonNull String body) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        MessageNotifier.createChannel(context);

        Intent openMain = new Intent(context, MainActivity.class);
        openMain.putExtra(MainActivity.EXTRA_OPEN_TAB, MainActivity.TAB_CONTACTS);
        openMain.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending = PendingIntent.getActivity(
                context,
                ("friend_req_" + senderUid).hashCode(),
                openMain,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, MessageNotifier.CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_person)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_SOCIAL)
                .setColor(ContextCompat.getColor(context, R.color.md_primary))
                .setAutoCancel(true)
                .setContentIntent(pending);

        try {
            NotificationManagerCompat.from(context).notify("friend_req_" + senderUid, 2, builder.build());
        } catch (SecurityException ignored) {
        }
    }

    private void notifySenderRequestAccepted(@NonNull String currentUid, @NonNull String friendUid) {
        userRepo.getUserByUid(friendUid, new UserRepo.UserCallback() {
            @Override
            public void onResult(@Nullable User user) {
                String name = (user != null && user.getDisplayName() != null && !user.getDisplayName().trim().isEmpty())
                        ? user.getDisplayName().trim()
                        : appContext.getString(R.string.unknown_user);
                String title = appContext.getString(R.string.notif_friend_accepted_title);
                String body = appContext.getString(R.string.notif_friend_accepted_sender_body, name);
                showFriendNotification(appContext, currentUid, friendUid, name, title, body);
            }

            @Override
            public void onError(String message) {
                String name = appContext.getString(R.string.unknown_user);
                String title = appContext.getString(R.string.notif_friend_accepted_title);
                String body = appContext.getString(R.string.notif_friend_accepted_sender_body, name);
                showFriendNotification(appContext, currentUid, friendUid, name, title, body);
            }
        });
    }

    /** Thông báo cho người vừa bấm đồng ý kết bạn: "Bạn và ... đã trở thành bạn bè". */
    public static void showBecameFriends(@NonNull Context context,
                                         @NonNull String currentUid,
                                         @NonNull String friendUid,
                                         @NonNull String friendName) {
        String title = context.getString(R.string.notif_friend_accepted_title);
        String body = context.getString(R.string.msg_became_friends, friendName);
        showFriendNotification(context, currentUid, friendUid, friendName, title, body);
    }

    private static void showFriendNotification(@NonNull Context context,
                                               @NonNull String currentUid,
                                               @NonNull String friendUid,
                                               @NonNull String friendName,
                                               @NonNull String title,
                                               @NonNull String body) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        MessageNotifier.createChannel(context);

        String conversationId = ChatRepo.directConversationId(currentUid, friendUid);
        Intent chat = new Intent(context, ChatActivity.class);
        chat.putExtra(ChatActivity.EXTRA_CONVERSATION_ID, conversationId);
        chat.putExtra(ChatActivity.EXTRA_CONVERSATION_TYPE, Constants.CONVERSATION_TYPE_DIRECT);
        chat.putStringArrayListExtra(ChatActivity.EXTRA_MEMBERS,
                new ArrayList<>(Arrays.asList(currentUid, friendUid)));
        chat.putExtra(ChatActivity.EXTRA_OTHER_UID, friendUid);
        chat.putExtra(ChatActivity.EXTRA_TITLE, friendName);

        PendingIntent pending = TaskStackBuilder.create(context)
                .addNextIntent(new Intent(context, MainActivity.class))
                .addNextIntent(chat)
                .getPendingIntent(("friend_" + friendUid).hashCode(),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, MessageNotifier.CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_person)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_SOCIAL)
                .setColor(ContextCompat.getColor(context, R.color.md_primary))
                .setAutoCancel(true)
                .setContentIntent(pending);

        try {
            NotificationManagerCompat.from(context).notify("friend_" + friendUid, 1, builder.build());
        } catch (SecurityException ignored) {
        }
    }
}
