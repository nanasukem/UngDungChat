package com.cocotalk.application.ui.search;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.cocotalk.application.R;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.data.repository.FriendRepo;
import com.cocotalk.application.data.repository.UserRepo;
import com.cocotalk.application.utils.Constants;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * ViewModel cho màn hình Tìm kiếm người dùng (Người 1 – Tuần 4).
 * Giữ từ khóa, kết quả tìm kiếm và trạng thái quan hệ bạn bè khi xoay màn hình.
 */
public class SearchUserViewModel extends ViewModel {

    public enum RelationState {
        NONE,
        PENDING_SENT,
        PENDING_RECEIVED,
        ACCEPTED,
        BLOCKED
    }

    public static class SearchUserItem {
        private final User user;
        private final RelationState relationState;
        @Nullable
        private final String nickname;

        public SearchUserItem(@NonNull User user,
                              @NonNull RelationState relationState,
                              @Nullable String nickname) {
            this.user = user;
            this.relationState = relationState;
            this.nickname = nickname;
        }

        @NonNull
        public User getUser() { return user; }

        @NonNull
        public RelationState getRelationState() { return relationState; }

        @Nullable
        public String getNickname() { return nickname; }
    }

    private final AuthRepo authRepo = new AuthRepo();
    private final UserRepo userRepo = new UserRepo();
    private final FriendRepo friendRepo = new FriendRepo();

    private final MutableLiveData<Boolean> isLoading = new MutableLiveData<>(false);
    private final MutableLiveData<List<SearchUserItem>> results = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<String> currentQuery = new MutableLiveData<>("");
    private final MutableLiveData<Integer> toastMessageRes = new MutableLiveData<>();
    private final MutableLiveData<String> errorMessage = new MutableLiveData<>();

    private final Map<String, RelationState> relationMap = new HashMap<>();
    private final Map<String, String> nicknameMap = new HashMap<>();
    private final Map<String, Boolean> blockedMap = new HashMap<>();
    private List<User> rawFoundUsers = new ArrayList<>();
    private ListenerRegistration friendsListener;
    private ListenerRegistration blockedListener;
    private String listeningUid;
    private int searchSeq = 0;

    public LiveData<Boolean> getIsLoading() { return isLoading; }
    public LiveData<List<SearchUserItem>> getResults() { return results; }
    public LiveData<String> getCurrentQuery() { return currentQuery; }
    public LiveData<Integer> getToastMessageRes() { return toastMessageRes; }
    public LiveData<String> getErrorMessage() { return errorMessage; }

    public void clearToast() { toastMessageRes.setValue(null); }
    public void clearError() { errorMessage.setValue(null); }

    public void startListeningRelations(@NonNull String uid) {
        if (uid.equals(listeningUid) && friendsListener != null) {
            return;
        }
        stopListeningRelations();
        listeningUid = uid;
        friendsListener = friendRepo.listenFriendsAndRequests(uid, new FriendRepo.FriendsListCallback() {
            @Override
            public void onResult(List<FriendRepo.FriendItem> incomingRequests,
                                 List<FriendRepo.FriendItem> sentRequests,
                                 List<FriendRepo.FriendItem> acceptedFriends) {
                relationMap.clear();
                nicknameMap.clear();

                for (FriendRepo.FriendItem item : acceptedFriends) {
                    String otherUid = item.getRequest().getFriendUid();
                    if (otherUid != null) {
                        relationMap.put(otherUid, RelationState.ACCEPTED);
                        if (item.getRequest().getNickname() != null && !item.getRequest().getNickname().trim().isEmpty()) {
                            nicknameMap.put(otherUid, item.getRequest().getNickname().trim());
                        }
                    }
                }
                for (FriendRepo.FriendItem item : sentRequests) {
                    String otherUid = item.getRequest().getFriendUid();
                    if (otherUid != null) {
                        relationMap.put(otherUid, RelationState.PENDING_SENT);
                    }
                }
                for (FriendRepo.FriendItem item : incomingRequests) {
                    String otherUid = item.getRequest().getFriendUid();
                    if (otherUid != null) {
                        relationMap.put(otherUid, RelationState.PENDING_RECEIVED);
                    }
                }
                rebuildResultItems();
            }

            @Override
            public void onError(String message) {
                // Giữ nguyên dữ liệu hiện có nếu lỗi mạng tạm thời
            }
        });

        blockedListener = friendRepo.listenBlockedUsers(uid, new FriendRepo.BlockedListCallback() {
            @Override
            public void onResult(@NonNull List<FriendRepo.FriendItem> blockedUsers) {
                blockedMap.clear();
                for (FriendRepo.FriendItem item : blockedUsers) {
                    String otherUid = item.getRequest().getFriendUid();
                    if (otherUid != null) {
                        blockedMap.put(otherUid, true);
                    }
                }
                rebuildResultItems();
            }

            @Override
            public void onError(String message) {
            }
        });
    }

    public void search(@NonNull String query) {
        String trimmed = query.trim();
        currentQuery.setValue(trimmed);
        final int seq = ++searchSeq;

        if (trimmed.isEmpty()) {
            isLoading.setValue(false);
            rawFoundUsers = new ArrayList<>();
            results.setValue(Collections.emptyList());
            return;
        }

        isLoading.setValue(true);
        userRepo.searchUsers(trimmed, new UserRepo.UsersListCallback() {
            @Override
            public void onResult(@NonNull List<User> users) {
                if (seq != searchSeq) return;
                isLoading.postValue(false);
                String myUid = authRepo.getCurrentUid();
                List<User> filtered = new ArrayList<>();
                for (User u : users) {
                    if (u.getUid() != null && !u.getUid().equals(myUid)) {
                        filtered.add(u);
                    }
                }
                rawFoundUsers = filtered;
                rebuildResultItems();
            }

            @Override
            public void onError(String message) {
                if (seq != searchSeq) return;
                isLoading.postValue(false);
                errorMessage.postValue(message);
            }
        });
    }

    private void rebuildResultItems() {
        List<SearchUserItem> built = new ArrayList<>();
        for (User u : rawFoundUsers) {
            RelationState state;
            if (Boolean.TRUE.equals(blockedMap.get(u.getUid()))) {
                state = RelationState.BLOCKED;
            } else {
                state = relationMap.get(u.getUid());
                if (state == null) {
                    state = RelationState.NONE;
                }
            }
            built.add(new SearchUserItem(u, state, nicknameMap.get(u.getUid())));
        }
        // Ưu tiên đưa bạn bè lên đầu danh sách kết quả
        Collections.sort(built, (a, b) -> {
            int pa = priorityOf(a.getRelationState());
            int pb = priorityOf(b.getRelationState());
            if (pa != pb) return Integer.compare(pa, pb);
            String na = a.getUser().getDisplayName() != null ? a.getUser().getDisplayName() : "";
            String nb = b.getUser().getDisplayName() != null ? b.getUser().getDisplayName() : "";
            return na.compareToIgnoreCase(nb);
        });
        results.postValue(built);
    }

    private int priorityOf(RelationState state) {
        if (state == RelationState.ACCEPTED) return 0;
        if (state == RelationState.PENDING_RECEIVED) return 1;
        if (state == RelationState.PENDING_SENT) return 2;
        if (state == RelationState.NONE) return 3;
        return 4;
    }

    public void sendFriendRequest(@NonNull String targetUid) {
        String myUid = authRepo.getCurrentUid();
        if (myUid == null) return;
        friendRepo.sendFriendRequest(myUid, targetUid, new FriendRepo.CompleteCallback() {
            @Override
            public void onSuccess() {
                toastMessageRes.postValue(R.string.msg_friend_request_sent);
            }

            @Override
            public void onError(String message) {
                errorMessage.postValue(message);
            }
        });
    }

    public void cancelFriendRequest(@NonNull String targetUid) {
        String myUid = authRepo.getCurrentUid();
        if (myUid == null) return;
        friendRepo.declineOrCancelFriendRequest(myUid, targetUid, new FriendRepo.CompleteCallback() {
            @Override
            public void onSuccess() {
                toastMessageRes.postValue(R.string.msg_friend_request_canceled);
            }

            @Override
            public void onError(String message) {
                errorMessage.postValue(message);
            }
        });
    }

    public void acceptFriendRequest(@NonNull String targetUid, @Nullable String targetName) {
        String myUid = authRepo.getCurrentUid();
        if (myUid == null) return;
        friendRepo.acceptFriendRequest(myUid, targetUid, new FriendRepo.CompleteCallback() {
            @Override
            public void onSuccess() {
                toastMessageRes.postValue(R.string.msg_friend_request_accepted);
                android.content.Context ctx = com.cocotalk.application.CocoTalkApp.getInstance();
                if (ctx != null) {
                    String name = (targetName != null && !targetName.trim().isEmpty())
                            ? targetName.trim()
                            : ctx.getString(R.string.unknown_user);
                    com.cocotalk.application.notification.FriendNotifier.showBecameFriends(
                            ctx, myUid, targetUid, name);
                }
            }

            @Override
            public void onError(String message) {
                errorMessage.postValue(message);
            }
        });
    }

    private void stopListeningRelations() {
        if (friendsListener != null) {
            friendsListener.remove();
            friendsListener = null;
        }
        if (blockedListener != null) {
            blockedListener.remove();
            blockedListener = null;
        }
        listeningUid = null;
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        stopListeningRelations();
    }
}
