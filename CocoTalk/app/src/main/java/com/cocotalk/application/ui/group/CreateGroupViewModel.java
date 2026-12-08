package com.cocotalk.application.ui.group;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.cocotalk.application.CloudinaryManager;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.ChatRepo;
import com.cocotalk.application.data.repository.FriendRepo;
import com.cocotalk.application.data.repository.GroupRepo;
import com.cocotalk.application.data.repository.UserRepo;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * ViewModel cho màn hình Tạo nhóm / Thêm thành viên.
 * Tải danh sách bạn bè (đã chấp nhận), bỏ những người đã ở trong nhóm, rồi tạo nhóm hoặc thêm vào nhóm.
 */
public class CreateGroupViewModel extends ViewModel {

    private final FriendRepo friendRepo = new FriendRepo();
    private final GroupRepo groupRepo = new GroupRepo();
    private final UserRepo userRepo = new UserRepo();

    private final MutableLiveData<List<FriendRepo.FriendItem>> friends = new MutableLiveData<>();
    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<String> error = new MutableLiveData<>();
    /** Id nhóm vừa tạo (chế độ tạo) hoặc id nhóm đã thêm xong (chế độ thêm). */
    private final MutableLiveData<String> done = new MutableLiveData<>();

    private ListenerRegistration friendsListener;
    private String myUid;
    private String myName = "";
    /** Link ảnh nhóm vừa upload (để mở màn hình chat có ảnh ngay); null nếu không đặt ảnh. */
    @Nullable
    private String createdAvatarUrl;
    private final Set<String> excluded = new HashSet<>();

    public LiveData<List<FriendRepo.FriendItem>> getFriends() { return friends; }
    public LiveData<Boolean> getLoading() { return loading; }
    public LiveData<String> getError() { return error; }
    public LiveData<String> getDone() { return done; }

    /** @param existingMembers thành viên đã ở trong nhóm (chế độ thêm) – không hiện trong danh sách */
    public void start(@NonNull String uid, @Nullable List<String> existingMembers) {
        if (friendsListener != null) return;
        myUid = uid;
        if (existingMembers != null) excluded.addAll(existingMembers);

        userRepo.getUserByUid(uid, new UserRepo.UserCallback() {
            @Override
            public void onResult(@Nullable User user) {
                String name = GroupMemberAdapter.displayName(user);
                if (!name.isEmpty()) myName = name;
            }

            @Override
            public void onError(String message) { }
        });

        loading.setValue(true);
        friendsListener = friendRepo.listenFriendsAndRequests(uid, new FriendRepo.FriendsListCallback() {
            @Override
            public void onResult(List<FriendRepo.FriendItem> incoming,
                                 List<FriendRepo.FriendItem> sent,
                                 List<FriendRepo.FriendItem> accepted) {
                List<FriendRepo.FriendItem> list = new ArrayList<>();
                for (FriendRepo.FriendItem item : accepted) {
                    if (!excluded.contains(item.getUser().getUid())) list.add(item);
                }
                loading.postValue(false);
                friends.postValue(list);
            }

            @Override
            public void onError(String message) {
                loading.postValue(false);
                friends.postValue(Collections.emptyList());
                error.postValue(message);
            }
        });
    }

    /** Tên của mình (dùng cho tin hệ thống); rỗng nếu chưa tải xong. */
    @NonNull
    public String getMyName() { return myName; }

    @Nullable
    public String getCreatedAvatarUrl() { return createdAvatarUrl; }

    /**
     * Tạo nhóm. Nếu có chọn ảnh nhóm thì upload lên Cloudinary (unsigned preset) trước,
     * xong mới tạo document nhóm với groupAvatar = link ảnh.
     */
    public void createGroup(@NonNull Context context,
                            @NonNull String groupName,
                            @NonNull List<String> friendIds,
                            @Nullable Uri avatarUri) {
        loading.setValue(true);
        if (avatarUri == null) {
            doCreate(groupName, friendIds, null);
            return;
        }
        Context app = context.getApplicationContext();
        GroupInfoViewModel.keepReadPermission(app, avatarUri);
        CloudinaryManager.init(app);
        CloudinaryManager.uploadImage(avatarUri, new CloudinaryManager.UploadListener() {
            @Override
            public void onSuccess(String url) {
                GroupInfoViewModel.releaseReadPermission(app, avatarUri);
                doCreate(groupName, friendIds, url);
            }

            @Override
            public void onError(String message) {
                GroupInfoViewModel.releaseReadPermission(app, avatarUri);
                // Callback của Cloudinary chạy ở luồng nền → dùng postValue
                loading.postValue(false);
                error.postValue(message);
            }
        });
    }

    private void doCreate(@NonNull String groupName,
                          @NonNull List<String> friendIds,
                          @Nullable String avatarUrl) {
        createdAvatarUrl = avatarUrl;
        groupRepo.createGroup(myUid, nameOrDefault(), groupName, friendIds, avatarUrl,
                new GroupRepo.CreateCallback() {
                    @Override
                    public void onSuccess(@NonNull String conversationId) {
                        loading.postValue(false);
                        done.postValue(conversationId);
                    }

                    @Override
                    public void onError(String message) {
                        loading.postValue(false);
                        error.postValue(message);
                    }
                });
    }

    public void addMembers(@NonNull String conversationId,
                           @NonNull List<String> ids,
                           @NonNull List<String> names) {
        loading.setValue(true);
        groupRepo.addMembers(conversationId, nameOrDefault(), ids, names, new ChatRepo.CompleteCallback() {
            @Override
            public void onSuccess() {
                loading.setValue(false);
                done.setValue(conversationId);
            }

            @Override
            public void onError(String message) {
                loading.setValue(false);
                error.setValue(message);
            }
        });
    }

    private String nameOrDefault() {
        return myName; // tên trống → mỗi máy tự hiện "Một thành viên" / "A member"
    }

    @Override
    protected void onCleared() {
        if (friendsListener != null) {
            friendsListener.remove();
            friendsListener = null;
        }
    }
}
