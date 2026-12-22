package com.cocotalk.application.utils;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import android.content.Context;
import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import com.cocotalk.application.testutil.Fakes;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

public class ChatVisibilityHelperTest {
    @Rule
    public final InstantTaskExecutorRule rule = new InstantTaskExecutorRule();

    private Context context;

    @Before
    public void setUp() {
        context = Fakes.context();
    }

    @Test
    public void deleteConversation_savesTimePerAccount() {
        long before = System.currentTimeMillis();
        ChatVisibilityHelper.deleteConversation(context, "u1", "a_b");
        assertTrue(ChatVisibilityHelper.getDeletedAt(context, "u1", "a_b") >= before);
        assertEquals(0L, ChatVisibilityHelper.getDeletedAt(context, "u2", "a_b"));
        assertEquals(0L, ChatVisibilityHelper.getDeletedAt(context, "u1", null));
    }

    @Test
    public void restoreConversation_removesMark() {
        ChatVisibilityHelper.deleteConversation(context, "u1", "a_b");
        ChatVisibilityHelper.restoreConversation(context, "u1", "a_b");
        assertTrue(ChatVisibilityHelper.getDeletedMap(context, "u1").isEmpty());
    }

    @Test
    public void getDeletedMap_ignoresBrokenEntries() {
        context.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE).edit()
                .putStringSet("deleted_convs_u1", new HashSet<>(Arrays.asList("ok|5", "bad", "x|abc", "|7")))
                .apply();
        assertEquals(Collections.singletonMap("ok", 5L), ChatVisibilityHelper.getDeletedMap(context, "u1"));
    }

    @Test
    public void hiddenPin_isCheckedPerAccount() {
        assertFalse(ChatVisibilityHelper.hasHiddenPin(context, "u1"));
        ChatVisibilityHelper.setHiddenPin(context, "u1", "2468");
        assertTrue(ChatVisibilityHelper.hasHiddenPin(context, "u1"));
        assertTrue(ChatVisibilityHelper.verifyHiddenPin(context, "u1", "2468"));
        assertFalse(ChatVisibilityHelper.verifyHiddenPin(context, "u1", "1111"));
        assertFalse(ChatVisibilityHelper.verifyHiddenPin(context, "u1", "24680"));
        assertFalse(ChatVisibilityHelper.verifyHiddenPin(context, "u2", "2468"));
    }

    @Test
    public void hideAndUnhideConversation() {
        ChatVisibilityHelper.hideConversation(context, "u1", "a_b");
        assertTrue(ChatVisibilityHelper.isHidden(context, "u1", "a_b"));
        ChatVisibilityHelper.unhideConversation(context, "u1", "a_b");
        assertFalse(ChatVisibilityHelper.isHidden(context, "u1", "a_b"));
    }

    @Test
    public void pendingUndo_isConsumedOnce() {
        ChatVisibilityHelper.setPendingUndoConversationId("a_b");
        assertEquals("a_b", ChatVisibilityHelper.consumePendingUndoConversationId());
        assertNull(ChatVisibilityHelper.consumePendingUndoConversationId());
    }
}
