package com.cocotalk.application.ui.conversations;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import com.cocotalk.application.data.model.Conversation;
import com.cocotalk.application.data.model.ConversationLabel;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.ChatRepo;
import com.cocotalk.application.data.repository.LabelRepo;
import com.cocotalk.application.data.repository.UserRepo;
import com.cocotalk.application.utils.Constants;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;

public class ConversationsViewModelTest {
    @Rule
    public final InstantTaskExecutorRule rule = new InstantTaskExecutorRule();

    private MockedConstruction<ChatRepo> chatRepos;
    private MockedConstruction<UserRepo> userRepos;
    private MockedConstruction<LabelRepo> labelRepos;
    private ConversationsViewModel viewModel;

    @Before
    public void setUp() {
        chatRepos = mockConstruction(ChatRepo.class);
        userRepos = mockConstruction(UserRepo.class);
        labelRepos = mockConstruction(LabelRepo.class);
        viewModel = new ConversationsViewModel();
    }

    @After
    public void tearDown() {
        chatRepos.close();
        userRepos.close();
        labelRepos.close();
    }

    @Test
    public void otherMember_skipsCurrentUser() {
        Conversation c = new Conversation("c1", "direct", Arrays.asList("me", "other"), "", 1);
        assertEquals("other", ConversationsViewModel.otherMember(c, "me"));
        c.setMembers(Collections.singletonList("me"));
        assertNull(ConversationsViewModel.otherMember(c, "me"));
        c.setMembers(null);
        assertNull(ConversationsViewModel.otherMember(c, "me"));
    }

    @Test
    public void conversations_loadEachUserOnce() {
        viewModel.start("me");
        ArgumentCaptor<ChatRepo.ConversationsCallback> captor =
                ArgumentCaptor.forClass(ChatRepo.ConversationsCallback.class);
        verify(chatRepos.constructed().get(0)).listenConversations(eq("me"), captor.capture());
        List<Conversation> list = Collections.singletonList(
                new Conversation("c1", Constants.CONVERSATION_TYPE_DIRECT, Arrays.asList("me", "other"), "hi", 1));
        captor.getValue().onResult(list);
        captor.getValue().onResult(list);
        ArgumentCaptor<UserRepo.UserCallback> user = ArgumentCaptor.forClass(UserRepo.UserCallback.class);
        verify(userRepos.constructed().get(0), times(1)).getUserByUid(eq("other"), user.capture());
        user.getValue().onResult(new User("other", "", "Binh", null));
        assertEquals(list, viewModel.getConversations().getValue());
        assertEquals("Binh", viewModel.getUsers().getValue().get("other").getDisplayName());
    }

    @Test
    public void deletedLabel_isRemovedFromFilter() {
        viewModel.getFilterLabelIds().addAll(Arrays.asList("l1", "l2"));
        viewModel.start("me");
        ArgumentCaptor<LabelRepo.LabelsCallback> captor = ArgumentCaptor.forClass(LabelRepo.LabelsCallback.class);
        verify(labelRepos.constructed().get(0)).listenLabels(eq("me"), captor.capture());
        ConversationLabel label = new ConversationLabel("Work", "#2196F3", 1);
        label.setId("l1");
        captor.getValue().onResult(Collections.singletonList(label));
        assertEquals(Collections.singleton("l1"), viewModel.getFilterLabelIds());
    }

    @Test
    public void clearFilters_resetsEverything() {
        viewModel.setFilterUnreadOnly(true);
        viewModel.setFilterStrangers(true);
        viewModel.setFilterGroupsOnly(true);
        viewModel.getFilterLabelIds().add("l1");
        viewModel.clearFilters();
        assertFalse(viewModel.isFilterUnreadOnly());
        assertFalse(viewModel.isFilterStrangers());
        assertFalse(viewModel.isFilterGroupsOnly());
        assertTrue(viewModel.getFilterLabelIds().isEmpty());
    }
}
