package com.cocotalk.application.ui.conversations;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import com.cocotalk.application.data.model.Conversation;
import com.cocotalk.application.data.model.ConversationLabel;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.utils.Constants;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;

public class ConversationAdapterTest {
    private ConversationAdapter adapter;

    @Before
    public void setUp() {
        adapter = spy(new ConversationAdapter("me", mock(ConversationAdapter.OnConversationClickListener.class)));
        doNothing().when(adapter).notifyDataSetChanged();
        Conversation direct = conversation("c1", Constants.CONVERSATION_TYPE_DIRECT, "hẹn gặp", 10, "me", "u1");
        Conversation stranger = conversation("c2", Constants.CONVERSATION_TYPE_DIRECT, "hello", 20, "me", "u2");
        stranger.setUnreadCount(Collections.singletonMap("me", 2));
        Conversation group = conversation("c3", Constants.CONVERSATION_TYPE_GROUP, "xin chào", 30, "me", "u1", "u2");
        group.setGroupName("Lớp Di Động");
        group.setPinnedBy(Collections.singletonList("me"));
        Map<String, User> users = new HashMap<>();
        users.put("u1", new User("u1", "+84912345678", "Đỗ Ánh", null));
        users.put("u2", new User("u2", "+84987654321", "Bình", null));
        adapter.setUsers(users);
        adapter.submitList(Arrays.asList(direct, stranger, group));
    }

    private static Conversation conversation(String id, String type, String last, long time, String... members) {
        return new Conversation(id, type, Arrays.asList(members), last, time);
    }

    @SuppressWarnings("unchecked")
    private List<String> shown() throws Exception {
        Field field = ConversationAdapter.class.getDeclaredField("items");
        field.setAccessible(true);
        List<String> ids = new ArrayList<>();
        for (Conversation c : (List<Conversation>) field.get(adapter)) ids.add(c.getId());
        return ids;
    }

    @Test
    public void normalize_removesAccentsAndCase() {
        assertEquals("do anh", ConversationAdapter.normalize("  Đỗ Ánh "));
        assertEquals("", ConversationAdapter.normalize(null));
    }

    @Test
    public void submitList_putsPinnedFirst() throws Exception {
        assertEquals(Arrays.asList("c3", "c1", "c2"), shown());
    }

    @Test
    public void filter_findsByNameWithoutAccents() throws Exception {
        adapter.filter("do anh");
        assertEquals(Collections.singletonList("c1"), shown());
        adapter.filter("di dong");
        assertEquals(Collections.singletonList("c3"), shown());
    }

    @Test
    public void filter_findsByPhoneAndLastMessage() throws Exception {
        adapter.filter("0987");
        assertTrue(shown().isEmpty());
        adapter.filter("987654");
        assertEquals(Collections.singletonList("c2"), shown());
        adapter.filter("hen gap");
        assertEquals(Collections.singletonList("c1"), shown());
    }

    @Test
    public void filter_emptyTextRestoresList() throws Exception {
        adapter.filter("zzz");
        assertTrue(shown().isEmpty());
        assertTrue(adapter.isSearching());
        adapter.filter("");
        assertEquals(3, shown().size());
        assertFalse(adapter.isSearching());
    }

    @Test
    public void setFilters_unreadGroupsAndStrangers() throws Exception {
        adapter.setFilters(true, null, false);
        assertEquals(Collections.singletonList("c2"), shown());
        adapter.setFilters(false, null, false, true);
        assertEquals(Collections.singletonList("c3"), shown());
        adapter.setFriendUids(Collections.singleton("u1"));
        adapter.setFilters(false, null, true);
        assertEquals(Collections.singletonList("c2"), shown());
        assertTrue(adapter.hasActiveFilter());
    }

    @Test
    public void setFilters_byLabel() throws Exception {
        ConversationLabel label = new ConversationLabel("Work", "#2196F3", 1);
        label.setId("l1");
        label.setConversationIds(Collections.singletonList("c1"));
        adapter.setLabels(Collections.singletonList(label));
        adapter.setFilters(false, Collections.singleton("l1"), false);
        assertEquals(Collections.singletonList("c1"), shown());
    }

    @Test
    public void deletedConversation_returnsWhenNewMessageArrives() throws Exception {
        adapter.setVisibilityState(Collections.singletonMap("c1", 15L), null);
        assertEquals(Arrays.asList("c3", "c2"), shown());
        adapter.setVisibilityState(Collections.singletonMap("c1", 5L), null);
        assertEquals(3, shown().size());
    }
}
