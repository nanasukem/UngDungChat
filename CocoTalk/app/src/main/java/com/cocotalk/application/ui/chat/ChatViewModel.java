package com.cocotalk.application.ui.chat;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.cocotalk.application.data.model.Conversation;
import com.cocotalk.application.data.model.Message;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.ChatRepo;
import com.cocotalk.application.data.repository.GroupRepo;
import com.cocotalk.application.data.repository.UserRepo;
import com.cocotalk.application.utils.Constants;
import com.cocotalk.application.utils.SampleData;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Giữ tin nhắn và thông tin người kia cho màn hình Chat.
 * Listener Firestore nằm trong ViewModel (không nằm trong Activity) nên khi xoay màn hình
 * danh sách tin nhắn được giữ nguyên, không tải lại, không bị nhân đôi.
 */
public class ChatViewModel extends ViewModel {
    private final ChatRepo chatRepo = new ChatRepo();
    private final GroupRepo groupRepo = new GroupRepo();
    private final UserRepo userRepo = new UserRepo();

    private final MutableLiveData<List<Message>> messages = new MutableLiveData<>();
    private final MutableLiveData<User> otherUser = new MutableLiveData<>();
    private final MutableLiveData<String> error = new MutableLiveData<>();
    private final MutableLiveData<Map<String, Long>> deliveredAt = new MutableLiveData<>(new HashMap<>());
    private final MutableLiveData<Map<String, Long>> typingAt = new MutableLiveData<>(new HashMap<>());
    /** uid → biệt danh trong cuộc trò chuyện này (chat 1-1 và nhóm). */
    private final MutableLiveData<Map<String, String>> nicknames = new MutableLiveData<>(new HashMap<>());
    /** Tên thật của mình – ghi vào tin hệ thống khi đặt biệt danh. */
    private String myName = "";
    // Chat nhóm: thông tin nhóm realtime + thông tin các thành viên
    private final MutableLiveData<Conversation> group = new MutableLiveData<>();
    private final MutableLiveData<Map<String, User>> memberUsers = new MutableLiveData<>(new HashMap<>());
    /** true khi mình bị xóa khỏi nhóm / đã rời nhóm / nhóm bị xóa → màn hình Chat tự đóng. */
    private final MutableLiveData<Boolean> removedFromGroup = new MutableLiveData<>(false);
    private final Map<String, User> memberCache = new HashMap<>();

    // "Đang nhập": báo lại mỗi 3 giây khi còn gõ, tự tắt sau 4 giây ngừng gõ
    private static final long TYPING_REFRESH_MS = 3_000L;
    private static final long TYPING_IDLE_MS = 4_000L;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable stopTypingRunnable = this::stopTyping;
    private boolean typingSent;
    private long lastTypingSentAt;

    private ListenerRegistration messagesRegistration;
    private ListenerRegistration userRegistration;
    private ListenerRegistration metaRegistration;
    private ListenerRegistration groupRegistration;

    private String conversationId;
    private String conversationType;
    private String myUid;
    private List<String> members = new ArrayList<>();
    private boolean initialized;
    private boolean messagesListenerDetached;

    public LiveData<List<Message>> getMessages() { return messages; }
    public LiveData<User> getOtherUser() { return otherUser; }
    public LiveData<String> getError() { return error; }
    public LiveData<Map<String, Long>> getDeliveredAt() { return deliveredAt; }
    public LiveData<Map<String, Long>> getTypingAt() { return typingAt; }
    public LiveData<Map<String, String>> getNicknames() { return nicknames; }
    /** Tên thật của mình (rỗng nếu chưa tải xong). */
    public String getMyName() { return myName; }
    public String getMyUid() { return myUid; }
    public LiveData<Conversation> getGroup() { return group; }
    public LiveData<Map<String, User>> getMemberUsers() { return memberUsers; }
    public LiveData<Boolean> getRemovedFromGroup() { return removedFromGroup; }
    public boolean isGroup() { return Constants.CONVERSATION_TYPE_GROUP.equals(conversationType); }

    public void init(@NonNull String conversationId,
                     @NonNull String conversationType,
                     @NonNull String myUid,
                     @Nullable String otherUid,
                     @Nullable List<String> members) {
        if (initialized) return; // đã khởi tạo (VD sau khi xoay màn hình) – giữ nguyên dữ liệu
        initialized = true;
        this.conversationId = conversationId;
        this.conversationType = conversationType;
        this.myUid = myUid;
        if (members != null && !members.isEmpty()) {
            this.members = new ArrayList<>(members);
        } else {
            this.members = new ArrayList<>();
            this.members.add(myUid);
            if (otherUid != null) this.members.add(otherUid);
        }

        if (SampleData.ENABLED) {
            messages.setValue(SampleData.messages(conversationId, myUid, otherUid));
            if (otherUid != null) otherUser.setValue(SampleData.user(otherUid));
            return;
        }

        attachMessagesListener();

        metaRegistration = chatRepo.listenMeta(conversationId, (delivered, typing, nicks) -> {
            deliveredAt.setValue(delivered);
            typingAt.setValue(typing);
            if (!nicks.equals(nicknames.getValue())) nicknames.setValue(nicks);
        });
        userRepo.getUserByUid(myUid, new UserRepo.UserCallback() {
            @Override
            public void onResult(@Nullable User user) {
                if (user == null) return;
                if (user.getDisplayName() != null && !user.getDisplayName().trim().isEmpty()) {
                    myName = user.getDisplayName();
                } else if (user.getPhone() != null) {
                    myName = com.cocotalk.application.utils.PhoneUtils.formatDisplayPhone(user.getPhone());
                }
            }

            @Override
            public void onError(String message) { }
        });

        if (isGroup()) {
            listenGroup();
        } else if (otherUid != null) {
            userRegistration = chatRepo.listenUser(otherUid, otherUser::setValue);
        }
    }

    /**
     * Chat nhóm: lắng nghe tên nhóm + danh sách thành viên. Danh sách members luôn được cập nhật
     * để khi gửi tin, unreadCount tăng đúng cho những người đang ở trong nhóm.
     */
    private void listenGroup() {
        groupRegistration = groupRepo.listenGroup(conversationId, new GroupRepo.GroupListener() {
            @Override
            public void onGroup(@Nullable Conversation g) {
                if (g == null || g.getMembers() == null || !g.getMembers().contains(myUid)) {
                    removedFromGroup.setValue(true);
                    return;
                }
                members = new ArrayList<>(g.getMembers());
                group.setValue(g);
                loadMissingMembers(g.getMembers());
            }

            @Override
            public void onError(String message) {
                error.setValue(message);
            }
        });
    }

    /** Tải tên / avatar các thành viên chưa có trong bộ nhớ đệm. */
    private void loadMissingMembers(@NonNull List<String> uids) {
        boolean changed = false;
        for (String uid : uids) {
            if (memberCache.containsKey(uid)) continue;
            memberCache.put(uid, null); // đánh dấu đang tải
            changed = true;
            userRepo.getUserByUid(uid, new UserRepo.UserCallback() {
                @Override
                public void onResult(@Nullable User user) {
                    if (user != null) {
                        memberCache.put(uid, user);
                        publishMembers();
                    }
                }

                @Override
                public void onError(String message) {
                    memberCache.remove(uid);
                }
            });
        }
        if (!changed) publishMembers();
    }

    private void publishMembers() {
        Map<String, User> map = new HashMap<>();
        for (Map.Entry<String, User> e : memberCache.entrySet()) {
            if (e.getValue() != null) map.put(e.getKey(), e.getValue());
        }
        memberUsers.setValue(map);
    }

    /** Gọi mỗi khi người dùng gõ chữ vào ô nhập. */
    public void onUserTyping() {
        if (SampleData.ENABLED || conversationId == null) return;
        long now = System.currentTimeMillis();
        if (!typingSent || now - lastTypingSentAt > TYPING_REFRESH_MS) {
            chatRepo.setTyping(conversationId, myUid, true);
            typingSent = true;
            lastTypingSentAt = now;
        }
        handler.removeCallbacks(stopTypingRunnable);
        handler.postDelayed(stopTypingRunnable, TYPING_IDLE_MS);
    }

    /** Ngừng báo "đang nhập" (gửi tin, xoá hết chữ, rời màn hình). */
    public void stopTyping() {
        handler.removeCallbacks(stopTypingRunnable);
        if (typingSent && conversationId != null && myUid != null) {
            chatRepo.setTyping(conversationId, myUid, false);
        }
        typingSent = false;
    }

    /** Gửi tin nhắn chữ. */
    public void sendText(@NonNull String text) {
        Message m = new Message();
        m.setType(Constants.MSG_TYPE_TEXT);
        m.setText(text);
        sendMessage(m, text);
    }

    /**
     * Gửi một tin bất kỳ (Người 3 dùng hàm này cho tin ảnh / video / file / cuộc gọi):
     *   Message m = new Message(); m.setType(Constants.MSG_TYPE_IMAGE); m.getAttachments().add(att);
     *   viewModel.sendMessage(m, ChatRepo.previewFor(context, m));
     */
    public void sendMessage(@NonNull Message message, @NonNull String preview) {
        message.setSenderId(myUid);
        stopTyping();
        if (SampleData.ENABLED) {
            message.setCreatedAt(System.currentTimeMillis());
            message.getSeenBy().add(myUid);
            List<Message> current = messages.getValue() != null
                    ? new ArrayList<>(messages.getValue()) : new ArrayList<>();
            current.add(message);
            messages.setValue(current);
            return;
        }
        chatRepo.sendMessage(conversationId, conversationType, members, myUid, message, preview,
                new ChatRepo.CompleteCallback() {
                    @Override
                    public void onSuccess() {
                        if (messagesListenerDetached) {
                            attachMessagesListener();
                        }
                    }

                    @Override
                    public void onError(String msg) {
                        error.setValue(msg);
                    }
                });
    }

    private void attachMessagesListener() {
        if (messagesRegistration != null) {
            messagesRegistration.remove();
            messagesRegistration = null;
        }
        messagesListenerDetached = false;
        messagesRegistration = chatRepo.listenMessages(conversationId, new ChatRepo.MessagesCallback() {
            @Override
            public void onResult(@NonNull List<Message> list) {
                messages.setValue(list);
            }

            @Override
            public void onError(String message) {
                if (!isGroup() && message != null && message.contains("PERMISSION_DENIED")
                        && (messages.getValue() == null || messages.getValue().isEmpty())) {
                    messagesListenerDetached = true;
                    messages.setValue(new ArrayList<>());
                    return;
                }
                error.setValue(message);
            }
        });
    }

    /** Gửi sticker có sẵn trong app (chỉ lưu stickerId, không upload ảnh). */
    public void sendSticker(@NonNull String stickerId, @NonNull String preview) {
        Message m = new Message();
        m.setType(Constants.MSG_TYPE_STICKER);
        m.setText("");
        m.setStickerId(stickerId);
        sendMessage(m, preview);
    }

    /**
     * Thu hồi tin của mình. Nếu là tin cuối cùng thì dòng tóm tắt ở danh sách chat
     * cũng đổi thành recalledText.
     */
    public void recallMessage(@NonNull Message message, @NonNull String recalledText) {
        if (message.getMessageId() == null || !myUid.equals(message.getSenderId())) return;
        List<Message> current = messages.getValue();
        boolean isLast = current != null && !current.isEmpty()
                && message.getMessageId().equals(current.get(current.size() - 1).getMessageId());
        if (SampleData.ENABLED) {
            message.setRecalled(true);
            message.setPinned(false);
            message.setText("");
            message.setStickerId(null);
            message.getAttachments().clear();
            messages.setValue(current != null ? new ArrayList<>(current) : new ArrayList<>());
            return;
        }
        chatRepo.recallMessage(conversationId, message.getMessageId(), isLast ? recalledText : null,
                new ChatRepo.CompleteCallback() {
                    @Override
                    public void onSuccess() { }

                    @Override
                    public void onError(String msg) {
                        error.setValue(msg);
                    }
                });
    }

    /** Ghim / bỏ ghim một tin trong cuộc trò chuyện. */
    public void setPinned(@NonNull Message message, boolean pinned) {
        if (message.getMessageId() == null) return;
        if (SampleData.ENABLED) {
            message.setPinned(pinned);
            List<Message> current = messages.getValue();
            messages.setValue(current != null ? new ArrayList<>(current) : new ArrayList<>());
            return;
        }
        chatRepo.setMessagePinned(conversationId, message.getMessageId(), pinned,
                new ChatRepo.CompleteCallback() {
                    @Override
                    public void onSuccess() { }

                    @Override
                    public void onError(String msg) {
                        error.setValue(msg);
                    }
                });
    }

    /**
     * Đặt / gỡ biệt danh cho một người trong cuộc trò chuyện (ai trong cuộc chat cũng thấy).
     *
     * @param realName tên thật của người đó (ghi vào tin hệ thống)
     * @param nickname rỗng = gỡ biệt danh
     */
    public void setNickname(@NonNull String uid, @NonNull String realName, @NonNull String nickname) {
        if (SampleData.ENABLED || conversationId == null) return;
        groupRepo.setNickname(conversationId, conversationType, members, myUid, myName,
                uid, realName, nickname, new ChatRepo.CompleteCallback() {
                    @Override
                    public void onSuccess() { }

                    @Override
                    public void onError(String msg) {
                        error.setValue(msg);
                    }
                });
    }

    public void markAsRead() {
        if (!SampleData.ENABLED && conversationId != null && myUid != null) {
            chatRepo.markAsRead(conversationId, myUid);
            chatRepo.markSeen(conversationId, myUid, messages.getValue());
        }
    }

    @Override
    protected void onCleared() {
        if (messagesRegistration != null) messagesRegistration.remove();
        if (userRegistration != null) userRegistration.remove();
        if (metaRegistration != null) metaRegistration.remove();
        if (groupRegistration != null) groupRegistration.remove();
        stopTyping();
    }
}
