package com.cocotalk.application.data.model;

import java.util.ArrayList;
import java.util.List;

public class ConversationLabel {
    private String id;
    private String name;
    private String color;
    private List<String> conversationIds;
    private long createdAt;

    public ConversationLabel() {
        this.conversationIds = new ArrayList<>();
    }

    public ConversationLabel(String name, String color, long createdAt) {
        this.name = name;
        this.color = color;
        this.createdAt = createdAt;
        this.conversationIds = new ArrayList<>();
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }

    public List<String> getConversationIds() { return conversationIds; }
    public void setConversationIds(List<String> conversationIds) { this.conversationIds = conversationIds; }

    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

    public boolean contains(String conversationId) {
        return conversationIds != null && conversationId != null && conversationIds.contains(conversationId);
    }
}
