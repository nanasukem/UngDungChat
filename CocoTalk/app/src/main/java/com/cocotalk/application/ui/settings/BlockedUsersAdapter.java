package com.cocotalk.application.ui.settings;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.FriendRepo;
import com.cocotalk.application.databinding.ItemBlockedUserBinding;
import com.cocotalk.application.utils.AvatarUtils;
import com.cocotalk.application.utils.PhoneUtils;

import java.util.ArrayList;
import java.util.List;

public class BlockedUsersAdapter extends RecyclerView.Adapter<BlockedUsersAdapter.ViewHolder> {

    public interface OnUnblockListener {
        void onUnblock(@NonNull FriendRepo.FriendItem item, @NonNull String displayName);
    }

    private final List<FriendRepo.FriendItem> items = new ArrayList<>();
    private final OnUnblockListener listener;

    public BlockedUsersAdapter(@NonNull OnUnblockListener listener) {
        this.listener = listener;
    }

    public void submitList(List<FriendRepo.FriendItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemBlockedUserBinding binding = ItemBlockedUserBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false
        );
        return new ViewHolder(binding);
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
        private final ItemBlockedUserBinding binding;

        ViewHolder(ItemBlockedUserBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(FriendRepo.FriendItem item) {
            User user = item.getUser();
            String displayName = (user.getDisplayName() != null && !user.getDisplayName().isEmpty())
                    ? user.getDisplayName()
                    : PhoneUtils.formatDisplayPhone(user.getPhone());

            binding.tvName.setText(displayName);
            binding.tvPhone.setText(PhoneUtils.formatDisplayPhone(user.getPhone()));
            AvatarUtils.bind(binding.tvAvatarInitial, binding.imgAvatar, displayName, user.getAvatarUrl());

            binding.btnUnblock.setOnClickListener(v -> listener.onUnblock(item, displayName));
        }
    }
}
