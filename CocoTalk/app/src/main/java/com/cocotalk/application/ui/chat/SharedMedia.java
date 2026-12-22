package com.cocotalk.application.ui.chat;

import android.util.Patterns;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.cocotalk.application.data.model.Attachment;
import com.cocotalk.application.data.model.Message;
import com.cocotalk.application.utils.Constants;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;

public final class SharedMedia {

    public static final int KIND_MEDIA = 0;
    public static final int KIND_FILE = 1;
    public static final int KIND_LINK = 2;

    public static class Item {
        public final int kind;
        @NonNull public final Message message;
        @Nullable public final Attachment attachment;
        @Nullable public final String url;
        public final boolean video;

        Item(int kind, @NonNull Message message, @Nullable Attachment attachment,
             @Nullable String url, boolean video) {
            this.kind = kind;
            this.message = message;
            this.attachment = attachment;
            this.url = url;
            this.video = video;
        }
    }

    public final List<Item> media = new ArrayList<>();
    public final List<Item> files = new ArrayList<>();
    public final List<Item> links = new ArrayList<>();

    @NonNull
    public static SharedMedia from(@Nullable List<Message> messages, long deletedAt) {
        SharedMedia result = new SharedMedia();
        if (messages == null) return result;
        for (int i = messages.size() - 1; i >= 0; i--) {
            Message m = messages.get(i);
            if (m == null || m.isRecalled()) continue;
            if (deletedAt > 0L && m.getCreatedAt() != 0L && m.getCreatedAt() <= deletedAt) continue;
            String type = m.getType();
            if (Constants.MSG_TYPE_IMAGE.equals(type) || Constants.MSG_TYPE_VIDEO.equals(type)) {
                boolean video = Constants.MSG_TYPE_VIDEO.equals(type);
                for (Attachment a : attachmentsOf(m)) {
                    result.media.add(new Item(KIND_MEDIA, m, a, a.getUrl(), video));
                }
            } else if (Constants.MSG_TYPE_FILE.equals(type)) {
                for (Attachment a : attachmentsOf(m)) {
                    result.files.add(new Item(KIND_FILE, m, a, a.getUrl(), false));
                }
            } else if (Constants.MSG_TYPE_TEXT.equals(type) && m.getText() != null) {
                Matcher matcher = Patterns.WEB_URL.matcher(m.getText());
                while (matcher.find()) {
                    String link = matcher.group();
                    String lower = link.toLowerCase(Locale.ROOT);
                    boolean hasScheme = lower.startsWith("http://") || lower.startsWith("https://");
                    if (!hasScheme && !lower.startsWith("www.") && !link.contains("/")) continue;
                    if (!hasScheme) link = "https://" + link;
                    result.links.add(new Item(KIND_LINK, m, null, link, false));
                }
            }
        }
        return result;
    }

    @NonNull
    private static List<Attachment> attachmentsOf(@NonNull Message m) {
        List<Attachment> out = new ArrayList<>();
        if (m.getAttachments() == null) return out;
        for (Attachment a : m.getAttachments()) {
            if (a != null && a.getUrl() != null && !a.getUrl().isEmpty()) out.add(a);
        }
        return out;
    }

    @Nullable
    public static String thumbnailUrl(@NonNull Item item) {
        String url = item.url;
        if (!item.video || url == null || !url.contains("/video/upload/")) return url;
        int query = url.indexOf('?');
        if (query >= 0) url = url.substring(0, query);
        int lastSlash = url.lastIndexOf('/');
        int lastDot = url.lastIndexOf('.');
        if (lastDot > lastSlash) url = url.substring(0, lastDot);
        return url.replace("/video/upload/", "/video/upload/so_0,w_480,c_limit/") + ".jpg";
    }
}
