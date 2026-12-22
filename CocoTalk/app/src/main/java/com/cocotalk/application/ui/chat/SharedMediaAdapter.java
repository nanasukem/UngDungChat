package com.cocotalk.application.ui.chat;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.cocotalk.application.R;
import com.cocotalk.application.databinding.ItemSharedFileBinding;
import com.cocotalk.application.databinding.ItemSharedMediaBinding;
import com.cocotalk.application.utils.Constants;
import com.cocotalk.application.utils.MediaFileUtils;
import com.cocotalk.application.utils.TimeUtils;

import java.util.ArrayList;
import java.util.List;

public class SharedMediaAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private final List<SharedMedia.Item> items = new ArrayList<>();

    public void submitList(@Nullable List<SharedMedia.Item> list) {
        items.clear();
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        return items.get(position).kind;
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == SharedMedia.KIND_MEDIA) {
            return new MediaHolder(ItemSharedMediaBinding.inflate(inflater, parent, false));
        }
        return new RowHolder(ItemSharedFileBinding.inflate(inflater, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        SharedMedia.Item item = items.get(position);
        if (holder instanceof MediaHolder) {
            ((MediaHolder) holder).bind(item);
        } else {
            ((RowHolder) holder).bind(item);
        }
    }

    public static void open(@NonNull Context context, @NonNull SharedMedia.Item item) {
        if (item.kind == SharedMedia.KIND_MEDIA && item.attachment != null) {
            MediaViewerActivity.open(context, item.attachment,
                    item.video ? Constants.MSG_TYPE_VIDEO : Constants.MSG_TYPE_IMAGE);
        } else if (item.kind == SharedMedia.KIND_FILE && item.attachment != null) {
            MediaFileUtils.openFile(context, item.attachment);
        } else if (item.url != null) {
            try {
                context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(item.url)));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(context, R.string.shared_link_open_failed, Toast.LENGTH_SHORT).show();
            }
        }
    }

    static class MediaHolder extends RecyclerView.ViewHolder {
        private final ItemSharedMediaBinding b;

        MediaHolder(ItemSharedMediaBinding binding) {
            super(binding.getRoot());
            this.b = binding;
        }

        void bind(SharedMedia.Item item) {
            b.imgPlay.setVisibility(item.video ? View.VISIBLE : View.GONE);
            b.imgThumb.setContentDescription(b.imgThumb.getContext().getString(
                    item.video ? R.string.cd_video : R.string.cd_image));
            Glide.with(b.imgThumb)
                    .load(SharedMedia.thumbnailUrl(item))
                    .centerCrop()
                    .into(b.imgThumb);
            b.imgThumb.setOnClickListener(v -> open(v.getContext(), item));
        }
    }

    static class RowHolder extends RecyclerView.ViewHolder {
        private final ItemSharedFileBinding b;

        RowHolder(ItemSharedFileBinding binding) {
            super(binding.getRoot());
            this.b = binding;
        }

        void bind(SharedMedia.Item item) {
            Context context = itemView.getContext();
            String time = TimeUtils.formatHeaderTime(context, item.message.getCreatedAt());
            if (item.kind == SharedMedia.KIND_FILE && item.attachment != null) {
                b.imgIcon.setImageResource(R.drawable.ic_attach);
                String name = item.attachment.getFileName();
                b.tvTitle.setText(name != null && !name.isEmpty()
                        ? name : context.getString(R.string.shared_tab_files));
                b.tvSubtitle.setText(MediaFileUtils.formatFileSize(item.attachment.getFileSize())
                        + " · " + time);
            } else {
                b.imgIcon.setImageResource(R.drawable.ic_link);
                Uri uri = Uri.parse(item.url);
                b.tvTitle.setText(uri.getHost() != null ? uri.getHost() : item.url);
                b.tvSubtitle.setText(item.url + " · " + time);
            }
            itemView.setOnClickListener(v -> open(v.getContext(), item));
        }
    }
}
