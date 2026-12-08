package com.cocotalk.application.utils;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.cocotalk.application.R;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bộ sticker có sẵn trong app (hình vector tự vẽ trong res/drawable/sticker_*.xml).
 *
 * Cách hoạt động: khi gửi sticker, Firestore chỉ lưu tin type = "sticker" và stickerId (VD "coco_love"),
 * không upload ảnh. Máy người nhận tra stickerId trong bảng này để vẽ hình từ bản có sẵn trong app.
 * Muốn thêm sticker: thêm file drawable rồi thêm một dòng vào STICKERS (không đổi id cũ).
 */
public final class StickerCatalog {

    private static final Map<String, Integer> STICKERS = new LinkedHashMap<>();

    static {
        STICKERS.put("coco_happy", R.drawable.sticker_happy);
        STICKERS.put("coco_love", R.drawable.sticker_love);
        STICKERS.put("coco_laugh", R.drawable.sticker_laugh);
        STICKERS.put("coco_wow", R.drawable.sticker_wow);
        STICKERS.put("coco_sad", R.drawable.sticker_sad);
        STICKERS.put("coco_angry", R.drawable.sticker_angry);
        STICKERS.put("coco_sleepy", R.drawable.sticker_sleepy);
        STICKERS.put("coco_cool", R.drawable.sticker_cool);
        STICKERS.put("coco_party", R.drawable.sticker_party);
        STICKERS.put("coco_heart", R.drawable.sticker_heart);
        STICKERS.put("coco_star", R.drawable.sticker_star);
        STICKERS.put("coco_coconut", R.drawable.sticker_coconut);
    }

    private StickerCatalog() { }

    /** Danh sách id theo thứ tự hiện trong bảng chọn sticker. */
    @NonNull
    public static List<String> ids() {
        return Collections.unmodifiableList(new ArrayList<>(STICKERS.keySet()));
    }

    /** Hình của sticker; 0 nếu không có (VD bản app cũ chưa có sticker mới). */
    @DrawableRes
    public static int drawableFor(@Nullable String stickerId) {
        if (stickerId == null) return 0;
        Integer res = STICKERS.get(stickerId);
        return res != null ? res : 0;
    }
}
