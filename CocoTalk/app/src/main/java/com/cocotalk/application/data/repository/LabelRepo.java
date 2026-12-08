package com.cocotalk.application.data.repository;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.cocotalk.application.data.model.ConversationLabel;
import com.cocotalk.application.utils.Constants;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Thẻ phân loại cuộc trò chuyện (riêng từng người dùng):
 *  - users/{uid}/labels/{labelId}: name, color, conversationIds, createdAt
 * Cũng cung cấp danh sách uid bạn bè (users/{uid}/friends, status = accepted)
 * để lọc "Tin nhắn từ người lạ".
 */
public class LabelRepo {

    public interface LabelsCallback {
        void onResult(@NonNull List<ConversationLabel> labels);
        void onError(String message);
    }

    public interface FriendUidsCallback {
        void onResult(@NonNull Set<String> friendUids);
        void onError(String message);
    }

    public interface CompleteCallback {
        void onSuccess();
        void onError(String message);
    }

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    private CollectionReference labels(@NonNull String uid) {
        return db.collection(Constants.KEY_COLLECTION_USERS)
                .document(uid)
                .collection(Constants.KEY_SUBCOLLECTION_LABELS);
    }

    /** Lắng nghe realtime các thẻ của mình, cũ nhất trước (thứ tự tạo). */
    public ListenerRegistration listenLabels(@NonNull String uid, @NonNull LabelsCallback callback) {
        return labels(uid)
                .orderBy("createdAt")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        callback.onError(error.getMessage());
                        return;
                    }
                    List<ConversationLabel> list = new ArrayList<>();
                    if (snapshots != null) {
                        for (DocumentSnapshot doc : snapshots.getDocuments()) {
                            ConversationLabel label = doc.toObject(ConversationLabel.class);
                            if (label == null) continue;
                            label.setId(doc.getId());
                            if (label.getConversationIds() == null) label.setConversationIds(new ArrayList<>());
                            list.add(label);
                        }
                    }
                    callback.onResult(list);
                });
    }

    /** Lắng nghe realtime uid những người đã là bạn bè (đã chấp nhận lời mời). */
    public ListenerRegistration listenFriendUids(@NonNull String uid, @NonNull FriendUidsCallback callback) {
        return db.collection(Constants.KEY_COLLECTION_USERS)
                .document(uid)
                .collection(Constants.KEY_SUBCOLLECTION_FRIENDS)
                .whereEqualTo("status", Constants.FRIEND_STATUS_ACCEPTED)
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        callback.onError(error.getMessage());
                        return;
                    }
                    Set<String> uids = new HashSet<>();
                    if (snapshots != null) {
                        for (DocumentSnapshot doc : snapshots.getDocuments()) {
                            // users/{uid}/friends/{friendUid}: id tài liệu chính là uid người bạn
                            uids.add(doc.getId());
                        }
                    }
                    callback.onResult(uids);
                });
    }

    public void createLabel(@NonNull String uid, @NonNull String name, @NonNull String color,
                            @Nullable CompleteCallback callback) {
        ConversationLabel label = new ConversationLabel(name, color, System.currentTimeMillis());
        Map<String, Object> data = new HashMap<>();
        data.put("name", label.getName());
        data.put("color", label.getColor());
        data.put("conversationIds", label.getConversationIds());
        data.put("createdAt", label.getCreatedAt());
        labels(uid).add(data)
                .addOnSuccessListener(ref -> { if (callback != null) callback.onSuccess(); })
                .addOnFailureListener(e -> { if (callback != null) callback.onError(e.getMessage()); });
    }

    /** Đổi tên và/hoặc màu của thẻ. */
    public void updateLabel(@NonNull String uid, @NonNull String labelId,
                            @NonNull String name, @NonNull String color,
                            @Nullable CompleteCallback callback) {
        Map<String, Object> data = new HashMap<>();
        data.put("name", name);
        data.put("color", color);
        labels(uid).document(labelId).update(data)
                .addOnSuccessListener(v -> { if (callback != null) callback.onSuccess(); })
                .addOnFailureListener(e -> { if (callback != null) callback.onError(e.getMessage()); });
    }

    /** Xóa thẻ: các cuộc trò chuyện tự bỏ thẻ vì danh sách gắn thẻ nằm ngay trong tài liệu thẻ. */
    public void deleteLabel(@NonNull String uid, @NonNull String labelId,
                            @Nullable CompleteCallback callback) {
        labels(uid).document(labelId).delete()
                .addOnSuccessListener(v -> { if (callback != null) callback.onSuccess(); })
                .addOnFailureListener(e -> { if (callback != null) callback.onError(e.getMessage()); });
    }

    /**
     * Gắn đúng các thẻ trong selectedIds cho một cuộc trò chuyện, bỏ các thẻ còn lại.
     * Chỉ ghi những thẻ thực sự thay đổi, gộp trong một WriteBatch.
     */
    public void setConversationLabels(@NonNull String uid, @NonNull String conversationId,
                                      @NonNull List<ConversationLabel> allLabels,
                                      @NonNull Set<String> selectedIds,
                                      @Nullable CompleteCallback callback) {
        WriteBatch batch = db.batch();
        int changes = 0;
        for (ConversationLabel label : allLabels) {
            if (label.getId() == null) continue;
            boolean has = label.contains(conversationId);
            boolean want = selectedIds.contains(label.getId());
            if (has == want) continue;
            batch.update(labels(uid).document(label.getId()), "conversationIds",
                    want ? FieldValue.arrayUnion(conversationId) : FieldValue.arrayRemove(conversationId));
            changes++;
        }
        if (changes == 0) {
            if (callback != null) callback.onSuccess();
            return;
        }
        batch.commit()
                .addOnSuccessListener(v -> { if (callback != null) callback.onSuccess(); })
                .addOnFailureListener(e -> { if (callback != null) callback.onError(e.getMessage()); });
    }
}
