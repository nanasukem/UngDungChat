package com.cocotalk.application.data.repository;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.cocotalk.application.data.model.FriendRequest;
import com.cocotalk.application.testutil.Fakes;
import com.cocotalk.application.utils.Constants;
import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.WriteBatch;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

public class FriendRepoTest {
    private MockedStatic<FirebaseFirestore> firestore;
    private DocumentReference mySide;
    private DocumentReference theirSide;
    private DocumentReference conversationRef;
    private WriteBatch batch;
    private FriendRepo.CompleteCallback callback;
    private FriendRepo repo;

    @Before
    public void setUp() {
        FirebaseFirestore db = mock(FirebaseFirestore.class);
        CollectionReference users = mock(CollectionReference.class);
        CollectionReference conversations = mock(CollectionReference.class);
        CollectionReference messages = mock(CollectionReference.class);
        conversationRef = mock(DocumentReference.class);
        DocumentReference messageRef = mock(DocumentReference.class);
        batch = mock(WriteBatch.class);
        callback = mock(FriendRepo.CompleteCallback.class);
        when(db.collection(Constants.KEY_COLLECTION_USERS)).thenReturn(users);
        when(db.collection(Constants.KEY_COLLECTION_CONVERSATIONS)).thenReturn(conversations);
        when(conversations.document("a_b")).thenReturn(conversationRef);
        when(conversationRef.collection(Constants.KEY_SUBCOLLECTION_MESSAGES)).thenReturn(messages);
        when(messages.document()).thenReturn(messageRef);
        mySide = friendRef(users, "a", "b");
        theirSide = friendRef(users, "b", "a");
        when(db.batch()).thenReturn(batch);
        Task<Void> done = Fakes.success(null);
        when(batch.commit()).thenReturn(done);
        firestore = mockStatic(FirebaseFirestore.class);
        firestore.when(FirebaseFirestore::getInstance).thenReturn(db);
        repo = new FriendRepo();
    }

    @After
    public void tearDown() {
        firestore.close();
    }

    private static DocumentReference friendRef(CollectionReference users, String owner, String friend) {
        DocumentReference user = mock(DocumentReference.class);
        CollectionReference friends = mock(CollectionReference.class);
        DocumentReference ref = mock(DocumentReference.class);
        DocumentSnapshot profile = Fakes.document(owner,
                Collections.singletonMap("displayName", "Name " + owner));
        Task<DocumentSnapshot> loaded = Fakes.success(profile);
        when(users.document(owner)).thenReturn(user);
        when(user.get()).thenReturn(loaded);
        when(user.collection(Constants.KEY_SUBCOLLECTION_FRIENDS)).thenReturn(friends);
        when(friends.document(friend)).thenReturn(ref);
        return ref;
    }

    @Test
    public void sendFriendRequest_writesPendingOnBothSides() {
        repo.sendFriendRequest("a", "b", callback);
        ArgumentCaptor<Object> mine = ArgumentCaptor.forClass(Object.class);
        ArgumentCaptor<Object> theirs = ArgumentCaptor.forClass(Object.class);
        verify(batch).set(eq(mySide), mine.capture());
        verify(batch).set(eq(theirSide), theirs.capture());
        FriendRequest first = (FriendRequest) mine.getValue();
        FriendRequest second = (FriendRequest) theirs.getValue();
        assertEquals("b", first.getFriendUid());
        assertEquals("a", second.getFriendUid());
        assertEquals("a", first.getSenderUid());
        assertEquals("a", second.getSenderUid());
        assertEquals(Constants.FRIEND_STATUS_PENDING, first.getStatus());
        assertEquals(Constants.FRIEND_STATUS_PENDING, second.getStatus());
        verify(callback).onSuccess();
    }

    @Test
    @SuppressWarnings("unchecked")
    public void acceptFriendRequest_updatesBothSidesAndOpensConversation() {
        repo.acceptFriendRequest("a", "b", callback);
        verify(batch).update(mySide, "status", Constants.FRIEND_STATUS_ACCEPTED);
        verify(batch).update(theirSide, "status", Constants.FRIEND_STATUS_ACCEPTED);
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(batch).set(eq(conversationRef), captor.capture(), any(SetOptions.class));
        assertEquals(Arrays.asList("a", "b"), captor.getValue().get("members"));
        assertEquals(Constants.CONVERSATION_TYPE_DIRECT, captor.getValue().get("type"));
        verify(callback).onSuccess();
    }

    @Test
    public void sendFriendRequest_reportsFailure() {
        Task<Void> failed = Fakes.failure(new Exception("denied"));
        when(batch.commit()).thenReturn(failed);
        repo.sendFriendRequest("a", "b", callback);
        verify(callback).onError("denied");
        verify(callback, never()).onSuccess();
    }
}
