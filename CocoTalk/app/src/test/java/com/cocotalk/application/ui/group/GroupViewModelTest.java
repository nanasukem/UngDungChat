package com.cocotalk.application.ui.group;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import com.cocotalk.application.data.model.Conversation;
import com.cocotalk.application.data.model.FriendRequest;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.FriendRepo;
import com.cocotalk.application.data.repository.GroupRepo;
import com.cocotalk.application.data.repository.UserRepo;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;

public class GroupViewModelTest {
    @Rule
    public final InstantTaskExecutorRule rule = new InstantTaskExecutorRule();

    private MockedConstruction<FriendRepo> friendRepos;
    private MockedConstruction<GroupRepo> groupRepos;
    private MockedConstruction<UserRepo> userRepos;

    @Before
    public void setUp() {
        friendRepos = mockConstruction(FriendRepo.class);
        groupRepos = mockConstruction(GroupRepo.class);
        userRepos = mockConstruction(UserRepo.class);
    }

    @After
    public void tearDown() {
        friendRepos.close();
        groupRepos.close();
        userRepos.close();
    }

    private static FriendRepo.FriendItem friend(String uid, String nickname) {
        return new FriendRepo.FriendItem(new FriendRequest(uid, "me", "accepted", nickname, 1),
                new User(uid, "+84912345678", "Name " + uid, null));
    }

    private static Conversation group(List<String> members, List<String> admins) {
        Conversation c = new Conversation("g1", "group", members, "", 1);
        c.setAdmins(admins);
        return c;
    }

    private GroupRepo.GroupListener open(GroupInfoViewModel viewModel) {
        viewModel.start("g1", "me");
        ArgumentCaptor<GroupRepo.GroupListener> captor = ArgumentCaptor.forClass(GroupRepo.GroupListener.class);
        verify(groupRepos.constructed().get(0)).listenGroup(eq("g1"), captor.capture());
        return captor.getValue();
    }

    @Test
    public void addMembers_listExcludesCurrentMembers() {
        CreateGroupViewModel viewModel = new CreateGroupViewModel();
        viewModel.start("me", Arrays.asList("me", "a"));
        ArgumentCaptor<FriendRepo.FriendsListCallback> captor =
                ArgumentCaptor.forClass(FriendRepo.FriendsListCallback.class);
        verify(friendRepos.constructed().get(0)).listenFriendsAndRequests(eq("me"), captor.capture());
        captor.getValue().onResult(Collections.emptyList(), Collections.emptyList(),
                Arrays.asList(friend("a", ""), friend("b", "")));
        assertEquals(1, viewModel.getFriends().getValue().size());
        assertEquals("b", viewModel.getFriends().getValue().get(0).getUser().getUid());
        assertEquals(false, viewModel.getLoading().getValue());
    }

    @Test
    public void createGroup_returnsNewConversation() {
        CreateGroupViewModel viewModel = new CreateGroupViewModel();
        viewModel.start("me", null);
        viewModel.createGroup(mock(android.content.Context.class), "Lop", Arrays.asList("a", "b"), null);
        ArgumentCaptor<GroupRepo.CreateCallback> captor = ArgumentCaptor.forClass(GroupRepo.CreateCallback.class);
        verify(groupRepos.constructed().get(0)).createGroup(eq("me"), any(), eq("Lop"),
                eq(Arrays.asList("a", "b")), isNull(), captor.capture());
        captor.getValue().onSuccess("g1");
        assertEquals("g1", viewModel.getDone().getValue());
    }

    @Test
    public void groupInfo_detectsAdminRole() {
        GroupInfoViewModel viewModel = new GroupInfoViewModel();
        GroupRepo.GroupListener listener = open(viewModel);
        listener.onGroup(group(Arrays.asList("me", "a"), Collections.singletonList("me")));
        assertTrue(viewModel.isAdmin());
        assertTrue(viewModel.isSoleAdmin());
        assertEquals(2, viewModel.memberCount());
        listener.onGroup(group(Arrays.asList("me", "a"), Arrays.asList("me", "a")));
        assertFalse(viewModel.isSoleAdmin());
    }

    @Test
    public void groupInfo_closesWhenNotMember() {
        GroupInfoViewModel viewModel = new GroupInfoViewModel();
        open(viewModel).onGroup(group(Arrays.asList("a", "b"), Collections.singletonList("a")));
        assertEquals(true, viewModel.getNotMember().getValue());
        assertFalse(viewModel.isAdmin());
    }

    @Test
    public void displayName_prefersNicknameThenNameThenPhone() {
        assertEquals("Bi", SelectFriendAdapter.displayName(friend("b", " Bi ")));
        assertEquals("Name b", SelectFriendAdapter.displayName(friend("b", "")));
        assertEquals("0912 345 678", GroupMemberAdapter.displayName(new User("b", "+84912345678", " ", null)));
        assertEquals("", GroupMemberAdapter.displayName(null));
    }
}
