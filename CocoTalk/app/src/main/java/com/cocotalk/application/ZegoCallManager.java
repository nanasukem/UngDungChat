
package com.cocotalk.application;

import android.text.TextUtils;
import android.util.Log;

import com.zegocloud.uikit.prebuilt.call.ZegoUIKitPrebuiltCallService;
import com.zegocloud.uikit.prebuilt.call.invite.ZegoUIKitPrebuiltCallInvitationConfig;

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

        if (initialized) {
            ZegoUIKitPrebuiltCallService.unInit();
        }

        initialized = false;
        connected = false;
        currentUserId = null;

        Log.d(TAG, "ZEGOCLOUD logged out");
    }
}
