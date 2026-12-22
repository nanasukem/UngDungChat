package com.cocotalk.application.data.model;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class ModelTest {
    @Test
    public void user_updatesLowercaseNameWithDisplayName() {
        User user = new User("u1", "+84912345678", "Minh Thy", null);
        assertEquals("minh thy", user.getNameLower());
        user.setDisplayName("Bao Ngoc");
        assertEquals("bao ngoc", user.getNameLower());
        user.setDisplayName(null);
        assertEquals("", user.getNameLower());
    }

    @Test
    public void newMessage_startsWithoutFlagsOrAttachments() {
        Message m = new Message("m1", "c1", "u1", "text", "hi", 5L);
        assertFalse(m.isRecalled());
        assertFalse(m.isPinned());
        assertTrue(m.getAttachments().isEmpty());
        assertTrue(m.getSeenBy().isEmpty());
        assertEquals(5L, m.getCreatedAt());
    }

    @Test
    public void nicknameOf_ignoresBlankAndMissing() {
        Conversation c = new Conversation();
        Map<String, String> nicknames = new HashMap<>();
        nicknames.put("u1", "Bi");
        nicknames.put("u2", "  ");
        c.setNicknames(nicknames);
        assertEquals("Bi", c.nicknameOf("u1"));
        assertNull(c.nicknameOf("u2"));
        assertNull(c.nicknameOf("u3"));
        assertNull(c.nicknameOf(null));
        c.setNicknames(null);
        assertNull(c.nicknameOf("u1"));
    }

    @Test
    public void label_containsConversation() {
        ConversationLabel label = new ConversationLabel("Work", "#2196F3", 1L);
        assertFalse(label.contains("c1"));
        label.setConversationIds(Arrays.asList("c1", "c2"));
        assertTrue(label.contains("c1"));
        assertFalse(label.contains(null));
        label.setConversationIds(null);
        assertFalse(label.contains("c1"));
    }
}
