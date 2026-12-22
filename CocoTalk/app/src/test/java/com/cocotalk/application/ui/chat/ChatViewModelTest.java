package com.cocotalk.application.ui.chat;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import com.cocotalk.application.data.model.Conversation;
import com.cocotalk.application.data.model.Message;
import com.cocotalk.application.data.repository.ChatRepo;
import com.cocotalk.application.data.repository.GroupRepo;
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

public class ChatViewModelTest {
    @Rule
    public final InstantTaskExecutorRule rule = new InstantTaskExecutorRule();

    private MockedConstruction<ChatRepo> chatRepos;
    private MockedConstruction<GroupRepo> groupRepos;
    private MockedConstruction<UserRepo> userRepos;
    private ChatViewModel viewModel;
    private ChatRepo repo;

    @Before
    public void setUp() {
        chatRepos = mockConstruction(ChatRepo.class);
        groupRepos = mockConstruction(GroupRepo.class);
        userRepos = mockConstruction(UserRepo.class);
        viewModel = new ChatViewModel();
        repo = chatRepos.constructed().get(0);
    }

    @After
    public void tearDown() {
        chatRepos.close();
        groupRepos.close();
        userRepos.close();
    }

    private void openDirect() {
        viewModel.init("a_b", Constants.CONVERSATION_TYPE_DIRECT, "a", "b", null);
    }

    private ChatRepo.MessagesCallback messagesCallback() {
        ArgumentCaptor<ChatRepo.MessagesCallback> captor = ArgumentCaptor.forClass(ChatRepo.MessagesCallback.class);
        verify(repo).listenMessages(eq("a_b"), captor.capture());
        return captor.getValue();
    }

    @Test
    public void init_listensOnlyOnce() {
        openDirect();
        openDirect();
        verify(repo, times(1)).listenMessages(eq("a_b"), any());
        assertFalse(viewModel.isGroup());
    }

    @Test
    public void messagesFromRepo_arePublished() {
        openDirect();
        List<Message> list = Collections.singletonList(new Message());
        messagesCallback().onResult(list);
        assertEquals(list, viewModel.getMessages().getValue());
    }

    @Test
    public void newDirectChat_permissionErrorShowsEmptyList() {
        openDirect();
        messagesCallback().onError("PERMISSION_DENIED: missing");
        assertTrue(viewModel.getMessages().getValue().isEmpty());
        assertNull(viewModel.getError().getValue());
    }

    @Test
    public void otherErrors_areShown() {
        openDirect();
        messagesCallback().onError("offline");
        assertEquals("offline", viewModel.getError().getValue());
    }

    @Test
    public void sendText_buildsMessageForBothMembers() {
        openDirect();
        viewModel.sendText("hello");
        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(repo).sendMessage(eq("a_b"), eq(Constants.CONVERSATION_TYPE_DIRECT), eq(Arrays.asList("a", "b")),
                eq("a"), captor.capture(), eq("hello"), any());
        assertEquals("hello", captor.getValue().getText());
        assertEquals("a", captor.getValue().getSenderId());
        assertEquals(Constants.MSG_TYPE_TEXT, captor.getValue().getType());
    }

    @Test
    public void sendSticker_keepsStickerId() {
        openDirect();
        viewModel.sendSticker("coco_love", "Sticker");
        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(repo).sendMessage(any(), any(), any(), any(), captor.capture(), eq("Sticker"), any());
        assertEquals("coco_love", captor.getValue().getStickerId());
    }

    @Test
    public void recallMessage_onlyForOwnMessage() {
        openDirect();
        viewModel.recallMessage(new Message("m1", "a_b", "b", "text", "x", 1), "recalled");
        verify(repo, never()).recallMessage(any(), any(), any(), any());
    }

    @Test
    public void recallMessage_updatesPreviewOnlyForLastMessage() {
        openDirect();
        Message first = new Message("m1", "a_b", "a", "text", "x", 1);
        Message last = new Message("m2", "a_b", "a", "text", "y", 2);
        messagesCallback().onResult(Arrays.asList(first, last));
        viewModel.recallMessage(first, "recalled");
        viewModel.recallMessage(last, "recalled");
        verify(repo).recallMessage(eq("a_b"), eq("m1"), isNull(), any());
        verify(repo).recallMessage(eq("a_b"), eq("m2"), eq("recalled"), any());
    }

    @Test
    public void typing_isSentOnceThenStopped() {
        openDirect();
        viewModel.onUserTyping();
        viewModel.onUserTyping();
        verify(repo, times(1)).setTyping("a_b", "a", true);
        viewModel.stopTyping();
        verify(repo).setTyping("a_b", "a", false);
    }

    @Test
    public void groupChat_reportsWhenUserIsRemoved() {
        viewModel.init("g1", Constants.CONVERSATION_TYPE_GROUP, "a", null, Arrays.asList("a", "b"));
        assertTrue(viewModel.isGroup());
        ArgumentCaptor<GroupRepo.GroupListener> captor = ArgumentCaptor.forClass(GroupRepo.GroupListener.class);
        verify(groupRepos.constructed().get(0)).listenGroup(eq("g1"), captor.capture());
        Conversation group = new Conversation();
        group.setMembers(Arrays.asList("b", "c"));
        captor.getValue().onGroup(group);
        assertEquals(true, viewModel.getRemovedFromGroup().getValue());
    }
}
