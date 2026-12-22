package com.cocotalk.application.utils;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import android.net.Uri;
import java.util.Locale;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;

public class MediaFileUtilsTest {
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

    @Test
    public void formatFileSize_selectsUnit() {
        assertEquals("512 B", MediaFileUtils.formatFileSize(512));
        assertEquals("1.5 KB", MediaFileUtils.formatFileSize(1536));
        assertEquals("2.0 MB", MediaFileUtils.formatFileSize(2L * 1024 * 1024));
        assertEquals("3.0 GB", MediaFileUtils.formatFileSize(3L * 1024 * 1024 * 1024));
    }

    @Test
    public void formatDuration_addsHoursOnlyWhenNeeded() {
        assertEquals("00:00", MediaFileUtils.formatDuration(-5));
        assertEquals("01:05", MediaFileUtils.formatDuration(65_000));
        assertEquals("01:01:01", MediaFileUtils.formatDuration(3_661_000));
    }

    @Test
    public void isValidUrl_acceptsOnlyHttpsWithHost() {
        Uri secure = mock(Uri.class);
        when(secure.getScheme()).thenReturn("https");
        when(secure.getHost()).thenReturn("res.cloudinary.com");
        Uri plain = mock(Uri.class);
        when(plain.getScheme()).thenReturn("http");
        when(plain.getHost()).thenReturn("res.cloudinary.com");
        try (MockedStatic<Uri> mocked = mockStatic(Uri.class)) {
            mocked.when(() -> Uri.parse("secure")).thenReturn(secure);
            mocked.when(() -> Uri.parse("plain")).thenReturn(plain);
            assertTrue(MediaFileUtils.isValidUrl("secure"));
            assertFalse(MediaFileUtils.isValidUrl("plain"));
        }
        assertFalse(MediaFileUtils.isValidUrl(null));
        assertFalse(MediaFileUtils.isValidUrl("  "));
    }
}
