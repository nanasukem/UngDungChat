package com.cocotalk.application.data.repository;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.cocotalk.application.data.model.Attachment;
import com.cocotalk.application.data.model.Conversation;
import com.cocotalk.application.data.model.Message;
import com.cocotalk.application.testutil.Fakes;
import com.cocotalk.application.utils.Constants;
import com.cocotalk.application.utils.MessageText;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.WriteBatch;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

public class ChatRepoTest {
    private MockedStatic<FirebaseFirestore> firestore;
    private DocumentReference conversationRef;
    private DocumentReference messageRef;
    private CollectionReference messages;
    private WriteBatch batch;
    private ChatRepo repo;

    @Before
    public void setUp() {
        FirebaseFirestore db = mock(FirebaseFirestore.class);
        CollectionReference conversations = mock(CollectionReference.class);
        conversationRef = mock(DocumentReference.class);
        messageRef = mock(DocumentReference.class);
        messages = mock(CollectionReference.class);
        batch = mock(WriteBatch.class);
        when(db.collection(Constants.KEY_COLLECTION_CONVERSATIONS)).thenReturn(conversations);
        when(conversations.document("c1")).thenReturn(conversationRef);
        when(conversationRef.collection(Constants.KEY_SUBCOLLECTION_MESSAGES)).thenReturn(messages);
        when(messages.document()).thenReturn(messageRef);
        when(messages.document(anyString())).thenReturn(messageRef);
        when(messageRef.getId()).thenReturn("new-id");
        when(db.batch()).thenReturn(batch);
        com.google.android.gms.tasks.Task<Void> done = Fakes.success(null);
        when(batch.commit()).thenReturn(done);
        firestore = mockStatic(FirebaseFirestore.class);
        firestore.when(FirebaseFirestore::getInstance).thenReturn(db);
        repo = new ChatRepo();
    }

    @After
    public void tearDown() {
        firestore.close();
    }

    @SuppressWarnings("unchecked")
    private static ArgumentCaptor<Map<String, Object>> mapCaptor() {
        return ArgumentCaptor.forClass(Map.class);
    }

    private Map<String, Object> sentMessage() {
        ArgumentCaptor<Map<String, Object>> captor = mapCaptor();
        verify(batch).set(eq(messageRef), captor.capture());
        return captor.getValue();
    }

    private Map<String, Object> sentConversation() {
        ArgumentCaptor<Map<String, Object>> captor = mapCaptor();
        verify(batch).set(eq(conversationRef), captor.capture(), any(SetOptions.class));
        return captor.getValue();
    }

    @Test
    public void directConversationId_doesNotDependOnOrder() {
        assertEquals("a_b", ChatRepo.directConversationId("a", "b"));
        assertEquals("a_b", ChatRepo.directConversationId("b", "a"));
    }

    @Test
    public void toMillis_acceptsAllTimeTypes() {
        Date date = new Date(1_700_000_000_000L);
        assertEquals(date.getTime(), ChatRepo.toMillis(new Timestamp(date)));
        assertEquals(date.getTime(), ChatRepo.toMillis(date));
        assertEquals(42L, ChatRepo.toMillis(42));
        assertEquals(0L, ChatRepo.toMillis("text"));
        assertEquals(0L, ChatRepo.toMillis(null));
    }

    @Test
    public void someoneElseTyping_ignoresSelfAndExpired() {
        long now = System.currentTimeMillis();
        assertFalse(ChatRepo.someoneElseTyping(null, "me"));
        assertFalse(ChatRepo.someoneElseTyping(Collections.singletonMap("me", now), "me"));
        assertFalse(ChatRepo.someoneElseTyping(
                Collections.singletonMap("other", now - ChatRepo.TYPING_TIMEOUT_MS - 1), "me"));
        assertTrue(ChatRepo.someoneElseTyping(Collections.singletonMap("other", now), "me"));
    }

    @Test
    public void parseConversation_readsFieldsAndDefaults() {
        Map<String, Object> data = new HashMap<>();
        data.put("members", Arrays.asList("me", "other"));
        data.put("lastMessage", "hi");
        data.put("lastMessageTime", 99L);
        data.put("unreadCount", Collections.singletonMap("me", 3L));
        data.put("nicknames", Collections.singletonMap("other", " Bi "));
        data.put("typing", Collections.singletonMap("other", 7L));
        Conversation c = ChatRepo.parseConversation(Fakes.document("c1", data));
        assertEquals("c1", c.getId());
        assertEquals(Constants.CONVERSATION_TYPE_DIRECT, c.getType());
        assertEquals(Arrays.asList("me", "other"), c.getMembers());
        assertEquals(99L, c.getLastMessageTime());
        assertEquals(Integer.valueOf(3), c.getUnreadCount().get("me"));
        assertEquals("Bi", c.nicknameOf("other"));
        assertEquals(Long.valueOf(7), c.getTyping().get("other"));
        assertTrue(c.getAdmins().isEmpty());
    }

    @Test
    public void parseMessage_readsFieldsAndAttachments() {
        Map<String, Object> attachment = new HashMap<>();
        attachment.put("url", "https://x/a.jpg");
        attachment.put("name", "a.jpg");
        attachment.put("mimeType", "image/jpeg");
        attachment.put("size", 20L);
        Map<String, Object> data = new HashMap<>();
        data.put("senderId", "me");
        data.put("type", Constants.MSG_TYPE_IMAGE);
        data.put("createdAt", 10L);
        data.put("isPinned", true);
        data.put("seenBy", Arrays.asList("me", "other"));
        data.put("attachments", Collections.singletonList(attachment));
        Message m = ChatRepo.parseMessage(Fakes.document("m1", data, true), "c1");
        assertEquals("m1", m.getMessageId());
        assertEquals("c1", m.getConversationId());
        assertTrue(m.isPinned());
        assertEquals(10L, m.getPinnedAt());
        assertTrue(m.isPending());
        assertEquals(2, m.getSeenBy().size());
        Attachment a = m.getAttachments().get(0);
        assertEquals("a.jpg", a.getFileName());
        assertEquals("image/jpeg", a.getFileType());
        assertEquals(20L, a.getFileSize());
    }

    @Test
    public void parseMessage_defaultsToTextAndOldRecalledField() {
        Message m = ChatRepo.parseMessage(
                Fakes.document("m1", Collections.singletonMap("recalled", true)), "c1");
        assertEquals(Constants.MSG_TYPE_TEXT, m.getType());
        assertTrue(m.isRecalled());
        assertTrue(m.getCreatedAt() > 0);
        assertFalse(m.isPending());
    }

    @Test
    public void sendMessage_writesMessageAndConversationInOneBatch() {
        Message m = new Message();
        m.setText("hi");
        ChatRepo.CompleteCallback callback = mock(ChatRepo.CompleteCallback.class);
        repo.sendMessage("c1", Constants.CONVERSATION_TYPE_DIRECT, Arrays.asList("me", "other"),
                "me", m, "hi", callback);
        Map<String, Object> sent = sentMessage();
        assertEquals("me", sent.get("senderId"));
        assertEquals("hi", sent.get("text"));
        assertEquals(Constants.MSG_TYPE_TEXT, sent.get("type"));
        assertEquals(Collections.singletonList("me"), sent.get("seenBy"));
        assertSame(FieldValue.serverTimestamp(), sent.get("createdAt"));
        Map<String, Object> conversation = sentConversation();
        assertEquals("hi", conversation.get("lastMessage"));
        assertEquals(Arrays.asList("me", "other"), conversation.get("members"));
        Map<?, ?> unread = (Map<?, ?>) conversation.get("unreadCount");
        assertEquals(0, unread.get("me"));
        assertTrue(unread.get("other") instanceof FieldValue);
        assertEquals("new-id", m.getMessageId());
        verify(batch, times(1)).commit();
        verify(callback).onSuccess();
    }

    @Test
    public void sendMessage_groupDoesNotOverwriteMembers() {
        repo.sendMessage("c1", Constants.CONVERSATION_TYPE_GROUP, Arrays.asList("me", "a", "b"),
                "me", new Message(), "", null);
        assertFalse(sentConversation().containsKey("members"));
    }

    @Test
    public void sendMessage_locationKeepsCoordinates() {
        Message m = new Message();
        m.setType(Constants.MSG_TYPE_LOCATION);
        m.setLatitude(10.85);
        m.setLongitude(106.77);
        repo.sendMessage("c1", Constants.CONVERSATION_TYPE_DIRECT, Arrays.asList("me", "other"), "me", m, "", null);
        Map<String, Object> sent = sentMessage();
        assertEquals(10.85, sent.get("latitude"));
        assertEquals(106.77, sent.get("longitude"));
    }

    @Test
    public void sendMessage_fileUpdatesPreviewName() {
        Message m = new Message();
        m.setType(Constants.MSG_TYPE_FILE);
        m.getAttachments().add(new Attachment("https://x/a.pdf", "a.pdf", "application/pdf", 10));
        repo.sendMessage("c1", Constants.CONVERSATION_TYPE_DIRECT, Arrays.asList("me", "other"), "me", m, "", null);
        assertEquals("a.pdf", sentConversation().get("lastFileName"));
        List<?> attachments = (List<?>) sentMessage().get("attachments");
        assertEquals("https://x/a.pdf", ((Map<?, ?>) attachments.get(0)).get("url"));
    }

    @Test
    public void sendMessage_reportsFailure() {
        com.google.android.gms.tasks.Task<Void> failed = Fakes.failure(new Exception("offline"));
        when(batch.commit()).thenReturn(failed);
        ChatRepo.CompleteCallback callback = mock(ChatRepo.CompleteCallback.class);
        repo.sendMessage("c1", Constants.CONVERSATION_TYPE_DIRECT, Arrays.asList("me", "other"),
                "me", new Message(), "", callback);
        verify(callback).onError("offline");
        verify(callback, never()).onSuccess();
    }

    @Test
    public void recallMessage_clearsContentAndPreview() {
        repo.recallMessage("c1", "m1", "recalled", null);
        ArgumentCaptor<Map<String, Object>> captor = mapCaptor();
        verify(batch).update(eq(messageRef), captor.capture());
        Map<String, Object> update = captor.getValue();
        assertEquals(true, update.get("isRecalled"));
        assertEquals(false, update.get("isPinned"));
        assertEquals("", update.get("text"));
        assertTrue(((List<?>) update.get("attachments")).isEmpty());
        verify(batch).update(conversationRef, "lastMessage", "recalled",
                "lastMessageType", MessageText.TYPE_RECALLED);
    }

    @Test
    public void markSeen_skipsOwnSystemAndAlreadySeenMessages() {
        Message mine = new Message("m1", "c1", "me", "text", "", 1);
        Message system = new Message("m2", "c1", "", "system", "", 2);
        Message seen = new Message("m3", "c1", "other", "text", "", 3);
        seen.getSeenBy().add("me");
        Message fresh = new Message("m4", "c1", "other", "text", "", 4);
        repo.markSeen("c1", "me", Arrays.asList(mine, system, seen, fresh));
        verify(messages, times(1)).document(anyString());
        verify(messages).document("m4");
        verify(batch).commit();
    }

    @Test
    public void markSeen_withoutNewMessagesDoesNotWrite() {
        repo.markSeen("c1", "me", Collections.singletonList(new Message("m1", "c1", "me", "text", "", 1)));
        repo.markSeen("c1", "me", null);
        verify(batch, never()).commit();
    }
}
