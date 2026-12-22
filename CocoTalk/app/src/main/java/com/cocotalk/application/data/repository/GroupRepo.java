package com.cocotalk.application.data.repository;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.cocotalk.application.data.model.Conversation;
import com.cocotalk.application.utils.Constants;
import com.cocotalk.application.utils.MessageText;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.Transaction;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class GroupRepo {
    private final FirebaseFirestore db;

    public interface CreateCallback {
        void onSuccess(@NonNull String conversationId);
        void onError(String message);
    }

    public interface GroupListener {
        void onGroup(@Nullable Conversation group);
        void onError(String message);
    }

    public GroupRepo() {
        this.db = FirebaseFirestore.getInstance();
    }

    private DocumentReference conversationRef(@NonNull String conversationId) {
        return db.collection(Constants.KEY_COLLECTION_CONVERSATIONS).document(conversationId);
    }

    public void createGroup(@NonNull String myUid,
                            @NonNull String myName,
                            @NonNull String groupName,
                            @NonNull List<String> friendIds,
                            @Nullable String avatarUrl,
                            @NonNull CreateCallback callback) {
        Set<String> unique = new LinkedHashSet<>();
        unique.add(myUid);
        unique.addAll(friendIds);
        List<String> members = new ArrayList<>(unique);

        DocumentReference convRef = db.collection(Constants.KEY_COLLECTION_CONVERSATIONS).document();
        String text = orSomeone(myName) + " đã tạo nhóm \"" + groupName + "\"";
        Map<String, Object> event = systemEvent(MessageText.SYS_CREATE, myName, null, groupName);

        Map<String, Object> unread = new HashMap<>();
        for (String uid : members) {
            unread.put(uid, uid.equals(myUid) ? 0 : 1);
        }

        Map<String, Object> conv = new HashMap<>();
        conv.put("type", Constants.CONVERSATION_TYPE_GROUP);
        conv.put("groupName", groupName);
        conv.put("groupAvatar", avatarUrl != null ? avatarUrl : "");
        conv.put("members", members);
        conv.put("admins", Collections.singletonList(myUid));
        conv.put("createdBy", myUid);
        conv.put("createdAt", FieldValue.serverTimestamp());
        conv.put("lastMessage", text);
        conv.put("lastMessageType", Constants.MSG_TYPE_SYSTEM);
        conv.put("lastSystem", lastSystemOf(event));
        conv.put("lastSenderId", "");
        conv.put("lastMessageTime", FieldValue.serverTimestamp());
        conv.put("unreadCount", unread);

        WriteBatch batch = db.batch();
        batch.set(convRef, conv);
        batch.set(convRef.collection(Constants.KEY_SUBCOLLECTION_MESSAGES).document(), systemMessage(text, event));
        batch.commit()
                .addOnSuccessListener(unused -> callback.onSuccess(convRef.getId()))
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    public void addMembers(@NonNull String conversationId,
                           @NonNull String myName,
                           @NonNull List<String> newIds,
                           @NonNull List<String> newNames,
                           @NonNull ChatRepo.CompleteCallback callback) {
        if (newIds.isEmpty()) {
            callback.onSuccess();
            return;
        }
        String text = orSomeone(myName) + " đã thêm " + joinNames(newNames) + " vào nhóm";
        Map<String, Object> event = systemEvent(MessageText.SYS_ADD, myName, newNames, null);
        DocumentReference convRef = conversationRef(conversationId);

        Map<String, Object> updates = new HashMap<>();
        updates.put("members", FieldValue.arrayUnion(newIds.toArray()));
        for (String uid : newIds) {
            updates.put("unreadCount." + uid, 1);
        }
        putLastMessage(updates, text, event);

        WriteBatch batch = db.batch();
        batch.update(convRef, updates);
        batch.set(convRef.collection(Constants.KEY_SUBCOLLECTION_MESSAGES).document(), systemMessage(text, event));
        commit(batch, callback);
    }

    public void removeMember(@NonNull String conversationId,
                             @NonNull String myUid,
                             @NonNull String myName,
                             @NonNull String memberId,
                             @NonNull String memberName,
                             @NonNull ChatRepo.CompleteCallback callback) {
        String text = orSomeone(myName) + " đã xóa " + orSomeone(memberName) + " khỏi nhóm";
        Map<String, Object> event = systemEvent(MessageText.SYS_REMOVE, myName,
                Collections.singletonList(memberName), null);
        DocumentReference convRef = conversationRef(conversationId);
        DocumentReference msgRef = convRef.collection(Constants.KEY_SUBCOLLECTION_MESSAGES).document();

        db.runTransaction((Transaction.Function<Void>) transaction -> {
                    DocumentSnapshot snap = transaction.get(convRef);
                    List<String> admins = toStringList(snap.get("admins"));
                    if (!admins.contains(myUid)) {
                        throw new IllegalStateException("Chỉ trưởng nhóm mới được xóa thành viên");
                    }
                    Map<String, Object> updates = new HashMap<>();
                    updates.put("members", FieldValue.arrayRemove(memberId));
                    updates.put("admins", FieldValue.arrayRemove(memberId));
                    updates.put("unreadCount." + memberId, FieldValue.delete());
                    updates.put("typing." + memberId, FieldValue.delete());
                    putLastMessage(updates, text, event);
                    transaction.update(convRef, updates);
                    transaction.set(msgRef, systemMessage(text, event));
                    return null;
                })
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    public void leaveGroup(@NonNull String conversationId,
                           @NonNull String myUid,
                           @NonNull String myName,
                           @NonNull ChatRepo.CompleteCallback callback) {
        leaveGroup(conversationId, myUid, myName, null, null, callback);
    }

    public void leaveGroup(@NonNull String conversationId,
                           @NonNull String myUid,
                           @NonNull String myName,
                           @Nullable String newAdminUid,
                           @Nullable String newAdminName,
                           @NonNull ChatRepo.CompleteCallback callback) {
        boolean transferring = newAdminUid != null && !newAdminUid.isEmpty();
        String text = transferring
                ? orSomeone(myName) + " đã bổ nhiệm " + orSomeone(newAdminName) + " làm trưởng nhóm và rời nhóm"
                : orSomeone(myName) + " đã rời nhóm";
        Map<String, Object> event = transferring
                ? systemEvent(MessageText.SYS_TRANSFER_ADMIN, myName,
                        Collections.singletonList(orSomeone(newAdminName)), null)
                : systemEvent(MessageText.SYS_LEAVE, myName, null, null);
        DocumentReference convRef = conversationRef(conversationId);
        DocumentReference msgRef = convRef.collection(Constants.KEY_SUBCOLLECTION_MESSAGES).document();

        db.runTransaction((Transaction.Function<Void>) transaction -> {
                    DocumentSnapshot snap = transaction.get(convRef);
                    if (!snap.exists()) return null;
                    List<String> members = toStringList(snap.get("members"));
                    List<String> admins = toStringList(snap.get("admins"));
                    members.remove(myUid);
                    admins.remove(myUid);

                    if (members.isEmpty()) {
                        transaction.delete(convRef);
                        return null;
                    }
                    if (newAdminUid != null && members.contains(newAdminUid)) {
                        if (!admins.contains(newAdminUid)) {
                            admins.add(newAdminUid);
                        }
                    } else if (admins.isEmpty()) {
                        admins.add(members.get(0));
                    }
                    Map<String, Object> updates = new HashMap<>();
                    updates.put("members", members);
                    updates.put("admins", admins);
                    updates.put("unreadCount." + myUid, FieldValue.delete());
                    updates.put("typing." + myUid, FieldValue.delete());
                    putLastMessage(updates, text, event);
                    transaction.update(convRef, updates);
                    transaction.set(msgRef, systemMessage(text, event));
                    return null;
                })
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    public void disbandGroup(@NonNull String conversationId,
                             @NonNull String myUid,
                             @NonNull ChatRepo.CompleteCallback callback) {
        DocumentReference convRef = conversationRef(conversationId);
        db.runTransaction((Transaction.Function<Void>) transaction -> {
                    DocumentSnapshot snap = transaction.get(convRef);
                    if (!snap.exists()) return null;
                    List<String> admins = toStringList(snap.get("admins"));
                    if (!admins.contains(myUid)) {
                        throw new IllegalStateException("Chỉ trưởng nhóm mới có quyền giải tán nhóm");
                    }
                    transaction.delete(convRef);
                    return null;
                })
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    public void renameGroup(@NonNull String conversationId,
                            @NonNull String myName,
                            @NonNull String newName,
                            @NonNull ChatRepo.CompleteCallback callback) {
        String text = orSomeone(myName) + " đã đổi tên nhóm thành \"" + newName + "\"";
        Map<String, Object> event = systemEvent(MessageText.SYS_RENAME, myName, null, newName);
        DocumentReference convRef = conversationRef(conversationId);
        Map<String, Object> updates = new HashMap<>();
        updates.put("groupName", newName);
        putLastMessage(updates, text, event);

        WriteBatch batch = db.batch();
        batch.update(convRef, updates);
        batch.set(convRef.collection(Constants.KEY_SUBCOLLECTION_MESSAGES).document(), systemMessage(text, event));
        commit(batch, callback);
    }

    public void updateGroupAvatar(@NonNull String conversationId,
                                  @NonNull String myName,
                                  @Nullable String avatarUrl,
                                  @NonNull ChatRepo.CompleteCallback callback) {
        boolean remove = avatarUrl == null || avatarUrl.isEmpty();
        String text = orSomeone(myName) + (remove ? " đã gỡ ảnh nhóm" : " đã đổi ảnh nhóm");
        Map<String, Object> event = systemEvent(
                remove ? MessageText.SYS_AVATAR_REMOVE : MessageText.SYS_AVATAR, myName, null, null);
        DocumentReference convRef = conversationRef(conversationId);
        Map<String, Object> updates = new HashMap<>();
        updates.put("groupAvatar", remove ? "" : avatarUrl);
        putLastMessage(updates, text, event);

        WriteBatch batch = db.batch();
        batch.update(convRef, updates);
        batch.set(convRef.collection(Constants.KEY_SUBCOLLECTION_MESSAGES).document(), systemMessage(text, event));
        commit(batch, callback);
    }

    public void setNickname(@NonNull String conversationId,
                            @NonNull String conversationType,
                            @NonNull List<String> members,
                            @NonNull String myUid,
                            @NonNull String myName,
                            @NonNull String targetUid,
                            @NonNull String targetName,
                            @Nullable String nickname,
                            @NonNull ChatRepo.CompleteCallback callback) {
        String nick = nickname != null ? nickname.trim() : "";
        boolean self = targetUid.equals(myUid);
        boolean cleared = nick.isEmpty();
        String text;
        if (self) {
            text = orSomeone(myName) + (cleared
                    ? " đã gỡ biệt danh của mình"
                    : " đã đặt biệt danh của mình là " + nick);
        } else {
            text = orSomeone(myName) + (cleared
                    ? " đã gỡ biệt danh của " + orSomeone(targetName)
                    : " đã đặt biệt danh cho " + orSomeone(targetName) + " là " + nick);
        }
        Map<String, Object> event = systemEvent(MessageText.SYS_NICKNAME, myName,
                self ? null : Collections.singletonList(targetName), null);
        event.put("systemNickname", nick);

        DocumentReference convRef = conversationRef(conversationId);
        Map<String, Object> nicknames = new HashMap<>();
        nicknames.put(targetUid, cleared ? FieldValue.delete() : nick);

        Map<String, Object> conv = new HashMap<>();
        conv.put("type", conversationType);
        if (Constants.CONVERSATION_TYPE_DIRECT.equals(conversationType)) {
            conv.put("members", members);
        }
        conv.put("nicknames", nicknames);
        putLastMessage(conv, text, event);

        WriteBatch batch = db.batch();
        batch.set(convRef, conv, SetOptions.merge());
        batch.set(convRef.collection(Constants.KEY_SUBCOLLECTION_MESSAGES).document(), systemMessage(text, event));
        commit(batch, callback);
    }

    public ListenerRegistration listenGroup(@NonNull String conversationId, @NonNull GroupListener listener) {
        return conversationRef(conversationId).addSnapshotListener((doc, error) -> {
            if (error != null) {
                listener.onError(error.getMessage());
                return;
            }
            if (doc == null || !doc.exists()) {
                listener.onGroup(null);
                return;
            }
            listener.onGroup(ChatRepo.parseConversation(doc));
        });
    }

    private static Map<String, Object> systemEvent(@NonNull String action,
                                                   @Nullable String actorName,
                                                   @Nullable List<String> targetNames,
                                                   @Nullable String groupName) {
        Map<String, Object> e = new HashMap<>();
        e.put("systemAction", action);
        e.put("actorName", actorName != null ? actorName : "");
        e.put("targetNames", targetNames != null ? new ArrayList<>(targetNames) : new ArrayList<>());
        if (groupName != null) e.put("systemGroupName", groupName);
        return e;
    }

    private static Map<String, Object> lastSystemOf(@NonNull Map<String, Object> event) {
        Map<String, Object> s = new HashMap<>();
        s.put("action", event.get("systemAction"));
        s.put("actorName", event.get("actorName"));
        s.put("targetNames", event.get("targetNames"));
        if (event.containsKey("systemGroupName")) s.put("groupName", event.get("systemGroupName"));
        if (event.containsKey("systemNickname")) s.put("nickname", event.get("systemNickname"));
        return s;
    }

    private static String orSomeone(@Nullable String name) {
        return name == null || name.trim().isEmpty() ? "Một thành viên" : name;
    }

    private static Map<String, Object> systemMessage(@NonNull String text, @NonNull Map<String, Object> event) {
        Map<String, Object> msg = new HashMap<>(event);
        msg.put("senderId", "");
        msg.put("type", Constants.MSG_TYPE_SYSTEM);
        msg.put("text", text);
        msg.put("attachments", new ArrayList<>());
        msg.put("seenBy", new ArrayList<>());
        msg.put("isRecalled", false);
        msg.put("isPinned", false);
        msg.put("createdAt", FieldValue.serverTimestamp());
        return msg;
    }

    private static void putLastMessage(@NonNull Map<String, Object> updates,
                                       @NonNull String text,
                                       @NonNull Map<String, Object> event) {
        updates.put("lastMessage", text);
        updates.put("lastMessageType", Constants.MSG_TYPE_SYSTEM);
        updates.put("lastSystem", lastSystemOf(event));
        updates.put("lastFileName", FieldValue.delete());
        updates.put("lastCallType", FieldValue.delete());
        updates.put("lastCallStatus", FieldValue.delete());
        updates.put("lastSenderId", "");
        updates.put("lastMessageTime", FieldValue.serverTimestamp());
    }

    private static void commit(@NonNull WriteBatch batch, @NonNull ChatRepo.CompleteCallback callback) {
        batch.commit()
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    public static String joinNames(@NonNull List<String> names) {
        if (names.isEmpty()) return "";
        if (names.size() == 1) return names.get(0);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < names.size() - 1; i++) {
            if (i > 0) sb.append(", ");
            sb.append(names.get(i));
        }
        return sb.append(" và ").append(names.get(names.size() - 1)).toString();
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
}
