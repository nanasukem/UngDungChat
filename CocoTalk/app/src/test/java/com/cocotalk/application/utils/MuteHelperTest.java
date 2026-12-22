package com.cocotalk.application.utils;

import static org.junit.Assert.*;

import android.content.Context;
import com.cocotalk.application.testutil.Fakes;
import java.util.Calendar;
import org.junit.Before;
import org.junit.Test;

public class MuteHelperTest {
    private static final long HOUR = 60L * 60L * 1000L;
    private Context context;

    @Before
    public void setUp() {
        context = Fakes.context();
    }

    @Test
    public void conversationIsNotMutedByDefault() {
        assertFalse(MuteHelper.isMuted(context, "c1"));
        assertFalse(MuteHelper.isMuted(null, "c1"));
        assertFalse(MuteHelper.isMuted(context, null));
    }

    @Test
    public void mute_oneAndFourHours() {
        long before = System.currentTimeMillis();
        MuteHelper.mute(context, "c1", MuteHelper.OPTION_1_HOUR);
        MuteHelper.mute(context, "c2", MuteHelper.OPTION_4_HOURS);
        long after = System.currentTimeMillis();
        long one = MuteHelper.getMutedUntil(context, "c1");
        long four = MuteHelper.getMutedUntil(context, "c2");
        assertTrue(one >= before + HOUR && one <= after + HOUR);
        assertTrue(four >= before + 4 * HOUR && four <= after + 4 * HOUR);
    }

    @Test
    public void mute_untilEightIsNextEightOClock() {
        MuteHelper.mute(context, "c1", MuteHelper.OPTION_UNTIL_8AM);
        long until = MuteHelper.getMutedUntil(context, "c1");
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(until);
        assertEquals(8, c.get(Calendar.HOUR_OF_DAY));
        assertEquals(0, c.get(Calendar.MINUTE));
        assertTrue(until > System.currentTimeMillis());
        assertTrue(until - System.currentTimeMillis() <= 25 * HOUR);
    }

    @Test
    public void mute_foreverAndUnmute() {
        MuteHelper.mute(context, "c1", MuteHelper.OPTION_FOREVER);
        assertEquals(MuteHelper.FOREVER, MuteHelper.getMutedUntil(context, "c1"));
        MuteHelper.unmute(context, "c1");
        assertFalse(MuteHelper.isMuted(context, "c1"));
    }

    @Test
    public void expiredMute_isRemoved() {
        context.getSharedPreferences("cocotalk_mute", Context.MODE_PRIVATE)
                .edit().putLong("c1", System.currentTimeMillis() - 1).apply();
        assertFalse(MuteHelper.isMuted(context, "c1"));
        assertFalse(context.getSharedPreferences("cocotalk_mute", Context.MODE_PRIVATE).contains("c1"));
    }
}
