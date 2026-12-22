package com.cocotalk.application.data.repository;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.cocotalk.application.testutil.Fakes;
import com.google.android.gms.tasks.Task;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.UserInfo;
import java.util.Collections;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;

public class AuthRepoTest {
    private MockedStatic<FirebaseAuth> mocked;
    private FirebaseAuth auth;
    private AuthRepo repo;

    @Before
    public void setUp() {
        auth = mock(FirebaseAuth.class);
        mocked = mockStatic(FirebaseAuth.class);
        mocked.when(FirebaseAuth::getInstance).thenReturn(auth);
        repo = new AuthRepo();
    }

    @After
    public void tearDown() {
        mocked.close();
    }

    private FirebaseUser signedInWith(String providerId) {
        UserInfo info = mock(UserInfo.class);
        when(info.getProviderId()).thenReturn(providerId);
        FirebaseUser user = mock(FirebaseUser.class);
        doReturn(Collections.singletonList(info)).when(user).getProviderData();
        when(auth.getCurrentUser()).thenReturn(user);
        return user;
    }

    @Test
    public void phoneToSyntheticEmail_keepsDigitsOnly() {
        assertEquals("84912345678@cocotalk.app", AuthRepo.phoneToSyntheticEmail("+84912345678"));
    }

    @Test
    public void currentUserHasPasswordProvider_checksProviders() {
        assertFalse(repo.currentUserHasPasswordProvider());
        signedInWith("phone");
        assertFalse(repo.currentUserHasPasswordProvider());
        signedInWith("password");
        assertTrue(repo.currentUserHasPasswordProvider());
    }

    @Test
    public void signIn_usesSyntheticEmailAndReturnsUser() {
        FirebaseUser user = mock(FirebaseUser.class);
        AuthResult result = mock(AuthResult.class);
        when(result.getUser()).thenReturn(user);
        Task<AuthResult> task = Fakes.success(result);
        when(auth.signInWithEmailAndPassword("84912345678@cocotalk.app", "secret1")).thenReturn(task);
        AuthRepo.AuthCallback callback = mock(AuthRepo.AuthCallback.class);
        repo.signInWithPhonePassword("+84912345678", "secret1", callback);
        verify(callback).onSuccess(user);
    }

    @Test
    public void signIn_returnsErrorMessage() {
        Task<AuthResult> task = Fakes.failure(new Exception("wrong"));
        when(auth.signInWithEmailAndPassword(anyString(), anyString())).thenReturn(task);
        AuthRepo.AuthCallback callback = mock(AuthRepo.AuthCallback.class);
        repo.signInWithPhonePassword("+84912345678", "bad", callback);
        verify(callback).onError("wrong");
    }

    @Test
    public void setOrUpdatePassword_requiresSignedInUser() {
        AuthRepo.CompleteCallback callback = mock(AuthRepo.CompleteCallback.class);
        repo.setOrUpdatePassword("+84912345678", "secret1", callback);
        verify(callback).onError(anyString());
    }

    @Test
    public void setOrUpdatePassword_updatesExistingPassword() {
        FirebaseUser user = signedInWith("password");
        Task<Void> done = Fakes.success(null);
        when(user.updatePassword("secret2")).thenReturn(done);
        AuthRepo.CompleteCallback callback = mock(AuthRepo.CompleteCallback.class);
        repo.setOrUpdatePassword("+84912345678", "secret2", callback);
        verify(callback).onSuccess();
    }
}
