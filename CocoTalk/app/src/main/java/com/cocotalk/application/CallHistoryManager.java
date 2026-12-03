package com.cocotalk.application;

import android.os.SystemClock;

import com.cocotalk.application.data.model.Message;
import com.cocotalk.application.data.repository.ChatRepo;
import com.cocotalk.application.utils.Constants;
import com.google.firebase.auth.FirebaseAuth;

import java.util.Arrays;

public final class CallHistoryManager {

    private static String callerId;
    private static String calleeId;
    private static String callType;
    private static String callId;

    private static long acceptedAt = 0L;

    private static boolean active = false;

    private CallHistoryManager() {
    }

    // Bắt đầu theo dõi cuộc gọi đi
    public static synchronized void startOutgoing(
            String caller,
            String callee,
            String type
    ) {

        if (active) {
            return;
        }

        if (caller == null || callee == null) {
            return;
        }

        callerId = caller;
        calleeId = callee;
        callType = type;
        callId = null;

        acceptedAt = 0L;

        active = true;
    }

    // Người nhận đã chấp nhận cuộc gọi
    public static synchronized void accepted(
            String id
    ) {

        if (!active) {
            return;
        }

        if (callId != null && !callId.equals(id)) {
            return;
        }

        callId = id;

        if (acceptedAt == 0L) {

            acceptedAt =
                    SystemClock.elapsedRealtime();
        }
    }

    // Kết thúc cuộc gọi đã được chấp nhận
    public static synchronized void ended() {

        if (!active || acceptedAt == 0L) {
            return;
        }

        finish(Constants.CALL_STATUS_ENDED);
    }

    // Cuộc gọi nhỡ
    public static synchronized void missed() {

        if (active && acceptedAt == 0L) {

            finish(Constants.CALL_STATUS_MISSED);
        }
    }

    // Người nhận từ chối
    public static synchronized void declined() {

        if (active && acceptedAt == 0L) {

            finish(Constants.CALL_STATUS_DECLINED);
        }
    }

    // Người gọi chủ động hủy
    public static synchronized void cancelled() {

        if (active && acceptedAt == 0L) {

            finish(Constants.CALL_STATUS_CANCELLED);
        }
    }

    private static void finish(String status) {

        if (!active) {
            return;
        }

        String currentUid =
                FirebaseAuth.getInstance().getUid();

        if (currentUid == null
                || !currentUid.equals(callerId)) {

            reset();
            return;
        }

        long duration = 0L;

        if (acceptedAt > 0L) {

            duration = Math.max(
                    0L,
                    SystemClock.elapsedRealtime()
                            - acceptedAt
            );
        }

        Message message = new Message();

        message.setSenderId(callerId);

        message.setType(Constants.MSG_TYPE_CALL);

        // Tương thích phiên bản Message cũ
        message.setText(callType);

        message.setCallType(callType);

        message.setCallStatus(status);

        message.setCallDuration(duration);

        message.setCreatedAt(
                System.currentTimeMillis()
        );

        String conversationId =
                ChatRepo.directConversationId(
                        callerId,
                        calleeId
                );

        String sender = callerId;
        String receiver = calleeId;

        // Reset trước khi ghi để hạn chế callback ghi trùng
        reset();

        String preview =
                ChatRepo.previewFor(
                        CocoTalkApp.getInstance(),
                        message
                );

        ChatRepo repository = new ChatRepo();

        repository.sendMessage(
                conversationId,
                Constants.CONVERSATION_TYPE_DIRECT,
                Arrays.asList(sender, receiver),
                sender,
                message,
                preview,
                new ChatRepo.CompleteCallback() {

                    @Override
                    public void onSuccess() {

                        android.util.Log.d(
                                "CallHistory",
                                "Saved call history"
                        );
                    }

                    @Override
                    public void onError(String msg) {

                        android.util.Log.e(
                                "CallHistory",
                                msg
                        );
                    }
                }
        );
    }

    public static synchronized void reset() {

        active = false;

        callerId = null;
        calleeId = null;
        callType = null;
        callId = null;

        acceptedAt = 0L;
    }

    public static synchronized void busy() {

        if (active && acceptedAt == 0L) {

            finish(Constants.CALL_STATUS_BUSY);
        }
    }
}