package com.cocotalk.application.data.repository;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.cocotalk.application.data.model.FriendRequest;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.utils.Constants;
import com.cocotalk.application.utils.MessageText;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

public class FriendRepo {
    private final FirebaseFirestore db;

    public interface FriendRelationCallback {
        void onResult(@Nullable FriendRequest relation);
        void onError(String message);
    }

    public interface CompleteCallback {
        void onSuccess();
        void onError(String message);
    }

    public static class FriendItem {
        private final FriendRequest request;
        private final User user;

        public FriendItem(FriendRequest request, User user) {
            this.request = request;
            this.user = user;
        }

        public FriendRequest getRequest() { return request; }
        public User getUser() { return user; }
    }

    public interface FriendsListCallback {
        void onResult(List<FriendItem> incomingRequests,
                      List<FriendItem> sentRequests,
                      List<FriendItem> acceptedFriends);
        void onError(String message);
    }

    public interface BlockedListCallback {
        void onResult(@NonNull List<FriendItem> blockedUsers);
        void onError(String message);
    }

    public interface BlockStateCallback {
        void onState(boolean iBlockedThem, boolean theyBlockedMe);
    }

    public FriendRepo() {
        this.db = FirebaseFirestore.getInstance();
    }

    /**
     * Kiểm tra quan hệ bạn bè hiện tại giữa currentUid và targetUid
     * tại users/{currentUid}/friends/{targetUid}.
     */
    public void getFriendRelation(@NonNull String currentUid,
                                  @NonNull String targetUid,
                                  @NonNull FriendRelationCallback callback) {
        db.collection(Constants.KEY_COLLECTION_USERS)
                .document(currentUid)
                .collection(Constants.KEY_SUBCOLLECTION_FRIENDS)
                .document(targetUid)
                .get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot.exists()) {
                        FriendRequest request = snapshot.toObject(FriendRequest.class);
                        if (request != null && (request.getFriendUid() == null || request.getFriendUid().isEmpty())) {
                            request.setFriendUid(snapshot.getId());
                        }
                        callback.onResult(request);
                    } else {
                        callback.onResult(null);
                    }
                })
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    /** Lắng nghe realtime quan hệ bạn bè giữa currentUid và targetUid (cho banner trong màn hình Chat). */
    public ListenerRegistration listenFriendRelation(@NonNull String currentUid,
                                                     @NonNull String targetUid,
                                                     @NonNull FriendRelationCallback callback) {
        return db.collection(Constants.KEY_COLLECTION_USERS)
                .document(currentUid)
                .collection(Constants.KEY_SUBCOLLECTION_FRIENDS)
                .document(targetUid)
                .addSnapshotListener((snapshot, error) -> {
                    if (error != null) {
                        callback.onError(error.getMessage());
                        return;
                    }
                    if (snapshot != null && snapshot.exists()) {
                        FriendRequest request = snapshot.toObject(FriendRequest.class);
                        if (request != null && (request.getFriendUid() == null || request.getFriendUid().isEmpty())) {
                            request.setFriendUid(snapshot.getId());
                        }
                        callback.onResult(request);
                    } else {
                        callback.onResult(null);
                    }
                });
    }

    /**
     * Realtime danh sách lời mời kết bạn và danh sách bạn bè.
     */
    public ListenerRegistration listenFriendsAndRequests(@NonNull String currentUid,
                                                         @NonNull FriendsListCallback callback) {
        return db.collection(Constants.KEY_COLLECTION_USERS)
                .document(currentUid)
                .collection(Constants.KEY_SUBCOLLECTION_FRIENDS)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        callback.onError(error.getMessage());
                        return;
                    }
                    if (snapshots == null || snapshots.isEmpty()) {
                        callback.onResult(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
                        return;
                    }

                    List<FriendRequest> rawList = new ArrayList<>();
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        FriendRequest req = doc.toObject(FriendRequest.class);
                        if (req != null) {
                            if (req.getFriendUid() == null || req.getFriendUid().isEmpty()) {
                                req.setFriendUid(doc.getId());
                            }
                            rawList.add(req);
                        }
                    }

                    if (rawList.isEmpty()) {
                        callback.onResult(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
                        return;
                    }

                    List<FriendItem> incoming = new ArrayList<>();
                    List<FriendItem> sent = new ArrayList<>();
                    List<FriendItem> accepted = new ArrayList<>();
                    AtomicInteger remaining = new AtomicInteger(rawList.size());

                    for (FriendRequest req : rawList) {
                        String otherUid = req.getFriendUid();
                        db.collection(Constants.KEY_COLLECTION_USERS)
                                .document(otherUid)
                                .get()
                                .addOnCompleteListener(task -> {
                                    User user = null;
                                    if (task.isSuccessful() && task.getResult() != null && task.getResult().exists()) {
                                        user = UserRepo.parseUserSnapshot(task.getResult());
                                    }
                                    if (user == null) {
                                        user = new User(otherUid, "", otherUid, "");
                                        user.setOnline(false);
                                    }

                                    FriendItem item = new FriendItem(req, user);
                                    synchronized (rawList) {
                                        if (Constants.FRIEND_STATUS_ACCEPTED.equals(req.getStatus())) {
                                            accepted.add(item);
                                        } else if (Constants.FRIEND_STATUS_PENDING.equals(req.getStatus())) {
                                            if (currentUid.equals(req.getSenderUid())) {
                                                sent.add(item);
                                            } else {
                                                incoming.add(item);
                                            }
                                        }
                                    }

                                    if (remaining.decrementAndGet() == 0) {
                                        Comparator<FriendItem> byNewest = (a, b) ->
                                                Long.compare(b.getRequest().getCreatedAt(), a.getRequest().getCreatedAt());
                                        Collections.sort(incoming, byNewest);
                                        Collections.sort(sent, byNewest);
                                        Collections.sort(accepted, (a, b) -> {
                                            boolean aOnline = a.getUser().isOnline();
                                            boolean bOnline = b.getUser().isOnline();
                                            if (aOnline != bOnline) return aOnline ? -1 : 1;
                                            String aName = effectiveName(a).toLowerCase(Locale.ROOT);
                                            String bName = effectiveName(b).toLowerCase(Locale.ROOT);
                                            return aName.compareTo(bName);
                                        });
                                        callback.onResult(incoming, sent, accepted);
                                    }
                                });
                    }
                });
    }

    /**
     * Gửi lời mời kết bạn: Ghi 2 chiều trong cùng một WriteBatch theo đúng quy ước:
     * - users/{currentUid}/friends/{targetUid}: status = pending, senderUid = currentUid
     * - users/{targetUid}/friends/{currentUid}: status = pending, senderUid = currentUid
     */
    public void sendFriendRequest(@NonNull String currentUid,
                                  @NonNull String targetUid,
                                  @NonNull CompleteCallback callback) {
        long now = System.currentTimeMillis();

        DocumentReference myFriendRef = db.collection(Constants.KEY_COLLECTION_USERS)
                .document(currentUid)
                .collection(Constants.KEY_SUBCOLLECTION_FRIENDS)
                .document(targetUid);

        DocumentReference theirFriendRef = db.collection(Constants.KEY_COLLECTION_USERS)
                .document(targetUid)
                .collection(Constants.KEY_SUBCOLLECTION_FRIENDS)
                .document(currentUid);

        FriendRequest mySide = new FriendRequest(
                targetUid,
                currentUid,
                Constants.FRIEND_STATUS_PENDING,
                "",
                now
        );

        FriendRequest theirSide = new FriendRequest(
                currentUid,
                currentUid,
                Constants.FRIEND_STATUS_PENDING,
                "",
                now
        );

        WriteBatch batch = db.batch();
        batch.set(myFriendRef, mySide);
        batch.set(theirFriendRef, theirSide);

        batch.commit()
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    /**
     * Chấp nhận lời mời kết bạn: Cập nhật 2 chiều trong cùng một WriteBatch sang status = accepted.
     */
    public void acceptFriendRequest(@NonNull String currentUid,
                                    @NonNull String friendUid,
                                    @NonNull CompleteCallback callback) {
        DocumentReference myFriendRef = db.collection(Constants.KEY_COLLECTION_USERS)
                .document(currentUid)
                .collection(Constants.KEY_SUBCOLLECTION_FRIENDS)
                .document(friendUid);

        DocumentReference theirFriendRef = db.collection(Constants.KEY_COLLECTION_USERS)
                .document(friendUid)
                .collection(Constants.KEY_SUBCOLLECTION_FRIENDS)
                .document(currentUid);

        WriteBatch batch = db.batch();
        batch.update(myFriendRef, "status", Constants.FRIEND_STATUS_ACCEPTED);
        batch.update(theirFriendRef, "status", Constants.FRIEND_STATUS_ACCEPTED);

        batch.commit()
                .addOnSuccessListener(unused -> {
                    createFriendAcceptedConversation(currentUid, friendUid);
                    callback.onSuccess();
                })
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    /**
     * Sau khi đồng ý kết bạn, tự động tạo/cập nhật cuộc trò chuyện 1-1 và ghi tin hệ thống
     * Cuộc trò chuyện hiện ngay trong tab Tin nhắn của cả 2 phía.
     */
    private void createFriendAcceptedConversation(@NonNull String accepterUid,
                                                  @NonNull String senderUid) {
        final String[] names = new String[]{"", ""};
        AtomicInteger remaining = new AtomicInteger(2);

        Runnable writeConversation = () -> {
            long now = System.currentTimeMillis();
            String conversationId = ChatRepo.directConversationId(accepterUid, senderUid);
            List<String> members = new ArrayList<>(Arrays.asList(accepterUid, senderUid));
            Collections.sort(members);

            String accepterName = names[0];
            String senderName = names[1];
            List<String> targetNames = Collections.singletonList(senderName);

            DocumentReference convRef = db.collection(Constants.KEY_COLLECTION_CONVERSATIONS)
                    .document(conversationId);
            DocumentReference msgRef = convRef.collection(Constants.KEY_SUBCOLLECTION_MESSAGES)
                    .document();

            Map<String, Object> msgData = new HashMap<>();
            msgData.put("senderId", accepterUid);
            msgData.put("type", Constants.MSG_TYPE_SYSTEM);
            msgData.put("text", "Các bạn đã trở thành bạn bè");
            msgData.put("systemAction", MessageText.SYS_FRIEND_ACCEPTED);
            msgData.put("actorName", accepterName);
            msgData.put("targetNames", targetNames);
            msgData.put("attachments", new ArrayList<>());
            msgData.put("seenBy", Collections.singletonList(accepterUid));
            msgData.put("isRecalled", false);
            msgData.put("isPinned", false);
            msgData.put("createdAt", FieldValue.serverTimestamp());

            Map<String, Object> lastSystem = new HashMap<>();
            lastSystem.put("action", MessageText.SYS_FRIEND_ACCEPTED);
            lastSystem.put("actorUid", accepterUid);
            lastSystem.put("actorName", accepterName);
            lastSystem.put("targetNames", targetNames);

            Map<String, Object> unreadMap = new HashMap<>();
            unreadMap.put(senderUid, FieldValue.increment(1L));
            unreadMap.put(accepterUid, 0L);

            Map<String, Object> convData = new HashMap<>();
            convData.put("type", Constants.CONVERSATION_TYPE_DIRECT);
            convData.put("members", members);
            convData.put("lastMessage", "Các bạn đã trở thành bạn bè");
            convData.put("lastMessageType", Constants.MSG_TYPE_SYSTEM);
            convData.put("lastSenderId", "");
            convData.put("lastSystem", lastSystem);
            convData.put("lastMessageTime", FieldValue.serverTimestamp());
            convData.put("unreadCount", unreadMap);

            WriteBatch convBatch = db.batch();
            convBatch.set(convRef, convData, SetOptions.merge());
            convBatch.set(msgRef, msgData);
            convBatch.commit();
        };

        db.collection(Constants.KEY_COLLECTION_USERS).document(accepterUid).get()
                .addOnCompleteListener(t -> {
                    if (t.isSuccessful() && t.getResult() != null && t.getResult().exists()) {
                        String n = t.getResult().getString("displayName");
                        if (n != null) names[0] = n.trim();
                    }
                    if (remaining.decrementAndGet() == 0) writeConversation.run();
                });

        db.collection(Constants.KEY_COLLECTION_USERS).document(senderUid).get()
                .addOnCompleteListener(t -> {
                    if (t.isSuccessful() && t.getResult() != null && t.getResult().exists()) {
                        String n = t.getResult().getString("displayName");
                        if (n != null) names[1] = n.trim();
                    }
                    if (remaining.decrementAndGet() == 0) writeConversation.run();
                });
    }

    /**
     * Từ chối hoặc tự hủy lời mời kết bạn đã gửi: Xóa 2 chiều trong cùng một WriteBatch.
     */
    public void declineOrCancelFriendRequest(@NonNull String currentUid,
                                             @NonNull String friendUid,
                                             @NonNull CompleteCallback callback) {
        DocumentReference myFriendRef = db.collection(Constants.KEY_COLLECTION_USERS)
                .document(currentUid)
                .collection(Constants.KEY_SUBCOLLECTION_FRIENDS)
                .document(friendUid);

        DocumentReference theirFriendRef = db.collection(Constants.KEY_COLLECTION_USERS)
                .document(friendUid)
                .collection(Constants.KEY_SUBCOLLECTION_FRIENDS)
                .document(currentUid);

        WriteBatch batch = db.batch();
        batch.delete(myFriendRef);
        batch.delete(theirFriendRef);

        batch.commit()
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    /**
     * Hủy kết bạn: xóa 2 chiều trong cùng một WriteBatch.
     */
    public void unfriend(@NonNull String currentUid,
                         @NonNull String friendUid,
                         @NonNull CompleteCallback callback) {
        declineOrCancelFriendRequest(currentUid, friendUid, callback);
    }

    /**
     * Đặt hoặc gỡ nickname lưu ở phía currentUid.
     */
    public void updateFriendNickname(@NonNull String currentUid,
                                     @NonNull String friendUid,
                                     @NonNull String nickname,
                                     @NonNull CompleteCallback callback) {
        db.collection(Constants.KEY_COLLECTION_USERS)
                .document(currentUid)
                .collection(Constants.KEY_SUBCOLLECTION_FRIENDS)
                .document(friendUid)
                .update("nickname", nickname.trim())
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    /**
     * Chặn người dùng:
     * - currentUid: ghi status = blocked, senderUid = currentUid quản lý trong danh sách đã chặn.
     * - targetUid: xóa quan hệ bạn bè/lời mời nếu chưa phải trạng thái blocked.
     */
    public void blockUser(@NonNull String currentUid,
                          @NonNull String targetUid,
                          @NonNull CompleteCallback callback) {
        long now = System.currentTimeMillis();
        DocumentReference myFriendRef = db.collection(Constants.KEY_COLLECTION_USERS)
                .document(currentUid)
                .collection(Constants.KEY_SUBCOLLECTION_FRIENDS)
                .document(targetUid);

        DocumentReference theirFriendRef = db.collection(Constants.KEY_COLLECTION_USERS)
                .document(targetUid)
                .collection(Constants.KEY_SUBCOLLECTION_FRIENDS)
                .document(currentUid);

        FriendRequest blockedRecord = new FriendRequest(
                targetUid,
                currentUid,
                Constants.FRIEND_STATUS_BLOCKED,
                "",
                now
        );

        theirFriendRef.get().addOnCompleteListener(task -> {
            WriteBatch batch = db.batch();
            batch.set(myFriendRef, blockedRecord);
            if (task.isSuccessful() && task.getResult() != null && task.getResult().exists()) {
                String theirStatus = task.getResult().getString("status");
                if (!Constants.FRIEND_STATUS_BLOCKED.equals(theirStatus)) {
                    batch.delete(theirFriendRef);
                }
            }
            batch.commit()
                    .addOnSuccessListener(unused -> callback.onSuccess())
                    .addOnFailureListener(e -> callback.onError(e.getMessage()));
        });
    }

    /**
     * Lắng nghe realtime trạng thái chặn 2 chiều giữa myUid và otherUid cho màn hình Chat 1-1.
     */
    public ListenerRegistration listenBlockState(@NonNull String myUid,
                                                 @NonNull String otherUid,
                                                 @NonNull BlockStateCallback callback) {
        final boolean[] state = new boolean[]{false, false}; // [0]=iBlockedThem, [1]=theyBlockedMe

        ListenerRegistration r1 = db.collection(Constants.KEY_COLLECTION_USERS)
                .document(myUid)
                .collection(Constants.KEY_SUBCOLLECTION_FRIENDS)
                .document(otherUid)
                .addSnapshotListener((snap, error) -> {
                    if (error != null) return;
                    state[0] = snap != null && snap.exists()
                            && Constants.FRIEND_STATUS_BLOCKED.equals(snap.getString("status"));
                    callback.onState(state[0], state[1]);
                });

        ListenerRegistration r2 = db.collection(Constants.KEY_COLLECTION_USERS)
                .document(otherUid)
                .collection(Constants.KEY_SUBCOLLECTION_FRIENDS)
                .document(myUid)
                .addSnapshotListener((snap, error) -> {
                    if (error != null) return;
                    state[1] = snap != null && snap.exists()
                            && Constants.FRIEND_STATUS_BLOCKED.equals(snap.getString("status"));
                    callback.onState(state[0], state[1]);
                });

        return () -> {
            r1.remove();
            r2.remove();
        };
    }

    /**
     * Bỏ chặn người dùng: xóa bản ghi blocked ở users/{currentUid}/friends/{targetUid}.
     */
    public void unblockUser(@NonNull String currentUid,
                            @NonNull String targetUid,
                            @NonNull CompleteCallback callback) {
        db.collection(Constants.KEY_COLLECTION_USERS)
                .document(currentUid)
                .collection(Constants.KEY_SUBCOLLECTION_FRIENDS)
                .document(targetUid)
                .delete()
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(e.getMessage()));
    }

    /**
     * Lắng nghe realtime danh sách người dùng đã chặn bởi currentUid.
     */
    public ListenerRegistration listenBlockedUsers(@NonNull String currentUid,
                                                   @NonNull BlockedListCallback callback) {
        return db.collection(Constants.KEY_COLLECTION_USERS)
                .document(currentUid)
                .collection(Constants.KEY_SUBCOLLECTION_FRIENDS)
                .whereEqualTo("status", Constants.FRIEND_STATUS_BLOCKED)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        callback.onError(error.getMessage());
                        return;
                    }
                    if (snapshots == null || snapshots.isEmpty()) {
                        callback.onResult(new ArrayList<>());
                        return;
                    }

                    List<FriendRequest> rawList = new ArrayList<>();
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        FriendRequest req = doc.toObject(FriendRequest.class);
                        if (req != null) {
                            if (req.getFriendUid() == null || req.getFriendUid().isEmpty()) {
                                req.setFriendUid(doc.getId());
                            }
                            rawList.add(req);
                        }
                    }

                    if (rawList.isEmpty()) {
                        callback.onResult(new ArrayList<>());
                        return;
                    }

                    List<FriendItem> blocked = new ArrayList<>();
                    AtomicInteger remaining = new AtomicInteger(rawList.size());

                    for (FriendRequest req : rawList) {
                        String otherUid = req.getFriendUid();
                        db.collection(Constants.KEY_COLLECTION_USERS)
                                .document(otherUid)
                                .get()
                                .addOnCompleteListener(task -> {
                                    User user = null;
                                    if (task.isSuccessful() && task.getResult() != null && task.getResult().exists()) {
                                        user = UserRepo.parseUserSnapshot(task.getResult());
                                    }
                                    if (user == null) {
                                        user = new User(otherUid, "", otherUid, "");
                                        user.setOnline(false);
                                    }
                                    synchronized (rawList) {
                                        blocked.add(new FriendItem(req, user));
                                    }
                                    if (remaining.decrementAndGet() == 0) {
                                        Collections.sort(blocked, (a, b) ->
                                                Long.compare(b.getRequest().getCreatedAt(), a.getRequest().getCreatedAt()));
                                        callback.onResult(blocked);
                                    }
                                });
                    }
                });
    }

    private static String effectiveName(@NonNull FriendItem item) {
        String nick = item.getRequest().getNickname();
        if (nick != null && !nick.trim().isEmpty()) return nick.trim();
        String name = item.getUser().getDisplayName();
        return name != null ? name.trim() : "";
    }
}
