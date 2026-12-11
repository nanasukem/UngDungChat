package com.cocotalk.application.ui.group;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.cocotalk.application.CloudinaryManager;
import com.cocotalk.application.R;
import com.cocotalk.application.data.model.Conversation;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.ChatRepo;
import com.cocotalk.application.data.repository.GroupRepo;
import com.cocotalk.application.data.repository.UserRepo;
import com.cocotalk.application.utils.Constants;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * ViewModel cho màn hình Thông tin nhóm: lắng nghe nhóm realtime, tải thông tin thành viên,
 * xóa thành viên / rời nhóm / đổi tên nhóm / đổi ảnh nhóm / đặt biệt danh.
 */
public class GroupInfoViewModel extends ViewModel {

    private final GroupRepo groupRepo = new GroupRepo();
    private final UserRepo userRepo = new UserRepo();

    private final MutableLiveData<Conversation> group = new MutableLiveData<>();
    private final MutableLiveData<Map<String, User>> users = new MutableLiveData<>(new HashMap<>());
    private final MutableLiveData<String> error = new MutableLiveData<>();
    private final MutableLiveData<Integer> toastRes = new MutableLiveData<>();
    /** true khi mình không còn trong nhóm (đã rời / bị xóa / nhóm bị xóa) → đóng màn hình. */
    private final MutableLiveData<Boolean> notMember = new MutableLiveData<>(false);
    /** true khi đang upload ảnh nhóm lên Cloudinary. */
    private final MutableLiveData<Boolean> uploadingAvatar = new MutableLiveData<>(false);

    private final Map<String, User> userCache = new HashMap<>();
    private final Map<String, Boolean> loading = new HashMap<>();
    private ListenerRegistration registration;
    private String conversationId;
    private String myUid;
    private boolean leavingOrDisbanding;

    public LiveData<Conversation> getGroup() { return group; }
    public LiveData<Map<String, User>> getUsers() { return users; }
    public LiveData<String> getError() { return error; }
    public LiveData<Integer> getToastRes() { return toastRes; }
    public LiveData<Boolean> getNotMember() { return notMember; }
    public LiveData<Boolean> getUploadingAvatar() { return uploadingAvatar; }

    public void start(@NonNull String conversationId, @NonNull String myUid) {
        if (registration != null) return;
        this.conversationId = conversationId;
        this.myUid = myUid;
        registration = groupRepo.listenGroup(conversationId, new GroupRepo.GroupListener() {
            @Override
            public void onGroup(@Nullable Conversation g) {
                if (g == null || g.getMembers() == null || !g.getMembers().contains(myUid)) {
                    notMember.setValue(true);
                    return;
                }
                group.setValue(g);
                loadMissingUsers(g.getMembers());
            }

            @Override
            public void onError(String message) {
                // Sau khi rời nhóm hoặc giải tán nhóm, Security Rules thu hồi quyền đọc
                // nên listener sẽ báo PERMISSION_DENIED — không hiện lỗi giả mà đóng màn hình.
                if (leavingOrDisbanding) {
                    notMember.setValue(true);
                    return;
                }
                error.setValue(message);
            }
        });
    }

    private void loadMissingUsers(@NonNull List<String> uids) {
        for (String uid : uids) {
            if (userCache.containsKey(uid) || loading.containsKey(uid)) continue;
            loading.put(uid, true);
            userRepo.getUserByUid(uid, new UserRepo.UserCallback() {
                @Override
                public void onResult(@Nullable User user) {
                    loading.remove(uid);
                    if (user != null) {
                        userCache.put(uid, user);
                        users.setValue(new HashMap<>(userCache));
                    }
                }

                @Override
                public void onError(String message) {
                    loading.remove(uid);
                }
            });
        }
    }

    /** Tên của mình để ghi vào tin hệ thống. */
    @NonNull
    private String myName() {
        String name = GroupMemberAdapter.displayName(userCache.get(myUid));
        return name; // tên trống → mỗi máy tự hiện "Một thành viên" / "A member"
    }

    public boolean isAdmin() {
        Conversation g = group.getValue();
        return g != null && g.getAdmins() != null && g.getAdmins().contains(myUid);
    }

    public boolean isSoleAdmin() {
        Conversation g = group.getValue();
        if (g == null || g.getAdmins() == null || g.getMembers() == null) return false;
        return g.getAdmins().contains(myUid) && g.getAdmins().size() == 1 && g.getMembers().size() > 1;
    }

    public int memberCount() {
        Conversation g = group.getValue();
        return g != null && g.getMembers() != null ? g.getMembers().size() : 0;
    }

    public void removeMember(@NonNull String uid, @NonNull String name) {
        groupRepo.removeMember(conversationId, myUid, myName(), uid, name, callback(
                R.string.group_member_removed));
    }

    public void leaveGroup() {
        leaveGroup(null, null);
    }

    public void leaveGroup(@Nullable String newAdminUid, @Nullable String newAdminName) {
        leavingOrDisbanding = true;
        groupRepo.leaveGroup(conversationId, myUid, myName(), newAdminUid, newAdminName,
                new ChatRepo.CompleteCallback() {
                    @Override
                    public void onSuccess() {
                        detachListener();
                        notMember.postValue(true);
                    }

                    @Override
                    public void onError(String message) {
                        leavingOrDisbanding = false;
                        error.postValue(message);
                    }
                });
    }

    public void disbandGroup() {
        leavingOrDisbanding = true;
        groupRepo.disbandGroup(conversationId, myUid, new ChatRepo.CompleteCallback() {
            @Override
            public void onSuccess() {
                detachListener();
                toastRes.postValue(R.string.group_disbanded_msg);
                notMember.postValue(true);
            }

            @Override
            public void onError(String message) {
                leavingOrDisbanding = false;
                error.postValue(message);
            }
        });
    }

    private void detachListener() {
        if (registration != null) {
            registration.remove();
            registration = null;
        }
    }

    public void renameGroup(@NonNull String newName) {
        groupRepo.renameGroup(conversationId, myName(), newName, callback(null));
    }

    // ===================== ẢNH NHÓM =====================

    /** Upload ảnh lên Cloudinary (unsigned preset như các media khác) rồi lưu link vào nhóm. */
    public void changeAvatar(@NonNull Context context, @NonNull Uri uri) {
        if (Boolean.TRUE.equals(uploadingAvatar.getValue())) return;
        uploadingAvatar.setValue(true);
        Context app = context.getApplicationContext();
        keepReadPermission(app, uri);
        CloudinaryManager.init(app);
        CloudinaryManager.uploadImage(uri, new CloudinaryManager.UploadListener() {
            @Override
            public void onSuccess(String url) {
                releaseReadPermission(app, uri);
                // Callback của Cloudinary chạy ở luồng nền → dùng postValue
                groupRepo.updateGroupAvatar(conversationId, myName(), url, new ChatRepo.CompleteCallback() {
                    @Override
                    public void onSuccess() {
                        uploadingAvatar.postValue(false);
                        toastRes.postValue(R.string.group_photo_updated);
                    }

                    @Override
                    public void onError(String message) {
                        uploadingAvatar.postValue(false);
                        error.postValue(message);
                    }
                });
            }

            @Override
            public void onError(String message) {
                releaseReadPermission(app, uri);
                uploadingAvatar.postValue(false);
                error.postValue(message);
            }
        });
    }

    public void removeAvatar() {
        groupRepo.updateGroupAvatar(conversationId, myName(), null, callback(null));
    }

    // ===================== BIỆT DANH =====================

    /** @param nickname rỗng = gỡ biệt danh */
    public void setNickname(@NonNull String uid, @NonNull String realName, @NonNull String nickname) {
        Conversation g = group.getValue();
        if (g == null) return;
        groupRepo.setNickname(conversationId, Constants.CONVERSATION_TYPE_GROUP, g.getMembers(),
                myUid, myName(), uid, realName, nickname, callback(null));
    }

    // ===================== QUYỀN ĐỌC ẢNH =====================

    /**
     * Cloudinary upload bất đồng bộ ở nền nên phải giữ quyền đọc ảnh lâu dài
     * (giống ChatActivity.uploadMedia); không giữ thì upload treo / lỗi âm thầm.
     */
    static void keepReadPermission(@NonNull Context context, @NonNull Uri uri) {
        try {
            context.getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException ignored) {
        }
    }

    static void releaseReadPermission(@NonNull Context context, @NonNull Uri uri) {
        try {
            context.getContentResolver().releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException ignored) {
        }
    }

    private ChatRepo.CompleteCallback callback(@Nullable Integer successRes) {
        return new ChatRepo.CompleteCallback() {
            @Override
            public void onSuccess() {
                if (successRes != null) toastRes.setValue(successRes);
            }

            @Override
            public void onError(String message) {
                error.setValue(message);
            }
        };
    }

    @Override
    protected void onCleared() {
        if (registration != null) {
            registration.remove();
            registration = null;
        }
    }
}
