package com.cocotalk.application.utils;

import android.content.Context;

import com.cocotalk.application.R;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

public final class TimeUtils {
    private TimeUtils() {}

    public static String formatConversationTime(Context context, long millis) {
        if (millis <= 0) return "";
        Calendar now = Calendar.getInstance();
        Calendar t = Calendar.getInstance();
        t.setTimeInMillis(millis);

        if (isSameDay(now, t)) {
            return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(millis));
        }
        Calendar yesterday = (Calendar) now.clone();
        yesterday.add(Calendar.DAY_OF_YEAR, -1);
        if (isSameDay(yesterday, t)) {
            return context.getString(R.string.time_yesterday);
        }
        String pattern = now.get(Calendar.YEAR) == t.get(Calendar.YEAR) ? "dd/MM" : "dd/MM/yy";
        return new SimpleDateFormat(pattern, Locale.getDefault()).format(new Date(millis));
    }

    public static String formatMessageTime(long millis) {
        if (millis <= 0) return "";
        return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(millis));
    }

    public static String formatHeaderTime(Context context, long millis) {
        if (millis <= 0) return "";
        Calendar now = Calendar.getInstance();
        Calendar t = Calendar.getInstance();
        t.setTimeInMillis(millis);
        String hm = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(millis));
        if (isSameDay(now, t)) return hm;
        Calendar yesterday = (Calendar) now.clone();
        yesterday.add(Calendar.DAY_OF_YEAR, -1);
        if (isSameDay(yesterday, t)) return context.getString(R.string.time_yesterday) + " " + hm;
        if (now.getTimeInMillis() - millis < 7L * 24 * 60 * 60 * 1000) {
            return new SimpleDateFormat("EEE", Locale.getDefault()).format(new Date(millis)) + " " + hm;
        }
        return new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(new Date(millis)) + " " + hm;
    }

    private static boolean isSameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }
}
