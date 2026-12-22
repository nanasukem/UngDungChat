package com.cocotalk.application.ui.chat;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import android.content.Context;
import android.view.View;
import com.cocotalk.application.R;
import com.cocotalk.application.data.model.Message;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.testutil.Fakes;
import com.cocotalk.application.utils.Constants;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;

public class MessageAdapterTest {
    private MessageAdapter adapter;

    @Before
    public void setUp() {
        adapter = spy(new MessageAdapter("me"));
        doNothing().when(adapter).notifyDataSetChanged();
        doNothing().when(adapter).notifyItemInserted(anyInt());
        doNothing().when(adapter).notifyItemRemoved(anyInt());
    }

    private static Message message(String id, String sender, String type, long time, String... seenBy) {
        Message m = new Message(id, "c1", sender, type, "hi", time);
        m.setSeenBy(new ArrayList<>(Arrays.asList(seenBy)));
        return m;
    }

    @SuppressWarnings("unchecked")
    private Map<Integer, List<User>> seenHeads() throws Exception {
        Field field = MessageAdapter.class.getDeclaredField("seenHeadsAt");
        field.setAccessible(true);
        return (Map<Integer, List<User>>) field.get(adapter);
    }

    @Test
    public void isEmojiOnly_acceptsOneToThreeEmoji() {
        assertTrue(MessageAdapter.isEmojiOnly("\uD83D\uDE00"));
        assertTrue(MessageAdapter.isEmojiOnly(" \uD83D\uDE00\uD83D\uDE00\uD83D\uDE00 "));
        assertTrue(MessageAdapter.isEmojiOnly("\u2764\uFE0F"));
    }

    @Test
    public void isEmojiOnly_rejectsTextAndTooMany() {
        assertFalse(MessageAdapter.isEmojiOnly(null));
        assertFalse(MessageAdapter.isEmojiOnly("  "));
        assertFalse(MessageAdapter.isEmojiOnly("ok \uD83D\uDE00"));
        assertFalse(MessageAdapter.isEmojiOnly("\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00"));
    }

    @Test
    public void getItemViewType_dependsOnTypeAndSender() {
        adapter.submitList(Arrays.asList(
                message("1", "me", Constants.MSG_TYPE_TEXT, 1),
                message("2", "other", Constants.MSG_TYPE_TEXT, 2),
                message("3", "me", Constants.MSG_TYPE_IMAGE, 3),
                message("4", "other", Constants.MSG_TYPE_FILE, 4),
                message("5", "me", Constants.MSG_TYPE_CALL, 5),
                message("6", "", Constants.MSG_TYPE_SYSTEM, 6)));
        assertEquals(MessageAdapter.VT_TEXT_SENT, adapter.getItemViewType(0));
        assertEquals(MessageAdapter.VT_TEXT_RECEIVED, adapter.getItemViewType(1));
        assertEquals(MessageAdapter.VT_IMAGE_SENT, adapter.getItemViewType(2));
        assertEquals(MessageAdapter.VT_FILE_RECEIVED, adapter.getItemViewType(3));
        assertEquals(MessageAdapter.VT_CALL_SENT, adapter.getItemViewType(4));
        assertEquals(MessageAdapter.VT_SYSTEM, adapter.getItemViewType(5));
    }

    @Test
    public void typingRow_isAddedAtTheEnd() {
        adapter.submitList(Collections.singletonList(message("1", "me", "text", 1)));
        adapter.setOtherTyping(true);
        assertEquals(2, adapter.getItemCount());
        assertEquals(MessageAdapter.VT_TYPING, adapter.getItemViewType(1));
        adapter.setOtherTyping(false);
        assertEquals(1, adapter.getItemCount());
    }

    @Test
    public void positionOf_findsMessage() {
        adapter.submitList(Arrays.asList(message("1", "me", "text", 1), message("2", "me", "text", 2)));
        assertEquals(1, adapter.positionOf("2"));
        assertEquals(-1, adapter.positionOf("9"));
        assertEquals(-1, adapter.positionOf(null));
    }

    @Test
    public void statusFor_showsStateOfLastOwnMessage() {
        Context context = Fakes.context();
        View view = mock(View.class);
        when(view.getContext()).thenReturn(context);
        Message first = message("1", "me", "text", 1);
        Message last = message("2", "me", "text", 10);
        last.setPending(true);
        adapter.submitList(Arrays.asList(first, last));
        assertNull(adapter.statusFor(view, first));
        assertEquals(Fakes.text(R.string.message_sending), adapter.statusFor(view, last));
        last.setPending(false);
        assertEquals(Fakes.text(R.string.message_sent), adapter.statusFor(view, last));
        adapter.setDeliveredAt(Collections.singletonMap("other", 10L));
        assertEquals(Fakes.text(R.string.message_delivered), adapter.statusFor(view, last));
        last.setSeenBy(Arrays.asList("me", "other"));
        assertNull(adapter.statusFor(view, last));
    }

    @Test
    public void seenHead_isPlacedAtNewestReadMessage() throws Exception {
        User other = new User();
        other.setUid("other");
        adapter.setOtherUser(other);
        adapter.submitList(Arrays.asList(
                message("1", "me", "text", 1, "me", "other"),
                message("2", "me", "text", 2, "me", "other"),
                message("3", "me", "text", 3, "me")));
        assertEquals(Collections.singletonMap(1, Collections.singletonList(other)), seenHeads());
    }
}
