package com.cocotalk.application.utils;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import android.app.Activity;
import android.content.Context;
import com.cocotalk.application.testutil.Fakes;
import com.cocotalk.application.ui.settings.PinLockActivity;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;

public class AppLockHelperTest {
    private Context context;

    @Before
    public void setUp() {
        context = Fakes.context();
        AppLockHelper.lockSession();
    }

    @Test
    public void pinIsDisabledByDefault() {
        assertFalse(AppLockHelper.isPinEnabled(context));
        assertFalse(AppLockHelper.verifyPin(context, "1234"));
    }

    @Test
    public void savePin_acceptsOnlyTheSamePin() {
        AppLockHelper.savePin(context, "1234");
        assertTrue(AppLockHelper.isPinEnabled(context));
        assertTrue(AppLockHelper.verifyPin(context, "1234"));
        assertFalse(AppLockHelper.verifyPin(context, "4321"));
    }

    @Test
    public void savePin_storesHashInsteadOfPin() {
        AppLockHelper.savePin(context, "1234");
        String hash = context.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE)
                .getString("pin_lock_hash", "");
        assertTrue(hash.matches("[0-9a-f]{64}"));
        assertFalse(hash.contains("1234"));
    }

    @Test
    public void disablePin_removesLock() {
        AppLockHelper.savePin(context, "1234");
        AppLockHelper.disablePin(context);
        assertFalse(AppLockHelper.isPinEnabled(context));
        assertFalse(AppLockHelper.verifyPin(context, "1234"));
    }

    @Test
    public void shouldRequireUnlock_onlyWhenLockedAndSignedIn() {
        Activity activity = Fakes.context(Activity.class);
        AppLockHelper.savePin(activity, "1234");
        FirebaseAuth auth = mock(FirebaseAuth.class);
        try (MockedStatic<FirebaseAuth> mocked = mockStatic(FirebaseAuth.class)) {
            mocked.when(FirebaseAuth::getInstance).thenReturn(auth);
            assertFalse(AppLockHelper.shouldRequireUnlock(activity));
            AppLockHelper.lockSession();
            assertFalse(AppLockHelper.shouldRequireUnlock(activity));
            FirebaseUser user = mock(FirebaseUser.class);
            when(auth.getCurrentUser()).thenReturn(user);
            assertTrue(AppLockHelper.shouldRequireUnlock(activity));
            AppLockHelper.markUnlocked();
            assertFalse(AppLockHelper.shouldRequireUnlock(activity));
        }
    }

    @Test
    public void shouldRequireUnlock_skipsPinScreen() {
        PinLockActivity activity = Fakes.context(PinLockActivity.class);
        AppLockHelper.savePin(activity, "1234");
        AppLockHelper.lockSession();
        FirebaseAuth auth = mock(FirebaseAuth.class);
        FirebaseUser user = mock(FirebaseUser.class);
        when(auth.getCurrentUser()).thenReturn(user);
        try (MockedStatic<FirebaseAuth> mocked = mockStatic(FirebaseAuth.class)) {
            mocked.when(FirebaseAuth::getInstance).thenReturn(auth);
            assertFalse(AppLockHelper.shouldRequireUnlock(activity));
        }
    }
}
