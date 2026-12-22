package com.cocotalk.application.data.repository;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.cocotalk.application.R;
import com.cocotalk.application.data.model.Attachment;
import com.cocotalk.application.data.model.Conversation;
import com.cocotalk.application.data.model.Message;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.utils.Constants;
import com.cocotalk.application.utils.MessageText;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.MetadataChanges;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ChatRepo {
    private final FirebaseFirestore db;

    public interface ConversationsCallback {
        void onResult(@NonNull List<Conversation> conversations);
        void onError(String message);
    }

    public interface MessagesCallback {
        void onResult(@NonNull List<Message> messages);
        void onError(String message);
    }

    public interface CompleteCallback {
        void onSuccess();
        void onError(String message);
    }

    public interface MetaListener {
        void onMeta(@NonNull Map<String, Long> deliveredAt,
                    @NonNull Map<String, Long> typing,
                    @NonNull Map<String, String> nicknames);
    }

    public static final long TYPING_TIMEOUT_MS = 10_000L;

    public interface UserListener {
        void onUser(@Nullable User user);
    }

    public interface ConversationListener {
        void onConversation(@Nullable Conversation conversation);
    }

    public ChatRepo() {
        this.db = FirebaseFirestore.getInstance();
    }

    public static String directConversationId(@NonNull String uid1, @NonNull String uid2) {
        return uid1.compareTo(uid2) < 0 ? uid1 + "_" + uid2 : uid2 + "_" + uid1;
    }

    private DocumentReference conversationRef(@NonNull String conversationId) {
        return db.collection(Constants.KEY_COLLECTION_CONVERSATIONS).document(conversationId);
    }

    public ListenerRegistration listenConversations(@NonNull String myUid,
                                                    @NonNull ConversationsCallback callback) {
        return db.collection(Constants.KEY_COLLECTION_CONVERSATIONS)
                .whereArrayContains("members", myUid)
                .orderBy("lastMessageTime", Query.Direction.DESCENDING)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        callback.onError(error.getMessage());
                        return;
                    }
                    List<Conversation> list = new ArrayList<>();
                    if (snapshots != null) {
                        for (DocumentSnapshot doc : snapshots.getDocuments()) {
                            markDelivered(doc, myUid);
                            Conversation c = parseConversation(doc);
                            if (c.getLastMessage() != null && !c.getLastMessage().isEmpty()) {
                                list.add(c);
                            }
                        }
                    }
                    callback.onResult(list);
                });
    }

    public ListenerRegistration listenMessages(@NonNull String conversationId,
                                               @NonNull MessagesCallback callback) {
        return conversationRef(conversationId)
                .collection(Constants.KEY_SUBCOLLECTION_MESSAGES)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .addSnapshotListener(MetadataChanges.INCLUDE, (snapshots, error) -> {
                    if (error != null) {
                        callback.onError(error.getMessage());
                        return;
                    }
                    List<Message> list = new ArrayList<>();
                    if (snapshots != null) {
                        for (DocumentSnapshot doc : snapshots.getDocuments()) {
                            list.add(parseMessage(doc, conversationId));
                        }
                    }
                    Collections.sort(list, (a, b) -> Long.compare(a.getCreatedAt(), b.getCreatedAt()));
                    callback.onResult(list);
                });
    }

    public void sendMessage(@NonNull String conversationId,
                            @NonNull String conversationType,
                            @NonNull List<String> members,
                            @NonNull String myUid,
                            @NonNull Message message,
                            @NonNull String preview,
                            @Nullable CompleteCallback callback) {
        DocumentReference convRef = conversationRef(conversationId);
        DocumentReference msgRef = convRef.collection(Constants.KEY_SUBCOLLECTION_MESSAGES).document();
        message.setMessageId(msgRef.getId());
        message.setConversationId(conversationId);

        Map<String, Object> msg = new HashMap<>();
        msg.put("senderId", myUid);
        msg.put("type", message.getType() != null ? message.getType() : Constants.MSG_TYPE_TEXT);
        msg.put("text", message.getText() != null ? message.getText() : "");
        msg.put("attachments", attachmentsToMaps(message.getAttachments()));
        if (Constants.MSG_TYPE_CALL.equals(message.getType())) {

            msg.put("callType", message.getCallType());

            msg.put("callStatus", message.getCallStatus());

            msg.put("callDuration", message.getCallDuration());
        }
        if (Constants.MSG_TYPE_STICKER.equals(message.getType()) && message.getStickerId() != null) {
            msg.put("stickerId", message.getStickerId());
        }
        if (Constants.MSG_TYPE_LOCATION.equals(message.getType())) {
            msg.put("latitude", message.getLatitude());
            msg.put("longitude", message.getLongitude());
        }
        msg.put("seenBy", Collections.singletonList(myUid));
        msg.put("isRecalled", false);
        msg.put("isPinned", false);
        msg.put("createdAt", FieldValue.serverTimestamp());

        Map<String, Object> unread = new HashMap<>();
        for (String uid : members) {
            unread.put(uid, uid.equals(myUid) ? 0 : FieldValue.increment(1));
        }

        Map<String, Object> conv = new HashMap<>();
        conv.put("type", conversationType);
        if (Constants.CONVERSATION_TYPE_DIRECT.equals(conversationType)) {
            conv.put("members", members);
        }
        conv.put("lastMessage", preview);
        conv.put("lastSenderId", myUid);
        String lastType = message.getType() != null ? message.getType() : Constants.MSG_TYPE_TEXT;
        conv.put("lastMessageType", lastType);
        String lastFileName = null;
        if (Constants.MSG_TYPE_FILE.equals(lastType)
                && message.getAttachments() != null && !message.getAttachments().isEmpty()) {
            lastFileName = message.getAttachments().get(0).getFileName();
        }
        conv.put("lastFileName", lastFileName != null ? lastFileName : FieldValue.delete());
        boolean isCall = Constants.MSG_TYPE_CALL.equals(lastType);
        conv.put("lastCallType", isCall && message.getCallType() != null ? message.getCallType() : FieldValue.delete());
        conv.put("lastCallStatus", isCall && message.getCallStatus() != null ? message.getCallStatus() : FieldValue.delete());
        conv.put("lastSystem", FieldValue.delete());
        conv.put("lastMessageTime", FieldValue.serverTimestamp());
        conv.put("unreadCount", unread);

        WriteBatch batch = db.batch();
        batch.set(convRef, conv, SetOptions.merge());
        batch.set(msgRef, msg);
        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (callback != null) callback.onSuccess();
                })
                .addOnFailureListener(e -> {
                    if (callback != null) callback.onError(e.getMessage());
                });
    }

    public void recallMessage(@NonNull String conversationId,
                              @NonNull String messageId,
                              @Nullable String recalledPreview,
                              @Nullable CompleteCallback callback) {
        DocumentReference convRef = conversationRef(conversationId);
        Map<String, Object> update = new HashMap<>();
        update.put("isRecalled", true);
        update.put("isPinned", false);
        update.put("text", "");
        update.put("attachments", new ArrayList<>());
        update.put("stickerId", FieldValue.delete());
        update.put("latitude", FieldValue.delete());
        update.put("longitude", FieldValue.delete());
        update.put("recalledAt", FieldValue.serverTimestamp());

        WriteBatch batch = db.batch();
        batch.update(convRef.collection(Constants.KEY_SUBCOLLECTION_MESSAGES).document(messageId), update);
        if (recalledPreview != null) {
            batch.update(convRef,
                    "lastMessage", recalledPreview,
                    "lastMessageType", MessageText.TYPE_RECALLED);
        }
        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (callback != null) callback.onSuccess();
                })
                .addOnFailureListener(e -> {
                    if (callback != null) callback.onError(e.getMessage());
                });
    }

    public void setMessagePinned(@NonNull String conversationId,
                                 @NonNull String messageId,
                                 boolean pinned,
                                 @Nullable CompleteCallback callback) {
        Map<String, Object> update = new HashMap<>();
        update.put("isPinned", pinned);
        update.put("pinnedAt", pinned ? FieldValue.serverTimestamp() : FieldValue.delete());
        conversationRef(conversationId)
                .collection(Constants.KEY_SUBCOLLECTION_MESSAGES)
                .document(messageId)
                .update(update)
                .addOnSuccessListener(unused -> {
                    if (callback != null) callback.onSuccess();
                })
                .addOnFailureListener(e -> {
                    if (callback != null) callback.onError(e.getMessage());
                });
    }

    public void setConversationPinned(@NonNull String conversationId,
                                      @NonNull String myUid,
                                      boolean pinned,
                                      @Nullable CompleteCallback callback) {
        conversationRef(conversationId)
                .update("pinnedBy", pinned ? FieldValue.arrayUnion(myUid) : FieldValue.arrayRemove(myUid))
                .addOnSuccessListener(unused -> {
                    if (callback != null) callback.onSuccess();
                })
                .addOnFailureListener(e -> {
                    if (callback != null) callback.onError(e.getMessage());
                });
    }

    public ListenerRegistration listenConversation(@NonNull String conversationId,
                                                   @NonNull ConversationListener listener) {
        return conversationRef(conversationId).addSnapshotListener((doc, error) -> {
            if (error == null && doc != null && doc.exists()) {
                listener.onConversation(parseConversation(doc));
            } else {
                listener.onConversation(null);
            }
        });
    }

    public void getMessagesOnce(@NonNull String conversationId, @NonNull MessagesCallback callback) {
        conversationRef(conversationId)
                .collection(Constants.KEY_SUBCOLLECTION_MESSAGES)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .get()
                .addOnSuccessListener(snapshots -> {
                    List<Message> list = new ArrayList<>();
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        list.add(parseMessage(doc, conversationId));
                    }
                    callback.onResult(list);
                })
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    public void getMyPinnedConversations(@NonNull String myUid, @NonNull ConversationsCallback callback) {
        db.collection(Constants.KEY_COLLECTION_CONVERSATIONS)
                .whereArrayContains("members", myUid)
                .get()
                .addOnSuccessListener(snapshots -> {
                    List<Conversation> pinned = new ArrayList<>();
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        Conversation c = parseConversation(doc);
                        if (c.getPinnedBy() != null && c.getPinnedBy().contains(myUid)) pinned.add(c);
                    }
                    callback.onResult(pinned);
                })
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    public void getMyGroups(@NonNull String myUid, @NonNull ConversationsCallback callback) {
        db.collection(Constants.KEY_COLLECTION_CONVERSATIONS)
                .whereArrayContains("members", myUid)
                .get()
                .addOnSuccessListener(snapshots -> {
                    List<Conversation> groups = new ArrayList<>();
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        Conversation c = parseConversation(doc);
                        if (Constants.CONVERSATION_TYPE_GROUP.equals(c.getType())) groups.add(c);
                    }
                    Collections.sort(groups, (a, b) -> Long.compare(b.getLastMessageTime(), a.getLastMessageTime()));
                    callback.onResult(groups);
                })
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    public void markAsUnread(@NonNull String conversationId, @NonNull String myUid) {
        conversationRef(conversationId)
                .update("unreadCount." + myUid, 1)
                .addOnFailureListener(e -> { });
    }

    public void markAsRead(@NonNull String conversationId, @NonNull String myUid) {
        conversationRef(conversationId)
                .update("unreadCount." + myUid, 0)
                .addOnFailureListener(e -> { });
    }

    private void markDelivered(@NonNull DocumentSnapshot doc, @NonNull String myUid) {
        if (doc.getMetadata().hasPendingWrites()) return;
        String lastSender = doc.getString("lastSenderId");
        if (lastSender == null || lastSender.equals(myUid)) return;
        long lastTime = toMillis(doc.get("lastMessageTime"));
        long delivered = toMillis(doc.get("deliveredAt." + myUid));
        if (lastTime > 0 && delivered < lastTime) {
            doc.getReference()
                    .update("deliveredAt." + myUid, FieldValue.serverTimestamp())
                    .addOnFailureListener(e -> { });
        }
    }

    public ListenerRegistration listenMeta(@NonNull String conversationId,
                                           @NonNull MetaListener listener) {
        return conversationRef(conversationId).addSnapshotListener((doc, error) -> {
            if (error == null && doc != null && doc.exists()) {
                listener.onMeta(timeMap(doc, "deliveredAt"), timeMap(doc, "typing"),
                        stringMap(doc, "nicknames"));
            } else {
                listener.onMeta(new HashMap<>(), new HashMap<>(), new HashMap<>());
            }
        });
    }

    public void setTyping(@NonNull String conversationId, @NonNull String myUid, boolean typing) {
        conversationRef(conversationId)
                .update("typing." + myUid, typing ? FieldValue.serverTimestamp() : FieldValue.delete())
                .addOnFailureListener(e -> { });
    }

    public static boolean someoneElseTyping(@Nullable Map<String, Long> typing, @Nullable String myUid) {
        if (typing == null) return false;
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Long> e : typing.entrySet()) {
            if (e.getKey().equals(myUid) || e.getValue() == null) continue;
            if (now - e.getValue() < TYPING_TIMEOUT_MS) return true;
        }
        return false;
    }

    public static Map<String, String> stringMap(@NonNull DocumentSnapshot doc, @NonNull String field) {
        Map<String, String> out = new HashMap<>();
        Object raw = doc.get(field);
        if (raw instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) raw).entrySet()) {
                if (e.getKey() == null || e.getValue() == null) continue;
                String value = e.getValue().toString().trim();
                if (!value.isEmpty()) out.put(e.getKey().toString(), value);
            }
        }
        return out;
    }

    private static Map<String, Long> timeMap(@NonNull DocumentSnapshot doc, @NonNull String field) {
        Map<String, Long> out = new HashMap<>();
        Object raw = doc.get(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE);
        if (raw instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) raw).entrySet()) {
                if (e.getKey() != null) out.put(e.getKey().toString(), toMillis(e.getValue()));
            }
        }
        return out;
    }

    public void markSeen(@NonNull String conversationId, @NonNull String myUid,
                         @Nullable List<Message> messages) {
        if (messages == null || messages.isEmpty()) return;
        WriteBatch batch = db.batch();
        int count = 0;
        for (Message m : messages) {
            if (m.getMessageId() == null || myUid.equals(m.getSenderId())) continue;
            if (Constants.MSG_TYPE_SYSTEM.equals(m.getType())) continue;
            if (m.getSeenBy() != null && m.getSeenBy().contains(myUid)) continue;
            batch.update(conversationRef(conversationId)
                            .collection(Constants.KEY_SUBCOLLECTION_MESSAGES)
                            .document(m.getMessageId()),
                    "seenBy", FieldValue.arrayUnion(myUid));
            if (++count >= 450) break;
        }
        if (count > 0) {
            batch.commit().addOnFailureListener(e -> { });
        }
    }

    public ListenerRegistration listenUser(@NonNull String uid, @NonNull UserListener listener) {
        return db.collection(Constants.KEY_COLLECTION_USERS)
                .document(uid)
                .addSnapshotListener((doc, error) -> {
                    if (error != null || doc == null || !doc.exists()) {
                        listener.onUser(null);
                        return;
                    }
                    User user = new User();
                    user.setUid(doc.getId());
                    String name = doc.getString("displayName");
                    if (name != null) user.setDisplayName(name);
                    user.setPhone(doc.getString("phone"));
                    user.setAvatarUrl(doc.getString("avatarUrl"));
                    Boolean showStatus = doc.getBoolean("showOnlineStatus");
                    boolean showOnlineStatus = (showStatus == null) || showStatus;
                    user.setShowOnlineStatus(showOnlineStatus);
                    Boolean online = doc.getBoolean("isOnline");
                    user.setOnline(showOnlineStatus && online != null && online);
                    user.setLastSeen(showOnlineStatus ? toMillis(doc.get("lastSeen")) : 0L);
                    listener.onUser(user);
                });
    }

    public static String previewFor(@NonNull Context context, @NonNull Message m) {
        return MessageText.previewFor(context, m);
    }

    public static long toMillis(@Nullable Object value) {
        if (value instanceof Timestamp) return ((Timestamp) value).toDate().getTime();
        if (value instanceof Date) return ((Date) value).getTime();
        if (value instanceof Number) return ((Number) value).longValue();
        return 0L;
    }

    public static Conversation parseConversation(@NonNull DocumentSnapshot doc) {
        Conversation c = new Conversation();
        c.setId(doc.getId());
        String type = doc.getString("type");
        c.setType(type != null ? type : Constants.CONVERSATION_TYPE_DIRECT);
        c.setMembers(toStringList(doc.get("members")));
        c.setAdmins(toStringList(doc.get("admins")));
        c.setPinnedBy(toStringList(doc.get("pinnedBy")));
        c.setGroupName(doc.getString("groupName"));
        c.setGroupAvatar(doc.getString("groupAvatar"));
        c.setLastMessage(doc.getString("lastMessage"));
        c.setLastSenderId(doc.getString("lastSenderId"));
        c.setLastMessageType(doc.getString("lastMessageType"));
        c.setLastFileName(doc.getString("lastFileName"));
        c.setLastCallType(doc.getString("lastCallType"));
        c.setLastCallStatus(doc.getString("lastCallStatus"));
        Object lastSystem = doc.get("lastSystem");
        if (lastSystem instanceof Map) {
            Map<String, Object> sys = new HashMap<>();
            for (Map.Entry<?, ?> e : ((Map<?, ?>) lastSystem).entrySet()) {
                if (e.getKey() != null) sys.put(e.getKey().toString(), e.getValue());
            }
            c.setLastSystem(sys);
        }
        c.setLastMessageTime(toMillis(doc.get("lastMessageTime", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)));
        Map<String, Integer> unread = new HashMap<>();
        Object raw = doc.get("unreadCount");
        if (raw instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) raw).entrySet()) {
                if (e.getKey() != null && e.getValue() instanceof Number) {
                    unread.put(e.getKey().toString(), ((Number) e.getValue()).intValue());
                }
            }
        }
        c.setUnreadCount(unread);
        c.setTyping(timeMap(doc, "typing"));
        c.setNicknames(stringMap(doc, "nicknames"));
        return c;
    }

    public static Message parseMessage(@NonNull DocumentSnapshot doc, @NonNull String conversationId) {
        Message m = new Message();
        m.setMessageId(doc.getId());
        m.setConversationId(conversationId);
        m.setSenderId(doc.getString("senderId"));
        String type = doc.getString("type");
        m.setType(type != null ? type : Constants.MSG_TYPE_TEXT);
        m.setText(doc.getString("text"));
        m.setCallType(doc.getString("callType"));
        m.setStickerId(doc.getString("stickerId"));
        m.setSystemAction(doc.getString("systemAction"));
        m.setActorName(doc.getString("actorName"));
        m.setTargetNames(toStringList(doc.get("targetNames")));
        m.setSystemGroupName(doc.getString("systemGroupName"));
        m.setSystemNickname(doc.getString("systemNickname"));
        m.setCallStatus(doc.getString("callStatus"));
        Long callDuration = doc.getLong("callDuration");
        m.setCallDuration(callDuration != null ? callDuration : 0L);
        Double latitude = doc.getDouble("latitude");
        Double longitude = doc.getDouble("longitude");
        m.setLatitude(latitude != null ? latitude : 0d);
        m.setLongitude(longitude != null ? longitude : 0d);
        long created = toMillis(doc.get("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE));
        m.setCreatedAt(created > 0 ? created : System.currentTimeMillis());
        Boolean recalled = doc.getBoolean("isRecalled");
        if (recalled == null) recalled = doc.getBoolean("recalled");
        m.setRecalled(recalled != null && recalled);
        Boolean pinned = doc.getBoolean("isPinned");
        m.setPinned(pinned != null && pinned);
        long pinnedAt = toMillis(doc.get("pinnedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE));
        m.setPinnedAt(pinnedAt > 0 ? pinnedAt : (m.isPinned() ? m.getCreatedAt() : 0L));
        m.setSeenBy(toStringList(doc.get("seenBy")));
        m.setPending(doc.getMetadata().hasPendingWrites());

        List<Attachment> attachments = new ArrayList<>();
        Object rawAtt = doc.get("attachments");
        if (rawAtt instanceof List) {
            for (Object o : (List<?>) rawAtt) {
                if (!(o instanceof Map)) continue;
                Map<?, ?> a = (Map<?, ?>) o;
                Attachment att = new Attachment();
                att.setUrl(str(a.get("url")));
                att.setFileName(str(a.get("fileName") != null ? a.get("fileName") : a.get("name")));
                att.setFileType(str(a.get("fileType") != null ? a.get("fileType") : a.get("mimeType")));
                Object size = a.get("fileSize") != null ? a.get("fileSize") : a.get("size");
                att.setFileSize(size instanceof Number ? ((Number) size).longValue() : 0L);
                Object duration = a.get("duration");
                att.setDuration(duration instanceof Number ? ((Number) duration).longValue() : 0L);
                attachments.add(att);
            }
        }
        m.setAttachments(attachments);
        return m;
    }

    private static List<Map<String, Object>> attachmentsToMaps(@Nullable List<Attachment> list) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (list == null) return out;
        for (Attachment a : list) {
            Map<String, Object> map = new HashMap<>();
            map.put("url", a.getUrl() != null ? a.getUrl() : "");
            map.put("fileName", a.getFileName() != null ? a.getFileName() : "");
            map.put("fileType", a.getFileType() != null ? a.getFileType() : "");
            map.put("fileSize", a.getFileSize());
            map.put("duration", a.getDuration());
            out.add(map);
        }
        return out;
    }

    private static List<String> toStringList(@Nullable Object raw) {
        List<String> out = new ArrayList<>();
        if (raw instanceof List) {
            for (Object o : (List<?>) raw) {
                if (o != null) out.add(o.toString());
            }
        }
        return out;
    }

    @Nullable
    private static String str(@Nullable Object o) {
        return o != null ? o.toString() : null;
    }
}
