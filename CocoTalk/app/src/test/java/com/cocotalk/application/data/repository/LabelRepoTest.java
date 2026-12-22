package com.cocotalk.application.data.repository;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.cocotalk.application.data.model.ConversationLabel;
import com.cocotalk.application.testutil.Fakes;
import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.WriteBatch;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;

public class LabelRepoTest {
    private MockedStatic<FirebaseFirestore> firestore;
    private CollectionReference labels;
    private WriteBatch batch;
    private LabelRepo.CompleteCallback callback;
    private LabelRepo repo;

    @Before
    public void setUp() {
        FirebaseFirestore db = mock(FirebaseFirestore.class);
        CollectionReference users = mock(CollectionReference.class);
        DocumentReference user = mock(DocumentReference.class);
        labels = mock(CollectionReference.class);
        batch = mock(WriteBatch.class);
        callback = mock(LabelRepo.CompleteCallback.class);
        when(db.collection("users")).thenReturn(users);
        when(users.document("me")).thenReturn(user);
        when(user.collection("labels")).thenReturn(labels);
        when(db.batch()).thenReturn(batch);
        Task<Void> done = Fakes.success(null);
        when(batch.commit()).thenReturn(done);
        firestore = mockStatic(FirebaseFirestore.class);
        firestore.when(FirebaseFirestore::getInstance).thenReturn(db);
        repo = new LabelRepo();
    }

    @After
    public void tearDown() {
        firestore.close();
    }

    private static ConversationLabel label(String id, String... conversations) {
        ConversationLabel label = new ConversationLabel(id, "#2196F3", 1L);
        label.setId(id);
        label.setConversationIds(new ArrayList<>(Arrays.asList(conversations)));
        return label;
    }

    @Test
    public void setConversationLabels_writesOnlyChangedLabels() {
        DocumentReference added = mock(DocumentReference.class);
        DocumentReference removed = mock(DocumentReference.class);
        when(labels.document("add")).thenReturn(added);
        when(labels.document("remove")).thenReturn(removed);
        repo.setConversationLabels("me", "c1",
                Arrays.asList(label("add"), label("remove", "c1"), label("keep", "c1")),
                new HashSet<>(Arrays.asList("add", "keep")), callback);
        verify(batch).update(eq(added), eq("conversationIds"), any(FieldValue.class));
        verify(batch).update(eq(removed), eq("conversationIds"), any(FieldValue.class));
        verify(labels, never()).document("keep");
        verify(callback).onSuccess();
    }

    @Test
    public void setConversationLabels_withoutChangesDoesNotWrite() {
        repo.setConversationLabels("me", "c1", Collections.singletonList(label("keep", "c1")),
                Collections.singleton("keep"), callback);
        verify(batch, never()).commit();
        verify(callback).onSuccess();
    }
}
