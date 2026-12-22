package com.cocotalk.application;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.cocotalk.application.data.repository.UserRepo;
import com.cocotalk.application.notification.FriendNotifier;
import com.cocotalk.application.notification.MessageNotifier;
import com.cocotalk.application.ui.settings.PinLockActivity;
import com.cocotalk.application.utils.AppLockHelper;
import com.cocotalk.application.utils.LocaleHelper;
import com.cocotalk.application.utils.ThemeHelper;
import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

public class CocoTalkApp extends Application {

    private int startedActivities = 0;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        ThemeHelper.applySavedTheme(this);
        FirebaseApp.initializeApp(this);
        registerActivityLifecycleCallbacks(new PresenceTracker());
        startMessageNotifications();
    }

    private void startMessageNotifications() {
        MessageNotifier.createChannel(this);
        FirebaseAuth.getInstance().addAuthStateListener(auth -> {
            FirebaseUser user = auth.getCurrentUser();
            MessageNotifier notifier = MessageNotifier.get(this);
            FriendNotifier friendNotifier = FriendNotifier.get(this);
            if (user != null) {
                notifier.start(user.getUid());
                friendNotifier.start(user.getUid());
                new UserRepo().refreshFcmToken(user.getUid());
            } else {
                notifier.stop();
                friendNotifier.stop();
            }
        });
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LocaleHelper.onAttach(base));
    }

    private class PresenceTracker implements ActivityLifecycleCallbacks {
        @Override
        public void onActivityStarted(@NonNull Activity activity) {
            if (startedActivities++ == 0) setOnline(true);
            if (AppLockHelper.shouldRequireUnlock(activity)) {
                PinLockActivity.startUnlock(activity);
            }
        }

        @Override
        public void onActivityStopped(@NonNull Activity activity) {
            startedActivities = Math.max(0, startedActivities - 1);
            if (startedActivities == 0 && !activity.isChangingConfigurations()) {
                setOnline(false);
                AppLockHelper.lockSession();
            }
        }

        @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) { }
        @Override public void onActivityResumed(@NonNull Activity a) { }
        @Override public void onActivityPaused(@NonNull Activity a) { }
        @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) { }
        @Override public void onActivityDestroyed(@NonNull Activity a) { }
    }

    private void setOnline(boolean online) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user != null) {
            new UserRepo().updateOnlineStatus(user.getUid(), online);
        }
    }

    private static CocoTalkApp instance;

    public static CocoTalkApp getInstance() {
        return instance;
    }
}
