package com.cocotalk.application.data.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Conversation {
    private String id; // Chat 1-1
    private String type; // direct / group
    private List<String> members;
    private String groupName;
    private String groupAvatar;
    private List<String> admins;
    private String lastMessage;
    private String lastSenderId;
    private long lastMessageTime;
    // Dữ liệu thô của tin cuối để mỗi máy tự dựng dòng xem trước theo ngôn ngữ (xem MessageText)
    private String lastMessageType;       // text / image / ... / system / recalled; null = dữ liệu cũ
    private String lastFileName;
    private String lastCallType;
    private String lastCallStatus;
    private Map<String, Object> lastSystem; // {action, actorName, targetNames, groupName}
    private Map<String, Integer> unreadCount;
    private List<String> pinnedBy;
    // Biệt danh trong cuộc trò chuyện này: uid → biệt danh (ai trong cuộc chat cũng thấy)
    private Map<String, String> nicknames = new HashMap<>();
    // uid → thời điểm (ms) người đó báo "đang nhập" gần nhất (chỉ đọc, do ChatRepo điền)
    private Map<String, Long> typing = new HashMap<>();

    public Conversation() {
        this.members = new ArrayList<>();
        this.admins = new ArrayList<>();
        this.unreadCount = new HashMap<>();
        this.pinnedBy = new ArrayList<>();
    }

    public Conversation(String id, String type, List<String> members, String lastMessage, long lastMessageTime) {
        this.id = id;
        this.type = type;
        this.members = members;
        this.lastMessage = lastMessage;
        this.lastMessageTime = lastMessageTime;
        this.admins = new ArrayList<>();
        this.unreadCount = new HashMap<>();
        this.pinnedBy = new ArrayList<>();
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public List<String> getMembers() { return members; }
    public void setMembers(List<String> members) { this.members = members; }

    public String getGroupName() { return groupName; }
    public void setGroupName(String groupName) { this.groupName = groupName; }

    public String getGroupAvatar() { return groupAvatar; }
    public void setGroupAvatar(String groupAvatar) { this.groupAvatar = groupAvatar; }

    public List<String> getAdmins() { return admins; }
    public void setAdmins(List<String> admins) { this.admins = admins; }

    public String getLastMessage() { return lastMessage; }
    public void setLastMessage(String lastMessage) { this.lastMessage = lastMessage; }

    public String getLastSenderId() { return lastSenderId; }
    public void setLastSenderId(String lastSenderId) { this.lastSenderId = lastSenderId; }

    public long getLastMessageTime() { return lastMessageTime; }
    public void setLastMessageTime(long lastMessageTime) { this.lastMessageTime = lastMessageTime; }

    public String getLastMessageType() { return lastMessageType; }
    public void setLastMessageType(String lastMessageType) { this.lastMessageType = lastMessageType; }

    public String getLastFileName() { return lastFileName; }
    public void setLastFileName(String lastFileName) { this.lastFileName = lastFileName; }

    public String getLastCallType() { return lastCallType; }
    public void setLastCallType(String lastCallType) { this.lastCallType = lastCallType; }

    public String getLastCallStatus() { return lastCallStatus; }
    public void setLastCallStatus(String lastCallStatus) { this.lastCallStatus = lastCallStatus; }

    public Map<String, Object> getLastSystem() { return lastSystem; }
    public void setLastSystem(Map<String, Object> lastSystem) { this.lastSystem = lastSystem; }

    public Map<String, Integer> getUnreadCount() { return unreadCount; }
    public void setUnreadCount(Map<String, Integer> unreadCount) { this.unreadCount = unreadCount; }

    public List<String> getPinnedBy() { return pinnedBy; }
    public void setPinnedBy(List<String> pinnedBy) { this.pinnedBy = pinnedBy; }

    public Map<String, String> getNicknames() { return nicknames; }
    public void setNicknames(Map<String, String> nicknames) {
        this.nicknames = nicknames != null ? nicknames : new HashMap<>();
    }

    /** Biệt danh của một thành viên; null nếu chưa đặt. */
    public String nicknameOf(String uid) {
        if (uid == null || nicknames == null) return null;
        String nick = nicknames.get(uid);
        return nick != null && !nick.trim().isEmpty() ? nick : null;
    }

    public Map<String, Long> getTyping() { return typing; }
    public void setTyping(Map<String, Long> typing) { this.typing = typing; }
}
