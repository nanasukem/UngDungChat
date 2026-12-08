package com.cocotalk.application.ui.chat;

import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.cocotalk.application.R;
import com.cocotalk.application.utils.StickerCatalog;

import java.util.List;

/** Lưới sticker trong bảng chọn sticker của màn hình Chat. Bấm một sticker là gửi luôn. */
public class StickerAdapter extends RecyclerView.Adapter<StickerAdapter.Holder> {

    public interface OnStickerClickListener {
        void onStickerClick(@NonNull String stickerId);
    }

    private final List<String> ids = StickerCatalog.ids();
    private final OnStickerClickListener listener;

    public StickerAdapter(@NonNull OnStickerClickListener listener) {
        this.listener = listener;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ImageView iv = new ImageView(parent.getContext());
        int size = (int) (parent.getResources().getDisplayMetrics().density * 76);
        int pad = (int) (parent.getResources().getDisplayMetrics().density * 8);
        iv.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, size));
        iv.setPadding(pad, pad, pad, pad);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setBackgroundResource(android.R.drawable.list_selector_background);
        iv.setContentDescription(parent.getContext().getString(R.string.cd_sticker));
        return new Holder(iv);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        String id = ids.get(position);
        holder.image.setImageResource(StickerCatalog.drawableFor(id));
        holder.image.setOnClickListener(v -> listener.onStickerClick(id));
    }

    @Override
    public int getItemCount() {
        return ids.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final ImageView image;

        Holder(@NonNull ImageView itemView) {
            super(itemView);
            this.image = itemView;
        }
    }
}
