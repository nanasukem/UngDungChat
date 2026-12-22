package com.cocotalk.application.ui.auth;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import android.app.Activity;
import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.data.repository.UserRepo;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.PhoneAuthCredential;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;

public class AuthViewModelTest {
    private static final String PHONE = "+84912345678";

    @Rule
    public final InstantTaskExecutorRule rule = new InstantTaskExecutorRule();

    private MockedConstruction<AuthRepo> authRepos;
    private MockedConstruction<UserRepo> userRepos;
    private AuthViewModel viewModel;
    private AuthRepo auth;
    private UserRepo users;
    private FirebaseUser firebaseUser;

    @Before
    public void setUp() {
        authRepos = mockConstruction(AuthRepo.class);
        userRepos = mockConstruction(UserRepo.class);
        viewModel = new AuthViewModel();
        auth = authRepos.constructed().get(0);
        users = userRepos.constructed().get(0);
        firebaseUser = mock(FirebaseUser.class);
        when(firebaseUser.getUid()).thenReturn("u1");
    }

    @After
    public void tearDown() {
        authRepos.close();
        userRepos.close();
    }

    private void phoneIndexed(boolean indexed) {
        doAnswer(i -> {
            ((UserRepo.PhoneExistsCallback) i.getArgument(1)).onResult(indexed);
            return null;
        }).when(users).isPhoneIndexed(eq(PHONE), any());
    }

    private void passwordExists(boolean exists) {
        doAnswer(i -> {
            ((AuthRepo.ExistsCallback) i.getArgument(1)).onResult(exists);
            return null;
        }).when(auth).checkPhonePasswordExists(eq(PHONE), any());
    }

    private void profile(User user) {
        doAnswer(i -> {
            ((UserRepo.UserCallback) i.getArgument(2)).onResult(user);
            return null;
        }).when(users).getOrMigrateUserForAuth(eq("u1"), any(), any());
    }

    private void login(boolean success) {
        doAnswer(i -> {
            AuthRepo.AuthCallback callback = i.getArgument(2);
            if (success) callback.onSuccess(firebaseUser);
            else callback.onError("wrong");
            return null;
        }).when(auth).signInWithPhonePassword(eq(PHONE), anyString(), any());
        viewModel.loginWithPassword(PHONE, "secret1");
    }

    private void verifyOtp(String flow) {
        doAnswer(i -> {
            ((AuthRepo.AuthCallback) i.getArgument(1)).onSuccess(firebaseUser);
            return null;
        }).when(auth).signInWithCredential(any(), any());
        viewModel.signInWithPhoneCredential(mock(PhoneAuthCredential.class), flow, PHONE);
    }

    @Test
    public void login_successWithProfile() {
        profile(new User("u1", PHONE, "An", null));
        login(true);
        assertEquals(true, viewModel.getHasExistingProfile().getValue());
        assertEquals(false, viewModel.getIsLoading().getValue());
        verify(users).updateOnlineStatus("u1", true);
    }

    @Test
    public void login_successWithoutProfile() {
        profile(null);
        login(true);
        assertEquals(false, viewModel.getHasExistingProfile().getValue());
        verify(users, never()).updateOnlineStatus(any(), anyBoolean());
    }

    @Test
    public void login_wrongPasswordForKnownPhone() {
        phoneIndexed(true);
        login(false);
        assertEquals(true, viewModel.getLoginPasswordFailed().getValue());
        assertEquals(false, viewModel.getPhoneNotRegistered().getValue());
    }

    @Test
    public void login_unknownPhone() {
        phoneIndexed(false);
        passwordExists(false);
        login(false);
        assertEquals(true, viewModel.getPhoneNotRegistered().getValue());
        assertEquals(false, viewModel.getLoginPasswordFailed().getValue());
    }

    @Test
    public void register_existingPhoneDoesNotSendOtp() {
        phoneIndexed(true);
        viewModel.sendOtpForRegister(PHONE, mock(Activity.class));
        assertEquals(true, viewModel.getPhoneAlreadyRegistered().getValue());
        verify(auth, never()).sendOtp(any(), any(), any(), any());
    }

    @Test
    public void register_newPhoneSendsOtp() {
        phoneIndexed(false);
        passwordExists(false);
        Activity activity = mock(Activity.class);
        viewModel.sendOtpForRegister(PHONE, activity);
        verify(auth).sendOtp(eq(PHONE), eq(activity), any(), isNull());
    }

    @Test
    public void forgotPassword_unknownPhoneDoesNotSendOtp() {
        phoneIndexed(false);
        passwordExists(false);
        viewModel.sendOtpForForgotPassword(PHONE, mock(Activity.class));
        assertEquals(true, viewModel.getPhoneNotRegistered().getValue());
        verify(auth, never()).sendOtp(any(), any(), any(), any());
    }

    @Test
    public void otpRegister_existingAccountIsSignedOut() {
        profile(new User("u1", PHONE, "An", null));
        verifyOtp(OtpActivity.FLOW_REGISTER);
        verify(auth).signOut();
        assertEquals(true, viewModel.getPhoneAlreadyRegistered().getValue());
        assertNull(viewModel.getOtpVerifiedUser().getValue());
    }

    @Test
    public void otpRegister_newAccountContinues() {
        profile(null);
        verifyOtp(OtpActivity.FLOW_REGISTER);
        assertSame(firebaseUser, viewModel.getOtpVerifiedUser().getValue());
        verify(auth, never()).signOut();
    }

    @Test
    public void resetPassword_rejectsOldPassword() {
        when(auth.currentUserHasPasswordProvider()).thenReturn(true);
        doAnswer(i -> {
            ((AuthRepo.CompleteCallback) i.getArgument(2)).onSuccess();
            return null;
        }).when(auth).reauthenticateWithPhonePassword(any(), any(), any());
        viewModel.resetPasswordAfterOtp(PHONE, "same");
        assertEquals(true, viewModel.getPasswordSameAsOld().getValue());
        verify(auth, never()).setOrUpdatePassword(any(), any(), any());
    }

    @Test
    public void createProfile_trimsName() {
        when(auth.getCurrentUser()).thenReturn(firebaseUser);
        viewModel.createOrUpdateProfile("  Minh Thy ", "vi");
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(users).saveUserProfile(captor.capture(), any());
        assertEquals("Minh Thy", captor.getValue().getDisplayName());
        assertEquals("vi", captor.getValue().getLanguage());
    }
}
