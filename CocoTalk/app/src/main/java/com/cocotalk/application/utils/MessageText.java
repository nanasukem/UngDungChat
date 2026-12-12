package com.cocotalk.application.utils;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.cocotalk.application.R;
import com.cocotalk.application.data.model.Conversation;
import com.cocotalk.application.data.model.Message;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Dựng chữ hiển thị cho tin nhắn theo NGÔN NGỮ CỦA NGƯỜI XEM (không phải người gửi).
 *
 * Firestore chỉ lưu dữ liệu thô (loại tin, tên file, hành động nhóm, tên người...), còn câu chữ
 * như "[Hình ảnh]" / "[Photo]" hay "An đã thêm Bình vào nhóm" / "An added Bình to the group"
 * được dựng ở đây từ strings.xml. Dữ liệu cũ chưa có các trường mới thì dùng lại chữ đã lưu.
 */
public final class MessageText {

    // Giá trị của trường systemAction (tin hệ thống của nhóm)
    public static final String SYS_CREATE = "create";
    public static final String SYS_ADD = "add";
    public static final String SYS_REMOVE = "remove";
    public static final String SYS_LEAVE = "leave";
    public static final String SYS_TRANSFER_ADMIN = "transfer_admin";
    public static final String SYS_RENAME = "rename";
    public static final String SYS_AVATAR = "avatar";               // đổi ảnh nhóm
    public static final String SYS_AVATAR_REMOVE = "avatar_remove"; // gỡ ảnh nhóm
    /**
     * Đặt / gỡ biệt danh (cả chat 1-1 lẫn nhóm). targetNames = [tên thật người được đặt],
     * rỗng nếu tự đặt cho mình; systemNickname = biệt danh mới, rỗng nếu gỡ.
     */
    public static final String SYS_NICKNAME = "nickname";
    /** Hai người vừa trở thành bạn bè (tạo phòng chat 1-1 + tin hệ thống). */
    public static final String SYS_FRIEND_ACCEPTED = "friend_accepted";

    /** lastMessageType khi tin cuối đã bị thu hồi. */
    public static final String TYPE_RECALLED = "recalled";

    private MessageText() { }

    // ===================== XEM TRƯỚC THEO LOẠI TIN =====================

    /** Chữ xem trước cho một tin (dùng ở thanh ghim, trả lời, danh sách chat...). */
    @NonNull
    public static String previewFor(@NonNull Context context, @NonNull Message m) {
        if (m.isRecalled()) return context.getString(R.string.message_recalled);
        if (Constants.MSG_TYPE_SYSTEM.equals(m.getType())) return systemText(context, m);
        String fileName = null;
        if (m.getAttachments() != null && !m.getAttachments().isEmpty()) {
            fileName = m.getAttachments().get(0).getFileName();
        }
        String callType = m.getCallType() != null ? m.getCallType() : m.getText();
        return previewForType(context, m.getType(), fileName, callType, m.getCallStatus(), m.getText());
    }

    @NonNull
    public static String previewForType(@NonNull Context context,
                                        @Nullable String type,
                                        @Nullable String fileName,
                                        @Nullable String callType,
                                        @Nullable String callStatus,
                                        @Nullable String fallbackText) {
        if (type == null) type = Constants.MSG_TYPE_TEXT;
        switch (type) {
            case Constants.MSG_TYPE_IMAGE:
                return context.getString(R.string.preview_image);
            case Constants.MSG_TYPE_VIDEO:
                return context.getString(R.string.preview_video);
            case Constants.MSG_TYPE_FILE:
                return context.getString(R.string.preview_file, fileName != null ? fileName : "").trim();
            case Constants.MSG_TYPE_AUDIO:
                return context.getString(R.string.preview_audio);
            case Constants.MSG_TYPE_LOCATION:
                return context.getString(R.string.preview_location);
            case Constants.MSG_TYPE_STICKER:
                return context.getString(R.string.preview_sticker);
            case Constants.MSG_TYPE_CALL: {
                String preview = Constants.CALL_TYPE_VIDEO.equals(callType)
                        ? context.getString(R.string.preview_call_video)
                        : context.getString(R.string.preview_call_voice);
                int statusRes = 0;
                if (Constants.CALL_STATUS_MISSED.equals(callStatus)) {
                    statusRes = R.string.call_status_missed;
                } else if (Constants.CALL_STATUS_DECLINED.equals(callStatus)) {
                    statusRes = R.string.call_status_declined;
                } else if (Constants.CALL_STATUS_CANCELLED.equals(callStatus)) {
                    statusRes = R.string.call_status_cancelled;
                } else if (Constants.CALL_STATUS_BUSY.equals(callStatus)) {
                    statusRes = R.string.call_status_busy;
                }
                return statusRes != 0 ? preview + " - " + context.getString(statusRes) : preview;
            }
            default:
                return fallbackText != null ? fallbackText : "";
        }
    }

    // ===================== DÒNG XEM TRƯỚC Ở DANH SÁCH CHAT =====================

    /**
     * Dòng tóm tắt của cuộc trò chuyện. Tin chữ → đúng nội dung người gửi gõ;
     * loại khác / tin hệ thống / tin đã thu hồi → dựng theo ngôn ngữ máy đang xem.
     */
    @NonNull
    public static String conversationPreview(@NonNull Context context, @NonNull Conversation c) {
        String saved = c.getLastMessage() != null ? c.getLastMessage() : "";
        String type = c.getLastMessageType();
        if (type == null || type.isEmpty()) return saved; // dữ liệu cũ
        if (TYPE_RECALLED.equals(type)) return context.getString(R.string.message_recalled);
        if (Constants.MSG_TYPE_SYSTEM.equals(type)) {
            Map<String, Object> s = c.getLastSystem();
            if (s == null) return saved;
            return systemText(context, str(s.get("action")), str(s.get("actorUid")), str(s.get("actorName")),
                    toStringList(s.get("targetNames")), str(s.get("groupName")),
                    str(s.get("nickname")), saved);
        }
        return previewForType(context, type, c.getLastFileName(), c.getLastCallType(),
                c.getLastCallStatus(), saved);
    }

    // ===================== TIN HỆ THỐNG CỦA NHÓM =====================

    @NonNull
    public static String systemText(@NonNull Context context, @NonNull Message m) {
        return systemText(context, m.getSystemAction(), m.getSenderId(), m.getActorName(), m.getTargetNames(),
                m.getSystemGroupName(), m.getSystemNickname(), m.getText());
    }

    @NonNull
    public static String systemText(@NonNull Context context,
                                    @Nullable String action,
                                    @Nullable String actorName,
                                    @Nullable List<String> targetNames,
                                    @Nullable String groupName,
                                    @Nullable String fallbackText) {
        return systemText(context, action, null, actorName, targetNames, groupName, null, fallbackText);
    }

    @NonNull
    public static String systemText(@NonNull Context context,
                                    @Nullable String action,
                                    @Nullable String actorName,
                                    @Nullable List<String> targetNames,
                                    @Nullable String groupName,
                                    @Nullable String nickname,
                                    @Nullable String fallbackText) {
        return systemText(context, action, null, actorName, targetNames, groupName, nickname, fallbackText);
    }

    @NonNull
    public static String systemText(@NonNull Context context,
                                    @Nullable String action,
                                    @Nullable String actorUid,
                                    @Nullable String actorName,
                                    @Nullable List<String> targetNames,
                                    @Nullable String groupName,
                                    @Nullable String nickname,
                                    @Nullable String fallbackText) {
        String fallback = fallbackText != null ? fallbackText : "";
        if (action == null) return fallback;
        String actor = nameOrSomeone(context, actorName);
        String targets = joinNames(context, targetNames != null ? targetNames : new ArrayList<>());
        String group = groupName != null ? groupName : "";
        switch (action) {
            case SYS_CREATE:
                return context.getString(R.string.sys_group_created, actor, group);
            case SYS_ADD:
                return context.getString(R.string.sys_group_added, actor, targets);
            case SYS_REMOVE:
                return context.getString(R.string.sys_group_removed, actor, targets);
            case SYS_LEAVE:
                return context.getString(R.string.sys_group_left, actor);
            case SYS_TRANSFER_ADMIN:
                return context.getString(R.string.sys_group_transfer_admin, actor, targets);
            case SYS_RENAME:
                return context.getString(R.string.sys_group_renamed, actor, group);
            case SYS_AVATAR:
                return context.getString(R.string.sys_group_photo_changed, actor);
            case SYS_AVATAR_REMOVE:
                return context.getString(R.string.sys_group_photo_removed, actor);
            case SYS_NICKNAME: {
                boolean self = targetNames == null || targetNames.isEmpty();
                boolean cleared = nickname == null || nickname.trim().isEmpty();
                if (self) {
                    return cleared
                            ? context.getString(R.string.sys_nickname_cleared_self, actor)
                            : context.getString(R.string.sys_nickname_set_self, actor, nickname);
                }
                return cleared
                        ? context.getString(R.string.sys_nickname_cleared, actor, targets)
                        : context.getString(R.string.sys_nickname_set, actor, targets, nickname);
            }
            case SYS_FRIEND_ACCEPTED: {
                FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
                String viewerUid = currentUser != null ? currentUser.getUid() : null;
                if (viewerUid != null && viewerUid.equals(actorUid)) {
                    return context.getString(R.string.msg_became_friends, targets);
                }
                return context.getString(R.string.notif_friend_accepted_sender_body, actor);
            }
            default:
                return fallback;
        }
    }

    /** "An", "An và Bình", "An, Bình và Chi" (hoặc "An and Bình"... theo ngôn ngữ). */
    @NonNull
    public static String joinNames(@NonNull Context context, @NonNull List<String> raw) {
        List<String> names = new ArrayList<>();
        for (String n : raw) names.add(nameOrSomeone(context, n));
        if (names.isEmpty()) return "";
        if (names.size() == 1) return names.get(0);
        StringBuilder head = new StringBuilder();
        for (int i = 0; i < names.size() - 1; i++) {
            if (i > 0) head.append(", ");
            head.append(names.get(i));
        }
        return context.getString(R.string.names_and, head.toString(), names.get(names.size() - 1));
    }

    @NonNull
    private static String nameOrSomeone(@NonNull Context context, @Nullable String name) {
        return name == null || name.trim().isEmpty()
                ? context.getString(R.string.sys_someone) : name;
    }

    @Nullable
    private static String str(@Nullable Object o) {
        return o != null ? o.toString() : null;
    }

    @NonNull
    public static List<String> toStringList(@Nullable Object raw) {
        List<String> out = new ArrayList<>();
        if (raw instanceof List) {
            for (Object o : (List<?>) raw) {
                if (o != null) out.add(o.toString());
            }
        }
        return out;
    }
}
