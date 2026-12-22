package com.cocotalk.application.utils;

public class Constants {
    public static final String KEY_COLLECTION_USERS = "users";
    public static final String KEY_COLLECTION_PHONE_INDEX = "phone_index";
    public static final String KEY_SUBCOLLECTION_FRIENDS = "friends";
    public static final String KEY_SUBCOLLECTION_LABELS = "labels";
    public static final String KEY_COLLECTION_CONVERSATIONS = "conversations";
    public static final String KEY_SUBCOLLECTION_MESSAGES = "messages";
    public static final String KEY_COLLECTION_CALLS = "calls";

    public static final String FRIEND_STATUS_PENDING = "pending";
    public static final String FRIEND_STATUS_ACCEPTED = "accepted";
    public static final String FRIEND_STATUS_BLOCKED = "blocked";

    public static final String CONVERSATION_TYPE_DIRECT = "direct";
    public static final String CONVERSATION_TYPE_GROUP = "group";

    public static final String MSG_TYPE_TEXT = "text";
    public static final String MSG_TYPE_IMAGE = "image";
    public static final String MSG_TYPE_VIDEO = "video";
    public static final String MSG_TYPE_FILE = "file";
    public static final String MSG_TYPE_AUDIO = "audio";
    public static final String MSG_TYPE_CALL = "call";
    public static final String MSG_TYPE_LOCATION = "location";
    public static final String MSG_TYPE_SYSTEM = "system";
    public static final String MSG_TYPE_STICKER = "sticker";

    public static final String NOTIFICATION_CHANNEL_MESSAGES = "messages";

    public static final String[] LABEL_COLORS = {
            "#E91E63", "#F44336", "#FF9800", "#FBC02D",
            "#4CAF50", "#009688", "#2196F3", "#673AB7"
    };
    public static final int LABEL_NAME_MAX_LENGTH = 20;

    public static final int GROUP_MIN_FRIENDS = 2;

    public static final String ZEGO_PUSH_RESOURCE_ID = "zego_call";

    public static final String CALL_TYPE_VOICE = "voice";
    public static final String CALL_TYPE_VIDEO = "video";
    public static final String CALL_STATUS_RINGING = "ringing";
    public static final String CALL_STATUS_ACCEPTED = "accepted";
    public static final String CALL_STATUS_ENDED = "ended";
    public static final String CALL_STATUS_MISSED = "missed";
    public static final String CALL_STATUS_DECLINED = "declined";
    public static final String CALL_STATUS_CANCELLED = "cancelled";
    public static final String CALL_STATUS_FAILED = "failed";
    public static final String CALL_STATUS_BUSY = "busy";

    public static final String PREF_NAME = "CocoTalkPrefs";
    public static final String KEY_LANGUAGE = "language";
}
