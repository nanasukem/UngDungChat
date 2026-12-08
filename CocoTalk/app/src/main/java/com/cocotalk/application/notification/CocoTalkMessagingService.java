package com.cocotalk.application.notification;

import androidx.annotation.NonNull;

import com.cocotalk.application.data.repository.UserRepo;
import com.cocotalk.application.utils.Constants;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Map;

/**
 * Nhận thông báo đẩy FCM. App đã lưu fcmToken của mỗi người vào users/{uid}.fcmToken.
 *
 * Hiện tại nhóm KHÔNG có server, nên chưa có ai gửi FCM: thông báo khi app đang mở / chạy nền
 * do MessageNotifier đảm nhận. Nếu sau này thêm Cloud Function (cần gói Blaze) gửi tin dạng
 * "data" với các khóa: conversationId, type, members (uid cách nhau bằng dấu phẩy), senderId,
 * title, body, thì service này sẽ hiện thông báo kể cả khi app đã bị tắt.
 */
public class CocoTalkMessagingService extends FirebaseMessagingService {

    @Override
    public void onNewToken(@NonNull String token) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user != null) {
            new UserRepo().refreshFcmToken(user.getUid());
        }
    }

    @Override
    public void onMessageReceived(@NonNull RemoteMessage message) {
        Map<String, String> data = message.getData();
        String conversationId = data.get("conversationId");
        if (conversationId == null || conversationId.isEmpty()) return;

        FirebaseUser me = FirebaseAuth.getInstance().getCurrentUser();
        String myUid = me != null ? me.getUid() : null;
        String senderId = data.get("senderId");
        if (myUid == null || myUid.equals(senderId)) return;

        String title = data.get("title");
        String body = data.get("body");
        if (title == null && message.getNotification() != null) title = message.getNotification().getTitle();
        if (body == null && message.getNotification() != null) body = message.getNotification().getBody();

        String type = data.get("type");
        ArrayList<String> members = new ArrayList<>();
        String rawMembers = data.get("members");
        if (rawMembers != null && !rawMembers.isEmpty()) {
            members.addAll(Arrays.asList(rawMembers.split(",")));
        }
        String otherUid = Constants.CONVERSATION_TYPE_GROUP.equals(type) ? null : senderId;

        MessageNotifier.show(getApplicationContext(), conversationId, type,
                members.isEmpty() ? null : members, otherUid,
                title != null ? title : "CocoTalk", body != null ? body : "", 0);
    }
}
