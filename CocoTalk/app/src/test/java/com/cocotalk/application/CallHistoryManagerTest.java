package com.cocotalk.application;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import android.os.SystemClock;
import com.cocotalk.application.data.model.Message;
import com.cocotalk.application.data.repository.ChatRepo;
import com.cocotalk.application.testutil.Fakes;
import com.cocotalk.application.utils.Constants;
import com.google.firebase.auth.FirebaseAuth;
import java.util.Arrays;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

public class CallHistoryManagerTest {
    private MockedStatic<FirebaseAuth> auth;
    private MockedStatic<SystemClock> clock;
    private MockedStatic<CocoTalkApp> app;
    private MockedConstruction<ChatRepo> repos;
    private FirebaseAuth firebaseAuth;

    @Before
    public void setUp() {
        firebaseAuth = mock(FirebaseAuth.class);
        when(firebaseAuth.getUid()).thenReturn("a");
        CocoTalkApp context = Fakes.context(CocoTalkApp.class);
        auth = mockStatic(FirebaseAuth.class);
        auth.when(FirebaseAuth::getInstance).thenReturn(firebaseAuth);
        clock = mockStatic(SystemClock.class);
        clock.when(SystemClock::elapsedRealtime).thenReturn(1_000L);
        app = mockStatic(CocoTalkApp.class);
        app.when(CocoTalkApp::getInstance).thenReturn(context);
        repos = mockConstruction(ChatRepo.class);
        CallHistoryManager.reset();
    }

    @After
    public void tearDown() {
        CallHistoryManager.reset();
        repos.close();
        app.close();
        clock.close();
        auth.close();
    }

    private Message saved() {
        assertEquals(1, repos.constructed().size());
        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(repos.constructed().get(0)).sendMessage(eq("a_b"), eq(Constants.CONVERSATION_TYPE_DIRECT),
                eq(Arrays.asList("a", "b")), eq("a"), captor.capture(), any(), any());
        return captor.getValue();
    }

    @Test
    public void answeredCall_savesDuration() {
        CallHistoryManager.startOutgoing("a", "b", Constants.CALL_TYPE_VIDEO);
        CallHistoryManager.accepted("call1");
        clock.when(SystemClock::elapsedRealtime).thenReturn(61_000L);
        CallHistoryManager.ended();
        Message m = saved();
        assertEquals(Constants.MSG_TYPE_CALL, m.getType());
        assertEquals(Constants.CALL_TYPE_VIDEO, m.getCallType());
        assertEquals(Constants.CALL_STATUS_ENDED, m.getCallStatus());
        assertEquals(60_000L, m.getCallDuration());
    }

    @Test
    public void declinedCall_hasNoDuration() {
        CallHistoryManager.startOutgoing("a", "b", Constants.CALL_TYPE_VOICE);
        CallHistoryManager.declined();
        Message m = saved();
        assertEquals(Constants.CALL_STATUS_DECLINED, m.getCallStatus());
        assertEquals(0L, m.getCallDuration());
    }

    @Test
    public void call_isSavedOnlyOnce() {
        CallHistoryManager.startOutgoing("a", "b", Constants.CALL_TYPE_VOICE);
        CallHistoryManager.missed();
        CallHistoryManager.cancelled();
        CallHistoryManager.busy();
        assertEquals(Constants.CALL_STATUS_MISSED, saved().getCallStatus());
    }

    @Test
    public void endedBeforeAnswer_isNotSaved() {
        CallHistoryManager.startOutgoing("a", "b", Constants.CALL_TYPE_VOICE);
        CallHistoryManager.ended();
        assertTrue(repos.constructed().isEmpty());
    }

    @Test
    public void callee_doesNotSaveHistory() {
        when(firebaseAuth.getUid()).thenReturn("b");
        CallHistoryManager.startOutgoing("a", "b", Constants.CALL_TYPE_VOICE);
        CallHistoryManager.missed();
        assertTrue(repos.constructed().isEmpty());
    }
}
