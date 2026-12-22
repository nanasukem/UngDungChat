package com.cocotalk.application.utils;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import android.content.Context;
import androidx.appcompat.app.AppCompatDelegate;
import com.cocotalk.application.testutil.Fakes;
import org.junit.Test;
import org.mockito.MockedStatic;

public class ThemeHelperTest {
    private final Context context = Fakes.context();

    @Test
    public void themeFollowsSystemByDefault() {
        assertEquals(ThemeHelper.THEME_SYSTEM, ThemeHelper.getTheme(context));
    }

    @Test
    public void setTheme_savesAndAppliesMode() {
        try (MockedStatic<AppCompatDelegate> mocked = mockStatic(AppCompatDelegate.class)) {
            ThemeHelper.setTheme(context, ThemeHelper.THEME_DARK);
            assertEquals(ThemeHelper.THEME_DARK, ThemeHelper.getTheme(context));
            mocked.verify(() -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES));
            ThemeHelper.setTheme(context, ThemeHelper.THEME_LIGHT);
            mocked.verify(() -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO));
        }
    }
}
