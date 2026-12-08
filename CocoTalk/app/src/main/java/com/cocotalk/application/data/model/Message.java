package com.cocotalk.application.data.model;

import java.util.ArrayList;
import java.util.List;

public class Message {
    private String messageId;
    private String conversationId;
    private String senderId;
    private String type; // text / image / video / file / audio / call / location
    private String text;
    private List<Attachment> attachments;
    private List<String> seenBy;
    private boolean isRecalled;
    private boolean isPinned;
    private long createdAt;
    // Chỉ dùng trên máy: true khi tin còn đang gửi lên server (chưa lưu lên Firestore)
    private boolean pending;
    private String callType;
    private String callStatus;
    private long callDuration;
    // Tin sticker: id sticker có sẵn trong app (xem StickerCatalog)
    private String stickerId;
    // Tin hệ thống của nhóm: lưu dữ liệu thô, máy người xem tự dựng câu theo ngôn ngữ (xem MessageText)
    private String systemAction;     // create / add / remove / leave / rename / avatar / nickname
    private String actorName;        // người thực hiện
    private List<String> targetNames; // người được thêm / bị xóa
    private String systemGroupName;  // tên nhóm (khi tạo / đổi tên)
    private String systemNickname;   // biệt danh mới (khi đặt biệt danh; rỗng = gỡ biệt danh)

    public Message() {
        this.attachments = new ArrayList<>();
        this.seenBy = new ArrayList<>();
    }

    public Message(String messageId, String conversationId, String senderId, String type, String text, long createdAt) {
        this.messageId = messageId;
        this.conversationId = conversationId;
        this.senderId = senderId;
        this.type = type;
        this.text = text;
        this.createdAt = createdAt;
        this.isRecalled = false;
        this.isPinned = false;
        this.attachments = new ArrayList<>();
        this.seenBy = new ArrayList<>();
    }

    public String getMessageId() { return messageId; }
    public void setMessageId(String messageId) { this.messageId = messageId; }

    public String getConversationId() { return conversationId; }
    public void setConversationId(String conversationId) { this.conversationId = conversationId; }

    public String getSenderId() { return senderId; }
    public void setSenderId(String senderId) { this.senderId = senderId; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public String getText() { return text; }
    public void setText(String text) { this.text = text; }

    public List<Attachment> getAttachments() { return attachments; }
    public void setAttachments(List<Attachment> attachments) { this.attachments = attachments; }

    public List<String> getSeenBy() { return seenBy; }
    public void setSeenBy(List<String> seenBy) { this.seenBy = seenBy; }

    public boolean isRecalled() { return isRecalled; }
    public void setRecalled(boolean recalled) { isRecalled = recalled; }

    public boolean isPinned() { return isPinned; }
    public void setPinned(boolean pinned) { isPinned = pinned; }

    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

    public boolean isPending() { return pending; }
    public void setPending(boolean pending) { this.pending = pending; }
    public String getCallType() {
        return callType;
    }

    public void setCallType(String callType) {
        this.callType = callType;
    }

    public String getCallStatus() {
        return callStatus;
    }

    public void setCallStatus(String callStatus) {
        this.callStatus = callStatus;
    }

    public long getCallDuration() {
        return callDuration;
    }

    public void setCallDuration(long callDuration) {
        this.callDuration = callDuration;
    }

    public String getStickerId() { return stickerId; }
    public void setStickerId(String stickerId) { this.stickerId = stickerId; }

    public String getSystemAction() { return systemAction; }
    public void setSystemAction(String systemAction) { this.systemAction = systemAction; }

    public String getActorName() { return actorName; }
    public void setActorName(String actorName) { this.actorName = actorName; }

    public List<String> getTargetNames() { return targetNames; }
    public void setTargetNames(List<String> targetNames) { this.targetNames = targetNames; }

    public String getSystemGroupName() { return systemGroupName; }
    public void setSystemGroupName(String systemGroupName) { this.systemGroupName = systemGroupName; }

    public String getSystemNickname() { return systemNickname; }
    public void setSystemNickname(String systemNickname) { this.systemNickname = systemNickname; }
}
