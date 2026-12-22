package com.cocotalk.application.ui.search;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import com.cocotalk.application.data.model.FriendRequest;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.data.repository.FriendRepo;
import com.cocotalk.application.data.repository.UserRepo;
import com.cocotalk.application.utils.Constants;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;

public class SearchUserViewModelTest {
    @Rule
    public final InstantTaskExecutorRule rule = new InstantTaskExecutorRule();

    private MockedConstruction<AuthRepo> authRepos;
    private MockedConstruction<UserRepo> userRepos;
    private MockedConstruction<FriendRepo> friendRepos;
    private SearchUserViewModel viewModel;

    @Before
    public void setUp() {
        authRepos = mockConstruction(AuthRepo.class);
        userRepos = mockConstruction(UserRepo.class);
        friendRepos = mockConstruction(FriendRepo.class);
        viewModel = new SearchUserViewModel();
        when(authRepos.constructed().get(0).getCurrentUid()).thenReturn("me");
    }

    @After
    public void tearDown() {
        authRepos.close();
        userRepos.close();
        friendRepos.close();
    }

    private UserRepo users() {
        return userRepos.constructed().get(0);
    }

    private static User user(String uid, String name) {
        return new User(uid, "", name, null);
    }

    private List<String> resultIds() {
        List<String> ids = new ArrayList<>();
        for (SearchUserViewModel.SearchUserItem item : viewModel.getResults().getValue()) {
            ids.add(item.getUser().getUid());
        }
        return ids;
    }

    @Test
    public void emptyQuery_doesNotCallRepo() {
        viewModel.search("   ");
        assertTrue(viewModel.getResults().getValue().isEmpty());
        verify(users(), never()).searchUsers(any(), any());
    }

    @Test
    public void results_excludeSelfAndPutFriendsFirst() {
        ArgumentCaptor<FriendRepo.FriendsListCallback> relations =
                ArgumentCaptor.forClass(FriendRepo.FriendsListCallback.class);
        viewModel.startListeningRelations("me");
        verify(friendRepos.constructed().get(0)).listenFriendsAndRequests(eq("me"), relations.capture());
        relations.getValue().onResult(Collections.emptyList(), Collections.emptyList(),
                Collections.singletonList(new FriendRepo.FriendItem(
                        new FriendRequest("z", "me", Constants.FRIEND_STATUS_ACCEPTED, "Zed", 1), user("z", "Zoe"))));
        viewModel.search("a");
        ArgumentCaptor<UserRepo.UsersListCallback> found = ArgumentCaptor.forClass(UserRepo.UsersListCallback.class);
        verify(users()).searchUsers(eq("a"), found.capture());
        found.getValue().onResult(Arrays.asList(user("b", "Binh"), user("me", "Me"), user("a", "An"), user("z", "Zoe")));
        assertEquals(Arrays.asList("z", "a", "b"), resultIds());
        assertEquals("Zed", viewModel.getResults().getValue().get(0).getNickname());
    }

    @Test
    public void oldResponse_isIgnored() {
        viewModel.search("a");
        viewModel.search("ab");
        ArgumentCaptor<UserRepo.UsersListCallback> old = ArgumentCaptor.forClass(UserRepo.UsersListCallback.class);
        verify(users()).searchUsers(eq("a"), old.capture());
        old.getValue().onResult(Collections.singletonList(user("a", "An")));
        assertTrue(resultIds().isEmpty());
        assertEquals(true, viewModel.getIsLoading().getValue());
    }
}
