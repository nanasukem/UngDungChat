package com.cocotalk.application.utils;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import com.cocotalk.application.testutil.FakePreferences;
import java.util.Locale;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;

public class LocaleHelperTest {
    private final FakePreferences preferences = new FakePreferences();
    private Locale previous;
    private Context context;

    @Before
    public void setUp() {
        previous = Locale.getDefault();
        Resources resources = mock(Resources.class);
        when(resources.getConfiguration()).thenReturn(new Configuration());
        context = mock(Context.class);
        when(context.getApplicationContext()).thenReturn(context);
        when(context.getResources()).thenReturn(resources);
        when(context.getSharedPreferences(anyString(), anyInt())).thenReturn(preferences);
    }

    @After
    public void tearDown() {
        Locale.setDefault(previous);
    }

    @Test
    public void languageFollowsSystemByDefault() {
        assertEquals(LocaleHelper.LANG_SYSTEM, LocaleHelper.getLanguage(context));
    }

    @Test
    public void changeLanguage_savesChoiceAndUpdatesLocale() {
        LocaleHelper.changeLanguage(context, LocaleHelper.LANG_VI);
        assertEquals("vi", LocaleHelper.getLanguage(context));
        assertEquals("vi", LocaleHelper.getResolvedLanguage(context));
        assertEquals("vi", Locale.getDefault().getLanguage());
        LocaleHelper.changeLanguage(context, LocaleHelper.LANG_EN);
        assertEquals("en", LocaleHelper.getResolvedLanguage(context));
        assertEquals("en", Locale.getDefault().getLanguage());
    }

    @Test
    public void systemLanguage_isVietnameseOrFallsBackToEnglish() {
        Resources system = mock(Resources.class, RETURNS_DEEP_STUBS);
        when(system.getConfiguration().getLocales().get(0))
                .thenReturn(new Locale("vi"), Locale.FRANCE);
        try (MockedStatic<Resources> mocked = mockStatic(Resources.class)) {
            mocked.when(Resources::getSystem).thenReturn(system);
            assertEquals("vi", LocaleHelper.getResolvedLanguage(context));
            assertEquals("en", LocaleHelper.getResolvedLanguage(context));
        }
    }
}
