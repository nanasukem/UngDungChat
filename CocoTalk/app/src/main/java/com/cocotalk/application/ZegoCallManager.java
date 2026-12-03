
package com.cocotalk.application;

import android.text.TextUtils;
import android.util.Log;

import java.util.List;

import com.zegocloud.uikit.prebuilt.call.ZegoUIKitPrebuiltCallService;
import com.zegocloud.uikit.prebuilt.call.invite.ZegoUIKitPrebuiltCallInvitationConfig;
import com.zegocloud.uikit.prebuilt.call.invite.internal.ZegoInvitationCallListener;
import com.zegocloud.uikit.prebuilt.call.invite.internal.ZegoCallUser;
import com.zegocloud.uikit.prebuilt.call.invite.internal.ZegoCallType;

public class ZegoCallManager {

    private static final String TAG = "ZegoCallManager";

    private static boolean initialized = false;
    private static volatile boolean connected = false;
    private static String currentUserId = null;

    private ZegoCallManager() {
    }

    public static void init(String userId, String userName) {

        if (TextUtils.isEmpty(userId)) {
            Log.e(TAG, "User ID is empty");
            return;
        }

        if (TextUtils.isEmpty(userName)) {
            userName = userId;
        }

        if (BuildConfig.ZEGO_APP_ID <= 0) {
            Log.e(TAG, "Invalid ZEGO_APP_ID");
            return;
        }

        if (TextUtils.isEmpty(BuildConfig.ZEGO_APP_SIGN)) {
            Log.e(TAG, "ZEGO_APP_SIGN is missing");
            return;
        }

        if (initialized && userId.equals(currentUserId)) {
            Log.d(TAG, "Already initialized. Connected: " + connected);
            return;
        }

        if (initialized) {
            logout();
        }

        try {

            connected = false;

            ZegoUIKitPrebuiltCallInvitationConfig config =
                    new ZegoUIKitPrebuiltCallInvitationConfig();

            Log.d(TAG, "AppID: " + BuildConfig.ZEGO_APP_ID);
            Log.d(TAG, "UserID: " + userId);
            Log.d(TAG, "UserName: " + userName);
            Log.d(TAG, "AppSign length: "
                    + BuildConfig.ZEGO_APP_SIGN.length());

            // Theo doi loi ZEGOCLOUD
            ZegoUIKitPrebuiltCallService.events
                    .setErrorEventsListener((errorCode, message) -> {

                        Log.e(TAG,
                                "ZEGO ERROR: " + errorCode
                                        + " - " + message);
                    });

            // Theo doi trang thai ket noi Signaling Plugin
            ZegoUIKitPrebuiltCallService.events.invitationEvents
                    .setPluginConnectListener(
                            (state, event, extendedData) -> {

                                connected = "CONNECTED".equals(state.name());

                                Log.d(TAG, "ZIM STATE: " + state);
                                Log.d(TAG, "ZIM EVENT: " + event);
                                Log.d(TAG, "ZIM DATA: " + extendedData);
                                Log.d(TAG, "Connected: " + connected);
                            });

            ZegoUIKitPrebuiltCallService.init(
                    CocoTalkApp.getInstance(),
                    BuildConfig.ZEGO_APP_ID,
                    BuildConfig.ZEGO_APP_SIGN,
                    userId,
                    userName,
                    config
            );

            currentUserId = userId;
            initialized = true;

            // Đăng ký theo dõi lịch sử cuộc gọi
            setupCallHistoryListeners();

            Log.d(TAG, "Zego init requested");

        } catch (Exception e) {

            initialized = false;
            connected = false;
            currentUserId = null;

            Log.e(TAG, "Zego initialization failed", e);
        }
    }

    public static boolean isInitialized() {
        return initialized;
    }

    public static boolean isConnected() {
        return connected;
    }

    public static String getCurrentUserId() {
        return currentUserId;
    }

    public static void logout() {

        // Xóa trạng thái theo dõi lịch sử cuộc gọi
        CallHistoryManager.reset();

        if (initialized) {
            ZegoUIKitPrebuiltCallService.unInit();
        }

        initialized = false;
        connected = false;
        currentUserId = null;

        Log.d(TAG, "ZEGOCLOUD logged out");
    }

    private static void setupCallHistoryListeners() {

        ZegoUIKitPrebuiltCallService.events.invitationEvents
                .setInvitationListener(
                        new ZegoInvitationCallListener() {

                            @Override
                            public void onIncomingCallReceived(
                                    String callID,
                                    ZegoCallUser caller,
                                    ZegoCallType callType,
                                    List<ZegoCallUser> callees
                            ) {

                                Log.d(TAG, "Incoming call: " + callID);
                            }

                            @Override
                            public void onIncomingCallCanceled(
                                    String callID,
                                    ZegoCallUser caller
                            ) {

                                Log.d(TAG, "Incoming call canceled: " + callID);
                            }

                            @Override
                            public void onIncomingCallTimeout(
                                    String callID,
                                    ZegoCallUser caller
                            ) {

                                Log.d(TAG, "Incoming call timeout: " + callID);
                            }

                            @Override
                            public void onOutgoingCallAccepted(
                                    String callID,
                                    ZegoCallUser callee
                            ) {

                                Log.d(TAG, "Outgoing call accepted: " + callID);

                                CallHistoryManager.accepted(callID);
                            }

                            @Override
                            public void onOutgoingCallRejectedCauseBusy(
                                    String callID,
                                    ZegoCallUser callee
                            ) {

                                Log.d(TAG, "User busy: " + callID);

                                CallHistoryManager.busy();
                            }

                            @Override
                            public void onOutgoingCallDeclined(
                                    String callID,
                                    ZegoCallUser callee
                            ) {

                                Log.d(TAG, "Outgoing call declined: " + callID);

                                CallHistoryManager.declined();
                            }

                            @Override
                            public void onOutgoingCallTimeout(
                                    String callID,
                                    List<ZegoCallUser> callees
                            ) {

                                Log.d(TAG, "Outgoing call timeout: " + callID);

                                CallHistoryManager.missed();
                            }
                        });

        // Người gọi nhấn nút hủy cuộc gọi
        ZegoUIKitPrebuiltCallService.events.invitationEvents
                .setOutgoingCallButtonListener(() -> {

                    Log.d(TAG, "Outgoing call cancelled");

                    CallHistoryManager.cancelled();
                });
        // Theo dõi cuộc gọi kết thúc
        ZegoUIKitPrebuiltCallService.events.callEvents
                .setCallEndListener((reason, jsonObject) -> {

                    Log.d(TAG, "Call ended: " + reason);

                    CallHistoryManager.ended();
                });
    }
}
