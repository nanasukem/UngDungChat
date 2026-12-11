package com.cocotalk.application.ui.conversations;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.cocotalk.application.data.model.Conversation;
import com.cocotalk.application.data.model.ConversationLabel;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.ChatRepo;
import com.cocotalk.application.data.repository.LabelRepo;
import com.cocotalk.application.data.repository.UserRepo;
import com.cocotalk.application.utils.Constants;
import com.cocotalk.application.utils.SampleData;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Giữ danh sách cuộc trò chuyện và thông tin người dùng liên quan.
 * Dữ liệu nằm trong ViewModel nên khi xoay màn hình không phải tải lại.
 */
public class ConversationsViewModel extends ViewModel {
    private final ChatRepo chatRepo = new ChatRepo();
    private final UserRepo userRepo = new UserRepo();
    private final LabelRepo labelRepo = new LabelRepo();

    private final MutableLiveData<List<Conversation>> conversations = new MutableLiveData<>();
    private final MutableLiveData<Map<String, User>> users = new MutableLiveData<>(new HashMap<>());
    private final MutableLiveData<String> error = new MutableLiveData<>();
    /** Thẻ phân loại của mình (users/{uid}/labels). */
    private final MutableLiveData<List<ConversationLabel>> labels = new MutableLiveData<>(new ArrayList<>());
    /** uid bạn bè; null = chưa tải xong (khi đó chưa xác định được "người lạ"). */
    private final MutableLiveData<Set<String>> friendUids = new MutableLiveData<>();

    // Bộ lọc đang chọn – giữ trong ViewModel để xoay màn hình không bị mất
    private boolean filterUnreadOnly;
    private final Set<String> filterLabelIds = new HashSet<>();
    private boolean filterStrangers;
    private boolean filterGroupsOnly;

    private final Map<String, User> userCache = new HashMap<>();
    private final Set<String> loadingUids = new HashSet<>();
    private ListenerRegistration registration;
    private ListenerRegistration labelsRegistration;
    private ListenerRegistration friendsRegistration;
    private String myUid;

    public LiveData<List<Conversation>> getConversations() { return conversations; }
    public LiveData<Map<String, User>> getUsers() { return users; }
    public LiveData<String> getError() { return error; }
    public LiveData<List<ConversationLabel>> getLabels() { return labels; }
    public LiveData<Set<String>> getFriendUids() { return friendUids; }

    public boolean isFilterUnreadOnly() { return filterUnreadOnly; }
    public void setFilterUnreadOnly(boolean value) { filterUnreadOnly = value; }
    @NonNull public Set<String> getFilterLabelIds() { return filterLabelIds; }
    public boolean isFilterStrangers() { return filterStrangers; }
    public void setFilterStrangers(boolean value) { filterStrangers = value; }
    public boolean isFilterGroupsOnly() { return filterGroupsOnly; }
    public void setFilterGroupsOnly(boolean value) { filterGroupsOnly = value; }

    public void clearFilters() {
        filterUnreadOnly = false;
        filterLabelIds.clear();
        filterStrangers = false;
        filterGroupsOnly = false;
    }

    public void start(@NonNull String uid) {
        if (registration != null || uid.equals(myUid) && conversations.getValue() != null) return;
        myUid = uid;

        if (SampleData.ENABLED) {
            userCache.putAll(SampleData.users());
            users.setValue(new HashMap<>(userCache));
            conversations.setValue(SampleData.conversations(uid));
            friendUids.setValue(new HashSet<>(userCache.keySet()));
            return;
        }

        labelsRegistration = labelRepo.listenLabels(uid, new LabelRepo.LabelsCallback() {
            @Override
            public void onResult(@NonNull List<ConversationLabel> list) {
                // Thẻ vừa bị xóa thì bỏ khỏi bộ lọc
                Set<String> ids = new HashSet<>();
                for (ConversationLabel l : list) ids.add(l.getId());
                filterLabelIds.retainAll(ids);
                labels.setValue(list);
            }

            @Override
            public void onError(String message) {
                error.setValue(message);
            }
        });
        friendsRegistration = labelRepo.listenFriendUids(uid, new LabelRepo.FriendUidsCallback() {
            @Override
            public void onResult(@NonNull Set<String> uids) {
                friendUids.setValue(uids);
            }

            @Override
            public void onError(String message) {
                error.setValue(message);
            }
        });

        registration = chatRepo.listenConversations(uid, new ChatRepo.ConversationsCallback() {
            @Override
            public void onResult(@NonNull List<Conversation> list) {
                conversations.setValue(list);
                loadMissingUsers(list);
            }

            @Override
            public void onError(String message) {
                error.setValue(message);
            }
        });
    }

    /** Lấy tên / avatar của người kia (chat 1-1) hoặc người gửi tin cuối (nhóm) – chỉ tải những người chưa có. */
    private void loadMissingUsers(@NonNull List<Conversation> list) {
        for (Conversation c : list) {
            // Nhóm: tải người gửi tin cuối để hiện "Tên: nội dung"; 1-1: tải người kia
            String other = Constants.CONVERSATION_TYPE_GROUP.equals(c.getType())
                    ? c.getLastSenderId()
                    : otherMember(c, myUid);
            if (other != null && (other.isEmpty() || other.equals(myUid))) continue;
            if (other == null || userCache.containsKey(other) || loadingUids.contains(other)) continue;
            loadingUids.add(other);
            userRepo.getUserByUid(other, new UserRepo.UserCallback() {
                @Override
                public void onResult(@Nullable User user) {
                    loadingUids.remove(other);
                    if (user != null) {
                        userCache.put(other, user);
                        users.setValue(new HashMap<>(userCache));
                    }
                }

                @Override
                public void onError(String message) {
                    loadingUids.remove(other);
                }
            });
        }
    }

    @Nullable
    public static String otherMember(@NonNull Conversation c, @Nullable String myUid) {
        if (c.getMembers() == null) return null;
        for (String uid : c.getMembers()) {
            if (uid != null && !uid.equals(myUid)) return uid;
        }
        return null;
    }

    @Override
    protected void onCleared() {
        if (registration != null) {
            registration.remove();
            registration = null;
        }
        if (labelsRegistration != null) {
            labelsRegistration.remove();
            labelsRegistration = null;
        }
        if (friendsRegistration != null) {
            friendsRegistration.remove();
            friendsRegistration = null;
        }
    }
}
