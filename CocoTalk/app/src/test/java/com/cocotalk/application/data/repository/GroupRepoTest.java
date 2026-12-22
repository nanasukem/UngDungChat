package com.cocotalk.application.data.repository;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.cocotalk.application.testutil.Fakes;
import com.cocotalk.application.utils.Constants;
import com.cocotalk.application.utils.MessageText;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Transaction;
import com.google.firebase.firestore.WriteBatch;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

public class GroupRepoTest {
    private MockedStatic<FirebaseFirestore> firestore;
    private DocumentReference groupRef;
    private DocumentReference messageRef;
    private WriteBatch batch;
    private Transaction transaction;
    private ChatRepo.CompleteCallback callback;
    private GroupRepo repo;

    @Before
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void setUp() {
        FirebaseFirestore db = mock(FirebaseFirestore.class);
        CollectionReference conversations = mock(CollectionReference.class);
        CollectionReference messages = mock(CollectionReference.class);
        groupRef = mock(DocumentReference.class);
        messageRef = mock(DocumentReference.class);
        batch = mock(WriteBatch.class);
        transaction = mock(Transaction.class);
        callback = mock(ChatRepo.CompleteCallback.class);
        when(db.collection(Constants.KEY_COLLECTION_CONVERSATIONS)).thenReturn(conversations);
        when(conversations.document()).thenReturn(groupRef);
        when(conversations.document(anyString())).thenReturn(groupRef);
        when(groupRef.getId()).thenReturn("g1");
        when(groupRef.collection(Constants.KEY_SUBCOLLECTION_MESSAGES)).thenReturn(messages);
        when(messages.document()).thenReturn(messageRef);
        when(db.batch()).thenReturn(batch);
        com.google.android.gms.tasks.Task<Void> done = Fakes.success(null);
        when(batch.commit()).thenReturn(done);
        when(db.runTransaction(any(Transaction.Function.class))).thenAnswer(invocation -> {
            Transaction.Function function = invocation.getArgument(0);
            try {
                return Fakes.success(function.apply(transaction));
            } catch (RuntimeException e) {
                return Fakes.failure(e);
            }
        });
        firestore = mockStatic(FirebaseFirestore.class);
        firestore.when(FirebaseFirestore::getInstance).thenReturn(db);
        repo = new GroupRepo();
    }

    @After
    public void tearDown() {
        firestore.close();
    }

    private void groupHas(List<String> members, List<String> admins) throws Exception {
        Map<String, Object> data = new HashMap<>();
        data.put("members", members);
        data.put("admins", admins);
        com.google.firebase.firestore.DocumentSnapshot snapshot = Fakes.document("g1", data);
        when(transaction.get(groupRef)).thenReturn(snapshot);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> transactionUpdate() {
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(transaction).update(eq(groupRef), captor.capture());
        return captor.getValue();
    }

    @Test
    public void joinNames_formatsList() {
        assertEquals("", GroupRepo.joinNames(Collections.emptyList()));
        assertEquals("An", GroupRepo.joinNames(Collections.singletonList("An")));
        assertEquals("An, Binh và Chi", GroupRepo.joinNames(Arrays.asList("An", "Binh", "Chi")));
    }

    @Test
    @SuppressWarnings("unchecked")
    public void createGroup_makesCreatorAdminAndRemovesDuplicates() {
        GroupRepo.CreateCallback created = mock(GroupRepo.CreateCallback.class);
        repo.createGroup("me", "An", "Lop", Arrays.asList("a", "b", "a", "me"), null, created);
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(batch).set(eq(groupRef), captor.capture());
        Map<String, Object> data = captor.getValue();
        assertEquals(Arrays.asList("me", "a", "b"), data.get("members"));
        assertEquals(Collections.singletonList("me"), data.get("admins"));
        assertEquals("Lop", data.get("groupName"));
        assertEquals("", data.get("groupAvatar"));
        assertEquals(0, ((Map<?, ?>) data.get("unreadCount")).get("me"));
        assertEquals(1, ((Map<?, ?>) data.get("unreadCount")).get("a"));
        verify(created).onSuccess("g1");
    }

    @Test
    public void addMembers_emptyListDoesNotWrite() {
        repo.addMembers("g1", "An", Collections.emptyList(), Collections.emptyList(), callback);
        verify(callback).onSuccess();
        verify(batch, never()).commit();
    }

    @Test
    public void removeMember_requiresAdmin() throws Exception {
        groupHas(Arrays.asList("me", "a", "b"), Collections.singletonList("a"));
        repo.removeMember("g1", "me", "An", "b", "Binh", callback);
        verify(callback).onError(anyString());
        verify(callback, never()).onSuccess();
        verify(transaction, never()).set(any(DocumentReference.class), any());
    }

    @Test
    public void removeMember_adminWritesSystemMessage() throws Exception {
        groupHas(Arrays.asList("me", "a", "b"), Collections.singletonList("me"));
        repo.removeMember("g1", "me", "An", "b", "Binh", callback);
        Map<String, Object> update = transactionUpdate();
        assertSame(FieldValue.delete(), update.get("unreadCount.b"));
        assertEquals(MessageText.SYS_REMOVE, ((Map<?, ?>) update.get("lastSystem")).get("action"));
        verify(callback).onSuccess();
    }

    @Test
    public void leaveGroup_transfersAdminToChosenMember() throws Exception {
        groupHas(Arrays.asList("me", "a", "b"), Collections.singletonList("me"));
        repo.leaveGroup("g1", "me", "An", "b", "Binh", callback);
        Map<String, Object> update = transactionUpdate();
        assertEquals(Arrays.asList("a", "b"), update.get("members"));
        assertEquals(Collections.singletonList("b"), update.get("admins"));
        verify(callback).onSuccess();
    }

    @Test
    public void leaveGroup_keepsAtLeastOneAdmin() throws Exception {
        groupHas(Arrays.asList("me", "a", "b"), Collections.singletonList("me"));
        repo.leaveGroup("g1", "me", "An", callback);
        assertEquals(Collections.singletonList("a"), transactionUpdate().get("admins"));
    }

    @Test
    public void leaveGroup_lastMemberDeletesGroup() throws Exception {
        groupHas(Collections.singletonList("me"), Collections.singletonList("me"));
        repo.leaveGroup("g1", "me", "An", callback);
        verify(transaction).delete(groupRef);
        verify(callback).onSuccess();
    }

    @Test
    public void disbandGroup_onlyAdminCanDelete() throws Exception {
        groupHas(Arrays.asList("me", "a"), Collections.singletonList("a"));
        repo.disbandGroup("g1", "me", callback);
        verify(transaction, never()).delete(any(DocumentReference.class));
        verify(callback).onError(anyString());
        repo.disbandGroup("g1", "a", callback);
        verify(transaction).delete(groupRef);
        verify(callback).onSuccess();
    }

    @Test
    @SuppressWarnings("unchecked")
    public void renameGroup_updatesNameAndPreview() {
        repo.renameGroup("g1", "An", "Nhom moi", callback);
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(batch).update(eq(groupRef), captor.capture());
        assertEquals("Nhom moi", captor.getValue().get("groupName"));
        assertEquals(Constants.MSG_TYPE_SYSTEM, captor.getValue().get("lastMessageType"));
        verify(callback).onSuccess();
    }
}
