package com.cocotalk.application.utils;

import static org.junit.Assert.*;

import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

public class StickerAndAvatarTest {
    @Test
    public void stickerCatalog_hasTwelveDistinctDrawables() {
        Set<Integer> drawables = new HashSet<>();
        for (String id : StickerCatalog.ids()) {
            assertNotEquals(0, StickerCatalog.drawableFor(id));
            drawables.add(StickerCatalog.drawableFor(id));
        }
        assertEquals(12, StickerCatalog.ids().size());
        assertEquals(12, drawables.size());
    }

    @Test
    public void stickerCatalog_returnsZeroForUnknownId() {
        assertEquals(0, StickerCatalog.drawableFor("unknown"));
        assertEquals(0, StickerCatalog.drawableFor(null));
    }

    @Test(expected = UnsupportedOperationException.class)
    public void stickerCatalog_idsAreReadOnly() {
        StickerCatalog.ids().add("new");
    }

    @Test
    public void initialOf_usesLastWord() {
        assertEquals("T", AvatarUtils.initialOf("Phan Minh thy"));
        assertEquals("?", AvatarUtils.initialOf("  "));
        assertEquals("?", AvatarUtils.initialOf(null));
    }
}
