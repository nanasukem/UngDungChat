package com.cocotalk.application.utils;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Calendar;

public final class MuteHelper {

    private static final String PREFS = "cocotalk_mute";

    public static final long FOREVER = Long.MAX_VALUE;

    public static final int OPTION_1_HOUR = 0;
    public static final int OPTION_4_HOURS = 1;
    public static final int OPTION_UNTIL_8AM = 2;
    public static final int OPTION_FOREVER = 3;

    private MuteHelper() { }

    private static SharedPreferences prefs(@NonNull Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static long getMutedUntil(@Nullable Context context, @Nullable String conversationId) {
        if (context == null || conversationId == null) return 0L;
        long until = prefs(context).getLong(conversationId, 0L);
        if (until != 0L && until != FOREVER && until <= System.currentTimeMillis()) {
            prefs(context).edit().remove(conversationId).apply();
            return 0L;
        }
        return until;
    }

    public static boolean isMuted(@Nullable Context context, @Nullable String conversationId) {
        return getMutedUntil(context, conversationId) != 0L;
    }

    public static void mute(@NonNull Context context, @NonNull String conversationId, int option) {
        prefs(context).edit().putLong(conversationId, untilFor(option)).apply();
    }

    public static void unmute(@NonNull Context context, @NonNull String conversationId) {
        prefs(context).edit().remove(conversationId).apply();
    }

    private static long untilFor(int option) {
        long now = System.currentTimeMillis();
        switch (option) {
            case OPTION_1_HOUR:
                return now + 60L * 60L * 1000L;
            case OPTION_4_HOURS:
                return now + 4L * 60L * 60L * 1000L;
            case OPTION_UNTIL_8AM: {
                Calendar c = Calendar.getInstance();
                c.set(Calendar.HOUR_OF_DAY, 8);
                c.set(Calendar.MINUTE, 0);
                c.set(Calendar.SECOND, 0);
                c.set(Calendar.MILLISECOND, 0);
                if (c.getTimeInMillis() <= now) c.add(Calendar.DAY_OF_MONTH, 1);
                return c.getTimeInMillis();
            }
            default:
                return FOREVER;
        }
    }
}
