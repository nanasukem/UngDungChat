package com.cocotalk.application.utils;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import android.content.Context;
import com.cocotalk.application.R;
import com.cocotalk.application.data.model.Attachment;
import com.cocotalk.application.data.model.Conversation;
import com.cocotalk.application.data.model.Message;
import com.cocotalk.application.testutil.Fakes;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import org.mockito.MockedStatic;

public class MessageTextTest {
    private final Context context = Fakes.context();

    private static Message message(String type, String text) {
        return new Message("m1", "c1", "u1", type, text, 1L);
    }

    @Test
    public void previewFor_textKeepsContent() {
        assertEquals("hello", MessageText.previewFor(context, message(Constants.MSG_TYPE_TEXT, "hello")));
    }

    @Test
    public void previewFor_recalledHidesContent() {
        Message m = message(Constants.MSG_TYPE_TEXT, "secret");
        m.setRecalled(true);
        assertEquals(Fakes.text(R.string.message_recalled), MessageText.previewFor(context, m));
    }

    @Test
    public void previewFor_mediaUsesLabel() {
        assertEquals(Fakes.text(R.string.preview_image), MessageText.previewFor(context, message(Constants.MSG_TYPE_IMAGE, "")));
        assertEquals(Fakes.text(R.string.preview_video), MessageText.previewFor(context, message(Constants.MSG_TYPE_VIDEO, "")));
        assertEquals(Fakes.text(R.string.preview_audio), MessageText.previewFor(context, message(Constants.MSG_TYPE_AUDIO, "")));
        assertEquals(Fakes.text(R.string.preview_location), MessageText.previewFor(context, message(Constants.MSG_TYPE_LOCATION, "")));
        assertEquals(Fakes.text(R.string.preview_sticker), MessageText.previewFor(context, message(Constants.MSG_TYPE_STICKER, "")));
    }

    @Test
    public void previewFor_fileIncludesName() {
        Message m = message(Constants.MSG_TYPE_FILE, "");
        m.getAttachments().add(new Attachment("https://x/a.pdf", "a.pdf", "application/pdf", 10));
        assertEquals(Fakes.text(R.string.preview_file, "a.pdf"), MessageText.previewFor(context, m));
    }

    @Test
    public void previewFor_callAddsStatus() {
        Message m = message(Constants.MSG_TYPE_CALL, "");
        m.setCallType(Constants.CALL_TYPE_VIDEO);
        m.setCallStatus(Constants.CALL_STATUS_MISSED);
        assertEquals(Fakes.text(R.string.preview_call_video) + " - " + Fakes.text(R.string.call_status_missed),
                MessageText.previewFor(context, m));
        m.setCallType(Constants.CALL_TYPE_VOICE);
        m.setCallStatus(Constants.CALL_STATUS_ENDED);
        assertEquals(Fakes.text(R.string.preview_call_voice), MessageText.previewFor(context, m));
    }

    @Test
    public void systemText_describesGroupEvents() {
        assertEquals(Fakes.text(R.string.sys_group_created, "An", "Lop"),
                MessageText.systemText(context, MessageText.SYS_CREATE, "An", null, "Lop", null));
        assertEquals(Fakes.text(R.string.sys_group_left, "An"),
                MessageText.systemText(context, MessageText.SYS_LEAVE, "An", null, null, null));
        assertEquals(Fakes.text(R.string.sys_group_removed, "An", "Binh"),
                MessageText.systemText(context, MessageText.SYS_REMOVE, "An", Collections.singletonList("Binh"), null, null));
    }

    @Test
    public void systemText_usesPlaceholderForMissingName() {
        assertEquals(Fakes.text(R.string.sys_group_left, Fakes.text(R.string.sys_someone)),
                MessageText.systemText(context, MessageText.SYS_LEAVE, " ", null, null, null));
    }

    @Test
    public void systemText_unknownActionUsesFallback() {
        assertEquals("old text", MessageText.systemText(context, "other", "An", null, null, "old text"));
        assertEquals("", MessageText.systemText(context, null, "An", null, null, null));
    }

    @Test
    public void systemText_nicknameCases() {
        List<String> target = Collections.singletonList("Binh");
        assertEquals(Fakes.text(R.string.sys_nickname_set, "An", "Binh", "Bi"),
                MessageText.systemText(context, MessageText.SYS_NICKNAME, "An", target, null, "Bi", null));
        assertEquals(Fakes.text(R.string.sys_nickname_cleared, "An", "Binh"),
                MessageText.systemText(context, MessageText.SYS_NICKNAME, "An", target, null, "", null));
        assertEquals(Fakes.text(R.string.sys_nickname_set_self, "An", "A"),
                MessageText.systemText(context, MessageText.SYS_NICKNAME, "An", null, null, "A", null));
    }

    @Test
    public void systemText_friendAcceptedDependsOnViewer() {
        FirebaseUser user = mock(FirebaseUser.class);
        when(user.getUid()).thenReturn("u1", "u2");
        FirebaseAuth auth = mock(FirebaseAuth.class);
        when(auth.getCurrentUser()).thenReturn(user);
        List<String> target = Collections.singletonList("Binh");
        try (MockedStatic<FirebaseAuth> mocked = mockStatic(FirebaseAuth.class)) {
            mocked.when(FirebaseAuth::getInstance).thenReturn(auth);
            assertEquals(Fakes.text(R.string.msg_became_friends, "Binh"),
                    MessageText.systemText(context, MessageText.SYS_FRIEND_ACCEPTED, "u1", "An", target, null, null, null));
            assertEquals(Fakes.text(R.string.notif_friend_accepted_sender_body, "An"),
                    MessageText.systemText(context, MessageText.SYS_FRIEND_ACCEPTED, "u1", "An", target, null, null, null));
        }
    }

    @Test
    public void joinNames_handlesOneAndMany() {
        assertEquals("", MessageText.joinNames(context, Collections.emptyList()));
        assertEquals("An", MessageText.joinNames(context, Collections.singletonList("An")));
        assertEquals(Fakes.text(R.string.names_and, "An, Binh", "Chi"),
                MessageText.joinNames(context, Arrays.asList("An", "Binh", "Chi")));
    }

    @Test
    public void conversationPreview_supportsOldRecalledAndSystemData() {
        Conversation c = new Conversation();
        assertEquals("", MessageText.conversationPreview(context, c));
        c.setLastMessage("saved");
        assertEquals("saved", MessageText.conversationPreview(context, c));
        c.setLastMessageType(MessageText.TYPE_RECALLED);
        assertEquals(Fakes.text(R.string.message_recalled), MessageText.conversationPreview(context, c));
        Map<String, Object> system = new HashMap<>();
        system.put("action", MessageText.SYS_RENAME);
        system.put("actorName", "An");
        system.put("groupName", "Lop");
        c.setLastMessageType(Constants.MSG_TYPE_SYSTEM);
        c.setLastSystem(system);
        assertEquals(Fakes.text(R.string.sys_group_renamed, "An", "Lop"), MessageText.conversationPreview(context, c));
    }
}
