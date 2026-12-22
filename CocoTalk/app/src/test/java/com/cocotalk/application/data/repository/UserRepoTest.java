package com.cocotalk.application.data.repository;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import android.content.Context;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.testutil.Fakes;
import com.cocotalk.application.utils.Constants;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

public class UserRepoTest {
    private MockedStatic<FirebaseFirestore> firestore;
    private CollectionReference users;
    private UserRepo repo;

    @Before
    public void setUp() {
        FirebaseFirestore db = mock(FirebaseFirestore.class);
        users = mock(CollectionReference.class);
        when(db.collection(Constants.KEY_COLLECTION_USERS)).thenReturn(users);
        firestore = mockStatic(FirebaseFirestore.class);
        firestore.when(FirebaseFirestore::getInstance).thenReturn(db);
        repo = new UserRepo();
    }

    @After
    public void tearDown() {
        firestore.close();
    }

    private static com.google.firebase.firestore.DocumentSnapshot user(String id, String name, String phone) {
        Map<String, Object> data = new HashMap<>();
        data.put("displayName", name);
        data.put("phone", phone);
        return Fakes.document(id, data);
    }

    private static Query returning(QuerySnapshot snapshot) {
        com.google.android.gms.tasks.Task<QuerySnapshot> task = Fakes.success(snapshot);
        Query query = mock(Query.class, invocation ->
                "get".equals(invocation.getMethod().getName()) ? task : invocation.getMock());
        return query;
    }

    private List<String> search(String text) {
        Query prefix = returning(Fakes.query());
        Query all = returning(Fakes.query(
                user("u1", "Đỗ Ánh", "+84912345678"), user("u2", "Bình", "+84987654321")));
        when(users.orderBy("nameLower")).thenReturn(prefix);
        when(users.limit(100)).thenReturn(all);
        List<String> ids = new ArrayList<>();
        repo.searchUsers(text, new UserRepo.UsersListCallback() {
            @Override
            public void onResult(List<User> found) {
                for (User u : found) ids.add(u.getUid());
            }

            @Override
            public void onError(String message) {
                fail(message);
            }
        });
        return ids;
    }

    @Test
    public void parseUserSnapshot_hidesPresenceWhenDisabled() {
        Map<String, Object> data = new HashMap<>();
        data.put("displayName", "An");
        data.put("isOnline", true);
        data.put("lastSeen", 50L);
        User visible = UserRepo.parseUserSnapshot(Fakes.document("u1", data));
        assertTrue(visible.isOnline());
        assertEquals(50L, visible.getLastSeen());
        data.put("showOnlineStatus", false);
        User hidden = UserRepo.parseUserSnapshot(Fakes.document("u1", data));
        assertFalse(hidden.isOnline());
        assertEquals(0L, hidden.getLastSeen());
    }

    @Test
    public void findUserByPhone_normalizesNumber() {
        Query found = returning(Fakes.query(user("u1", "An", "+84912345678")));
        when(users.whereEqualTo("phone", "+84912345678")).thenReturn(found);
        UserRepo.UserCallback callback = mock(UserRepo.UserCallback.class);
        repo.findUserByPhone("0912 345 678", callback);
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(callback).onResult(captor.capture());
        assertEquals("u1", captor.getValue().getUid());
    }

    @Test
    public void findUserByPhone_blankDoesNotQuery() {
        UserRepo.UserCallback callback = mock(UserRepo.UserCallback.class);
        repo.findUserByPhone(" ", callback);
        verify(callback).onResult(null);
        verifyNoInteractions(users);
    }

    @Test
    public void searchUsers_matchesNameWithoutAccents() {
        assertEquals(Collections.singletonList("u1"), search("do anh"));
        assertEquals(Collections.singletonList("u2"), search("BINH"));
    }

    @Test
    public void searchUsers_matchesPartOfPhone() {
        assertEquals(Collections.singletonList("u1"), search("0912"));
        assertEquals(Collections.singletonList("u2"), search("654321"));
    }

    @Test
    public void searchUsers_returnsEmptyWhenNothingMatches() {
        assertTrue(search("khong ton tai").isEmpty());
        assertTrue(search("   ").isEmpty());
    }

    @Test
    public void onlineStatusCache_isSavedPerUser() {
        Context context = Fakes.context();
        assertTrue(UserRepo.isShowOnlineStatusCached(context, "u1"));
        UserRepo.cacheShowOnlineStatus(context, "u1", false);
        assertFalse(UserRepo.isShowOnlineStatusCached(context, "u1"));
        assertTrue(UserRepo.isShowOnlineStatusCached(context, "u2"));
    }
}
