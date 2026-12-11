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

/**
 * Các thao tác Firestore của chat nhóm: tạo nhóm, thêm / xóa thành viên, rời nhóm.
 *
 * Cấu trúc document conversations/{id} của nhóm (dùng chung collection với chat 1-1):
 *   type        = "group"
 *   groupName   = tên nhóm
 *   groupAvatar = link ảnh nhóm trên Cloudinary ("" = chưa có ảnh)
 *   members     = [uid...]            – danh sách thành viên hiện tại
 *   admins      = [uid...]            – trưởng nhóm (người tạo); chỉ trưởng nhóm được xóa thành viên
 *   createdBy, createdAt
 *   nicknames   = {uid: biệt danh}   – biệt danh theo cuộc trò chuyện (chat 1-1 cũng dùng)
 *   lastMessage / lastSenderId / lastMessageTime / unreadCount – giống chat 1-1
 *
 * Mỗi thay đổi trong nhóm ghi thêm một tin type = "system" (VD "An đã thêm Bình vào nhóm")
 * để mọi người cùng thấy trong màn hình Chat.
 */
public class GroupRepo {
    private final FirebaseFirestore db;

    public interface CreateCallback {
        void onSuccess(@NonNull String conversationId);
        void onError(String message);
    }

    public interface GroupListener {
        /** @param group null nếu nhóm không còn tồn tại */
        void onGroup(@Nullable Conversation group);
        void onError(String message);
    }

    public GroupRepo() {
        this.db = FirebaseFirestore.getInstance();
    }

    private DocumentReference conversationRef(@NonNull String conversationId) {
        return db.collection(Constants.KEY_COLLECTION_CONVERSATIONS).document(conversationId);
    }

    // ===================== TẠO NHÓM =====================

    /**
     * Tạo nhóm mới gồm mình + các bạn đã chọn. Mình là trưởng nhóm.
     *
     * @param myName    tên của mình – dùng cho tin hệ thống "An đã tạo nhóm"
     * @param friendIds uid các bạn được chọn (không cần chứa myUid)
     * @param avatarUrl link ảnh nhóm đã upload lên Cloudinary; null = không đặt ảnh
     */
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

    // ===================== THÊM THÀNH VIÊN =====================

    /**
     * Thêm các bạn vào nhóm (thành viên nào cũng thêm được).
     *
     * @param myName   tên của mình
     * @param newNames tên của những người được thêm, theo cùng thứ tự với newIds
     */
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

    // ===================== XÓA THÀNH VIÊN =====================

    /** Trưởng nhóm xóa một thành viên khỏi nhóm. Kiểm tra quyền trong transaction để tránh ghi sai. */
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

    // ===================== RỜI NHÓM & GIẢI TÁN NHÓM =====================

    /**
     * Tự rời nhóm. Nếu mình là trưởng nhóm duy nhất thì chuyển quyền cho thành viên kế tiếp.
     * Nếu mình là người cuối cùng thì tự động giải tán (xóa document nhóm).
     */
    public void leaveGroup(@NonNull String conversationId,
                           @NonNull String myUid,
                           @NonNull String myName,
                           @NonNull ChatRepo.CompleteCallback callback) {
        leaveGroup(conversationId, myUid, myName, null, null, callback);
    }

    /**
     * Tự rời nhóm kèm tùy chọn truyền quyền trưởng nhóm cho một thành viên chỉ định.
     * Nếu mình là người cuối cùng thì tự động giải tán (xóa document nhóm).
     */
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
                        // Người cuối cùng rời nhóm → tự động giải tán nhóm
                        transaction.delete(convRef);
                        return null;
                    }
                    if (newAdminUid != null && members.contains(newAdminUid)) {
                        if (!admins.contains(newAdminUid)) {
                            admins.add(newAdminUid);
                        }
                    } else if (admins.isEmpty()) {
                        admins.add(members.get(0)); // dự phòng: chuyển quyền cho thành viên kế tiếp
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

    /**
     * Trưởng nhóm giải tán nhóm: kiểm tra quyền trưởng nhóm trong transaction rồi xóa document nhóm.
     */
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

    // ===================== ĐỔI TÊN NHÓM =====================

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

    // ===================== ẢNH NHÓM =====================

    /**
     * Đổi ảnh nhóm (thành viên nào cũng đổi được, giống đổi tên nhóm).
     *
     * @param avatarUrl link ảnh mới đã upload lên Cloudinary; null hoặc rỗng = gỡ ảnh nhóm
     */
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

    // ===================== BIỆT DANH =====================

    /**
     * Đặt / gỡ biệt danh cho một thành viên trong cuộc trò chuyện (dùng cho CẢ chat 1-1 và nhóm).
     * Lưu vào conversations/{id}.nicknames.{uid} nên ai trong cuộc chat cũng thấy, kèm một tin hệ thống.
     * Chat 1-1 chưa có tin nào thì document chưa tồn tại → dùng set(merge) để tạo luôn.
     *
     * @param conversationType Constants.CONVERSATION_TYPE_DIRECT hoặc _GROUP
     * @param members          thành viên (bắt buộc với chat 1-1 để tạo document)
     * @param targetName       tên thật của người được đặt biệt danh (cho tin hệ thống)
     * @param nickname         biệt danh mới; null hoặc rỗng = gỡ biệt danh
     */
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
            conv.put("members", members); // chat 1-1 có thể chưa tồn tại
        }
        conv.put("nicknames", nicknames);
        putLastMessage(conv, text, event);

        WriteBatch batch = db.batch();
        batch.set(convRef, conv, SetOptions.merge());
        batch.set(convRef.collection(Constants.KEY_SUBCOLLECTION_MESSAGES).document(), systemMessage(text, event));
        commit(batch, callback);
    }

    // ===================== LẮNG NGHE NHÓM =====================

    /** Lắng nghe realtime thông tin nhóm (tên, thành viên, trưởng nhóm). */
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

    // ===================== TIỆN ÍCH =====================

    /**
     * Dữ liệu thô của một sự kiện nhóm. Máy người xem dựng câu theo ngôn ngữ của họ
     * (MessageText.systemText); chữ tiếng Việt trong "text" chỉ để bản app cũ còn hiện được.
     */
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

    /** Bản rút gọn của sự kiện để lưu vào conversation.lastSystem (dòng xem trước). */
    private static Map<String, Object> lastSystemOf(@NonNull Map<String, Object> event) {
        Map<String, Object> s = new HashMap<>();
        s.put("action", event.get("systemAction"));
        s.put("actorName", event.get("actorName"));
        s.put("targetNames", event.get("targetNames"));
        if (event.containsKey("systemGroupName")) s.put("groupName", event.get("systemGroupName"));
        if (event.containsKey("systemNickname")) s.put("nickname", event.get("systemNickname"));
        return s;
    }

    /** Chữ dự phòng khi không có tên (chỉ dùng cho trường "text" của bản app cũ). */
    private static String orSomeone(@Nullable String name) {
        return name == null || name.trim().isEmpty() ? "Một thành viên" : name;
    }

    /** Tin hệ thống: không có người gửi (senderId rỗng) nên hiện ở giữa màn hình Chat. */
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

    /** "An", "An và Bình", "An, Bình và Chi". */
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
