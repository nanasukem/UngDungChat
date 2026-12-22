package com.cocotalk.application.ui.contacts;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import com.cocotalk.application.data.model.FriendRequest;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.data.repository.FriendRepo;
import com.cocotalk.application.data.repository.UserRepo;
import com.cocotalk.application.ui.contacts.AddFriendViewModel.RelationState;
import com.cocotalk.application.utils.Constants;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.MockedConstruction;

public class AddFriendViewModelTest {
    @Rule
    public final InstantTaskExecutorRule rule = new InstantTaskExecutorRule();

    private MockedConstruction<AuthRepo> authRepos;
    private MockedConstruction<UserRepo> userRepos;
    private MockedConstruction<FriendRepo> friendRepos;
    private AddFriendViewModel viewModel;
    private FriendRepo friends;

    @Before
    public void setUp() {
        authRepos = mockConstruction(AuthRepo.class);
        userRepos = mockConstruction(UserRepo.class);
        friendRepos = mockConstruction(FriendRepo.class);
        viewModel = new AddFriendViewModel();
        when(authRepos.constructed().get(0).getCurrentUid()).thenReturn("me");
        friends = friendRepos.constructed().get(0);
    }

    @After
    public void tearDown() {
        authRepos.close();
        userRepos.close();
        friendRepos.close();
    }

    private RelationState search(User found, FriendRequest relation) {
        doAnswer(i -> {
            ((UserRepo.UserCallback) i.getArgument(1)).onResult(found);
            return null;
        }).when(userRepos.constructed().get(0)).findUserByPhone(anyString(), any());
        doAnswer(i -> {
            ((FriendRepo.FriendRelationCallback) i.getArgument(2)).onResult(relation);
            return null;
        }).when(friends).getFriendRelation(eq("me"), any(), any());
        viewModel.searchByPhone("0912345678");
        assertEquals(false, viewModel.getIsLoading().getValue());
        return viewModel.getRelationState().getValue();
    }

    private static FriendRequest relation(String sender, String status) {
        return new FriendRequest("other", sender, status, "", 1);
    }

    @Test
    public void search_unknownPhone() {
        search(null, null);
        assertEquals(true, viewModel.getUserNotFound().getValue());
        assertNull(viewModel.getFoundUser().getValue());
    }

    @Test
    public void search_ownPhone() {
        assertEquals(RelationState.SELF, search(new User("me", "", "Me", null), null));
    }

    @Test
    public void search_mapsRelationState() {
        User other = new User("other", "", "Binh", null);
        assertEquals(RelationState.NONE, search(other, null));
        assertEquals(RelationState.PENDING_SENT, search(other, relation("me", Constants.FRIEND_STATUS_PENDING)));
        assertEquals(RelationState.PENDING_RECEIVED, search(other, relation("other", Constants.FRIEND_STATUS_PENDING)));
        assertEquals(RelationState.ACCEPTED, search(other, relation("me", Constants.FRIEND_STATUS_ACCEPTED)));
        assertEquals(RelationState.BLOCKED, search(other, relation("me", Constants.FRIEND_STATUS_BLOCKED)));
    }

    @Test
    public void primaryAction_sendsThenCancelsRequest() {
        doAnswer(i -> {
            ((FriendRepo.CompleteCallback) i.getArgument(2)).onSuccess();
            return null;
        }).when(friends).sendFriendRequest(any(), any(), any());
        doAnswer(i -> {
            ((FriendRepo.CompleteCallback) i.getArgument(2)).onSuccess();
            return null;
        }).when(friends).declineOrCancelFriendRequest(any(), any(), any());
        search(new User("other", "", "Binh", null), null);
        viewModel.onPrimaryActionClicked(1, 2, 3);
        assertEquals(RelationState.PENDING_SENT, viewModel.getRelationState().getValue());
        assertEquals(Integer.valueOf(1), viewModel.getStatusToastResId().getValue());
        viewModel.onPrimaryActionClicked(1, 2, 3);
        assertEquals(RelationState.NONE, viewModel.getRelationState().getValue());
        assertEquals(Integer.valueOf(2), viewModel.getStatusToastResId().getValue());
    }
}
