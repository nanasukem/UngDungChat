package com.cocotalk.application.ui.search;

import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.cocotalk.application.R;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.databinding.ItemSearchUserBinding;
import com.cocotalk.application.utils.AvatarUtils;
import com.cocotalk.application.utils.PhoneUtils;

import java.util.ArrayList;
import java.util.List;

public class SearchUserAdapter extends RecyclerView.Adapter<SearchUserAdapter.ViewHolder> {

    public interface OnSearchUserActionListener {
        void onChatClick(@NonNull User user, @NonNull String displayName);
        void onSendRequest(@NonNull User user);
        void onCancelRequest(@NonNull User user);
        void onAcceptRequest(@NonNull User user);
    }

    private final List<SearchUserViewModel.SearchUserItem> items = new ArrayList<>();
    private final OnSearchUserActionListener listener;

    public SearchUserAdapter(@NonNull OnSearchUserActionListener listener) {
        this.listener = listener;
    }

    public void submitList(List<SearchUserViewModel.SearchUserItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemSearchUserBinding binding = ItemSearchUserBinding.inflate(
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
        private final ItemSearchUserBinding binding;

        ViewHolder(ItemSearchUserBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(SearchUserViewModel.SearchUserItem item) {
            User user = item.getUser();
            String nickname = item.getNickname();
            String displayName = (nickname != null && !nickname.isEmpty())
                    ? nickname
                    : ((user.getDisplayName() != null && !user.getDisplayName().isEmpty())
                    ? user.getDisplayName()
                    : PhoneUtils.formatDisplayPhone(user.getPhone()));

            binding.tvName.setText(displayName);

            String formattedPhone = PhoneUtils.formatDisplayPhone(user.getPhone());
            binding.tvSubtitle.setText(formattedPhone);

            AvatarUtils.bind(binding.tvAvatarInitial, binding.imgAvatar, displayName, user.getAvatarUrl());
            binding.viewOnline.setVisibility(user.isOnline() ? View.VISIBLE : View.GONE);

            int primaryColor = ContextCompat.getColor(itemView.getContext(), R.color.md_primary);
            int onPrimaryColor = ContextCompat.getColor(itemView.getContext(), R.color.md_on_primary);
            int primaryContainerColor = ContextCompat.getColor(itemView.getContext(), R.color.md_primary_container);
            int onPrimaryContainerColor = ContextCompat.getColor(itemView.getContext(), R.color.md_on_primary_container);
            int errorContainerColor = ContextCompat.getColor(itemView.getContext(), R.color.md_error_container);
            int onErrorContainerColor = ContextCompat.getColor(itemView.getContext(), R.color.md_on_error_container);
            int surfaceHighColor = ContextCompat.getColor(itemView.getContext(), R.color.md_surface_container_high);
            int onSurfaceVariantColor = ContextCompat.getColor(itemView.getContext(), R.color.md_on_surface_variant);

            SearchUserViewModel.RelationState state = item.getRelationState();
            switch (state) {
                case ACCEPTED:
                    binding.btnAction.setEnabled(true);
                    binding.btnAction.setText(R.string.action_chat);
                    binding.btnAction.setBackgroundTintList(ColorStateList.valueOf(primaryContainerColor));
                    binding.btnAction.setTextColor(onPrimaryContainerColor);
                    binding.btnAction.setOnClickListener(v -> listener.onChatClick(user, displayName));
                    itemView.setOnClickListener(v -> listener.onChatClick(user, displayName));
                    break;
                case NONE:
                    binding.btnAction.setEnabled(true);
                    binding.btnAction.setText(R.string.add_friend_btn_send_request);
                    binding.btnAction.setBackgroundTintList(ColorStateList.valueOf(primaryColor));
                    binding.btnAction.setTextColor(onPrimaryColor);
                    binding.btnAction.setOnClickListener(v -> listener.onSendRequest(user));
                    itemView.setOnClickListener(null);
                    break;
                case PENDING_SENT:
                    binding.btnAction.setEnabled(true);
                    binding.btnAction.setText(R.string.add_friend_btn_cancel_request);
                    binding.btnAction.setBackgroundTintList(ColorStateList.valueOf(errorContainerColor));
                    binding.btnAction.setTextColor(onErrorContainerColor);
                    binding.btnAction.setOnClickListener(v -> listener.onCancelRequest(user));
                    itemView.setOnClickListener(null);
                    break;
                case PENDING_RECEIVED:
                    binding.btnAction.setEnabled(true);
                    binding.btnAction.setText(R.string.btn_accept);
                    binding.btnAction.setBackgroundTintList(ColorStateList.valueOf(primaryColor));
                    binding.btnAction.setTextColor(onPrimaryColor);
                    binding.btnAction.setOnClickListener(v -> listener.onAcceptRequest(user));
                    itemView.setOnClickListener(null);
                    break;
                case BLOCKED:
                    binding.btnAction.setEnabled(false);
                    binding.btnAction.setText(R.string.add_friend_status_blocked);
                    binding.btnAction.setBackgroundTintList(ColorStateList.valueOf(surfaceHighColor));
                    binding.btnAction.setTextColor(onSurfaceVariantColor);
                    binding.btnAction.setOnClickListener(null);
                    itemView.setOnClickListener(null);
                    break;
            }
        }
    }
}
