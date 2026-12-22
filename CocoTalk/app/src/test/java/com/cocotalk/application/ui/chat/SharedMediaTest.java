package com.cocotalk.application.ui.chat;

import static org.junit.Assert.*;

import com.cocotalk.application.data.model.Attachment;
import com.cocotalk.application.data.model.Message;
import java.util.Arrays;
import org.junit.Test;

public class SharedMediaTest {
    private static Message media(String id, String type, String url, long time) {
        Message m = new Message(id, "c1", "u1", type, "", time);
        m.getAttachments().add(new Attachment(url, id, "", 1));
        return m;
    }

    @Test
    public void from_groupsByTypeWithNewestFirst() {
        SharedMedia result = SharedMedia.from(Arrays.asList(
                media("m1", "image", "https://x/1.jpg", 1),
                media("m2", "video", "https://x/2.mp4", 2),
                media("m3", "file", "https://x/3.pdf", 3)), 0);
        assertEquals(2, result.media.size());
        assertEquals("m2", result.media.get(0).message.getMessageId());
        assertTrue(result.media.get(0).video);
        assertFalse(result.media.get(1).video);
        assertEquals(1, result.files.size());
        assertTrue(result.links.isEmpty());
    }

    @Test
    public void from_skipsRecalledDeletedAndEmptyUrl() {
        Message recalled = media("m2", "image", "https://x/2.jpg", 20);
        recalled.setRecalled(true);
        SharedMedia result = SharedMedia.from(Arrays.asList(
                media("m1", "image", "https://x/1.jpg", 5), recalled,
                media("m3", "image", "", 30),
                media("m4", "image", "https://x/4.jpg", 40)), 10);
        assertEquals(1, result.media.size());
        assertEquals("m4", result.media.get(0).message.getMessageId());
    }

    @Test
    public void from_nullListIsEmpty() {
        assertTrue(SharedMedia.from(null, 0).media.isEmpty());
    }

    @Test
    public void thumbnailUrl_convertsCloudinaryVideoToImage() {
        SharedMedia result = SharedMedia.from(Arrays.asList(
                media("m1", "image", "https://x/image/upload/a.png", 1),
                media("m2", "video", "https://x/video/upload/v1/clip.mp4?x=1", 2)), 0);
        assertEquals("https://x/video/upload/so_0,w_480,c_limit/v1/clip.jpg",
                SharedMedia.thumbnailUrl(result.media.get(0)));
        assertEquals("https://x/image/upload/a.png", SharedMedia.thumbnailUrl(result.media.get(1)));
    }
}
