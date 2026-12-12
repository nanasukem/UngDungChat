package com.cocotalk.application.ui.contacts;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.cocotalk.application.R;
import com.cocotalk.application.data.repository.FriendRepo;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.Collections;
import java.util.List;

/**
 * ViewModel cho tab Danh bạ (Người 1 – tuần 3).
 * Giữ listener Firestore trong ViewModel để xoay màn hình không mất dữ liệu
 * và tự gỡ listener khi ViewModel bị huỷ.
 */
public class ContactsViewModel extends ViewModel {

    private final FriendRepo friendRepo = new FriendRepo();

    private final MutableLiveData<List<FriendRepo.FriendItem>> incomingRequests =
            new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<List<FriendRepo.FriendItem>> sentRequests =
            new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<List<FriendRepo.FriendItem>> acceptedFriends =
            new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<Integer> toastMessageRes = new MutableLiveData<>();
    private final MutableLiveData<String> toastMessageText = new MutableLiveData<>();
    private final MutableLiveData<String> errorMessage = new MutableLiveData<>();

    private ListenerRegistration friendsListener;
    private String listeningUid;

    public LiveData<List<FriendRepo.FriendItem>> getIncomingRequests() { return incomingRequests; }
    public LiveData<List<FriendRepo.FriendItem>> getSentRequests() { return sentRequests; }
    public LiveData<List<FriendRepo.FriendItem>> getAcceptedFriends() { return acceptedFriends; }
    public LiveData<Integer> getToastMessageRes() { return toastMessageRes; }
    public LiveData<String> getToastMessageText() { return toastMessageText; }
    public LiveData<String> getErrorMessage() { return errorMessage; }

    public void startListening(@NonNull String currentUid) {
        if (friendsListener != null && currentUid.equals(listeningUid)) {
            return;
        }
        stopListening();
        listeningUid = currentUid;
        friendsListener = friendRepo.listenFriendsAndRequests(currentUid, new FriendRepo.FriendsListCallback() {
            @Override
            public void onResult(List<FriendRepo.FriendItem> incoming,
                                 List<FriendRepo.FriendItem> sent,
                                 List<FriendRepo.FriendItem> accepted) {
                incomingRequests.postValue(incoming);
                sentRequests.postValue(sent);
                acceptedFriends.postValue(accepted);
            }

            @Override
            public void onError(String message) {
                errorMessage.postValue(message);
            }
        });
    }

    public void acceptRequest(@NonNull String currentUid,
                              @NonNull String friendUid,
                              @NonNull String friendName,
                              @NonNull android.content.Context context) {
        friendRepo.acceptFriendRequest(currentUid, friendUid, new FriendRepo.CompleteCallback() {
            @Override
            public void onSuccess() {
                String msg = context.getString(R.string.msg_became_friends, friendName);
                toastMessageText.postValue(msg);
                com.cocotalk.application.notification.FriendNotifier.showBecameFriends(
                        context.getApplicationContext(), currentUid, friendUid, friendName);
            }

            @Override
            public void onError(String message) {
                errorMessage.postValue(message);
            }
        });
    }

    public void declineOrCancelRequest(@NonNull String currentUid,
                                       @NonNull String friendUid,
                                       boolean isSentByMe) {
        friendRepo.declineOrCancelFriendRequest(currentUid, friendUid, new FriendRepo.CompleteCallback() {
            @Override
            public void onSuccess() {
                toastMessageRes.postValue(isSentByMe
                        ? R.string.msg_friend_request_canceled
                        : R.string.msg_friend_request_declined);
            }

            @Override
            public void onError(String message) {
                errorMessage.postValue(message);
            }
        });
    }

    public void unfriend(@NonNull String currentUid, @NonNull String friendUid) {
        friendRepo.unfriend(currentUid, friendUid, new FriendRepo.CompleteCallback() {
            @Override
            public void onSuccess() {
                toastMessageRes.postValue(R.string.msg_unfriend_success);
            }

            @Override
            public void onError(String message) {
                errorMessage.postValue(message);
            }
        });
    }

    public void updateNickname(@NonNull String currentUid,
                               @NonNull String friendUid,
                               @NonNull String nickname) {
        friendRepo.updateFriendNickname(currentUid, friendUid, nickname, new FriendRepo.CompleteCallback() {
            @Override
            public void onSuccess() {
                boolean removed = nickname.trim().isEmpty();
                toastMessageRes.postValue(removed
                        ? R.string.msg_friend_nickname_removed
                        : R.string.msg_friend_nickname_updated);
            }

            @Override
            public void onError(String message) {
                errorMessage.postValue(message);
            }
        });
    }

    public void blockUser(@NonNull String currentUid, @NonNull String friendUid) {
        friendRepo.blockUser(currentUid, friendUid, new FriendRepo.CompleteCallback() {
            @Override
            public void onSuccess() {
                toastMessageRes.postValue(R.string.msg_user_blocked);
            }

            @Override
            public void onError(String message) {
                errorMessage.postValue(message);
            }
        });
    }

    public void clearToast() {
        toastMessageRes.setValue(null);
    }

    public void clearToastText() {
        toastMessageText.setValue(null);
    }

    public void clearError() {
        errorMessage.setValue(null);
    }

    private void stopListening() {
        if (friendsListener != null) {
            friendsListener.remove();
            friendsListener = null;
        }
        listeningUid = null;
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        stopListening();
    }
}
