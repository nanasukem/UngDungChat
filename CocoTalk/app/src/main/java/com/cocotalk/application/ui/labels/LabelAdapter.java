package com.cocotalk.application.ui.labels;

import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.cocotalk.application.R;
import com.cocotalk.application.data.model.ConversationLabel;
import com.cocotalk.application.databinding.ItemLabelBinding;
import com.cocotalk.application.ui.conversations.ConversationAdapter;

import java.util.ArrayList;
import java.util.List;

/** Danh sách thẻ trong màn hình Quản lý thẻ phân loại. */
public class LabelAdapter extends RecyclerView.Adapter<LabelAdapter.ViewHolder> {

    public interface Listener {
        void onEdit(@NonNull ConversationLabel label);
        void onDelete(@NonNull ConversationLabel label);
    }

    private final List<ConversationLabel> items = new ArrayList<>();
    private final Listener listener;

    public LabelAdapter(@NonNull Listener listener) {
        this.listener = listener;
    }

    public void submitList(List<ConversationLabel> list) {
        items.clear();
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ViewHolder(ItemLabelBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.bind(items.get(position));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    class ViewHolder extends RecyclerView.ViewHolder {
        private final ItemLabelBinding b;

        ViewHolder(ItemLabelBinding binding) {
            super(binding.getRoot());
            this.b = binding;
        }

        void bind(ConversationLabel label) {
            b.tvLabelName.setText(label.getName());
            b.ivLabelColor.setImageTintList(ColorStateList.valueOf(
                    ConversationAdapter.parseColor(label.getColor())));
            int count = label.getConversationIds() != null ? label.getConversationIds().size() : 0;
            b.tvLabelCount.setText(itemView.getResources()
                    .getQuantityString(R.plurals.label_conversation_count, count, count));
            itemView.setOnClickListener(v -> listener.onEdit(label));
            b.btnEdit.setOnClickListener(v -> listener.onEdit(label));
            b.btnDelete.setOnClickListener(v -> listener.onDelete(label));
        }
    }
}
