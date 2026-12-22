package com.cocotalk.application.utils;

import static org.junit.Assert.*;

import android.content.Context;
import com.cocotalk.application.R;
import com.cocotalk.application.testutil.Fakes;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class TimeUtilsTest {
    private final Context context = Fakes.context();
    private Locale previous;

    @Before
    public void setUp() {
        previous = Locale.getDefault();
        Locale.setDefault(Locale.US);
    }

    @After
    public void tearDown() {
        Locale.setDefault(previous);
    }

    private static long daysAgo(int days) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_YEAR, -days);
        return c.getTimeInMillis();
    }

    private static String pattern(String pattern, long millis) {
        return new SimpleDateFormat(pattern, Locale.US).format(new Date(millis));
    }

    @Test
    public void invalidTime_returnsEmpty() {
        assertEquals("", TimeUtils.formatMessageTime(0));
        assertEquals("", TimeUtils.formatConversationTime(context, -1));
        assertEquals("", TimeUtils.formatHeaderTime(context, 0));
    }

    @Test
    public void formatMessageTime_usesHourAndMinute() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 9);
        c.set(Calendar.MINUTE, 5);
        assertEquals("09:05", TimeUtils.formatMessageTime(c.getTimeInMillis()));
    }

    @Test
    public void formatConversationTime_todayShowsHour() {
        long now = System.currentTimeMillis();
        assertEquals(pattern("HH:mm", now), TimeUtils.formatConversationTime(context, now));
    }

    @Test
    public void formatConversationTime_yesterdayShowsLabel() {
        assertEquals(Fakes.text(R.string.time_yesterday),
                TimeUtils.formatConversationTime(context, daysAgo(1)));
    }

    @Test
    public void formatConversationTime_otherYearShowsYear() {
        long old = daysAgo(800);
        assertEquals(pattern("dd/MM/yy", old), TimeUtils.formatConversationTime(context, old));
    }

    @Test
    public void formatHeaderTime_yesterdayAddsHour() {
        long yesterday = daysAgo(1);
        assertEquals(Fakes.text(R.string.time_yesterday) + " " + pattern("HH:mm", yesterday),
                TimeUtils.formatHeaderTime(context, yesterday));
    }

    @Test
    public void formatHeaderTime_withinWeekShowsWeekday() {
        long time = daysAgo(3);
        assertEquals(pattern("EEE HH:mm", time), TimeUtils.formatHeaderTime(context, time));
    }

    @Test
    public void formatHeaderTime_olderShowsFullDate() {
        long time = daysAgo(30);
        assertEquals(pattern("dd/MM/yyyy HH:mm", time), TimeUtils.formatHeaderTime(context, time));
    }
}
