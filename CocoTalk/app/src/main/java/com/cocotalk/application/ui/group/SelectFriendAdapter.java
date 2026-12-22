package com.cocotalk.application.ui.group;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.FriendRepo;
import com.cocotalk.application.databinding.ItemSelectFriendBinding;
import com.cocotalk.application.utils.AvatarUtils;
import com.cocotalk.application.utils.PhoneUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class SelectFriendAdapter extends RecyclerView.Adapter<SelectFriendAdapter.ViewHolder> {

    public interface OnSelectionChangedListener {
        void onSelectionChanged(int count);
    }

    private final List<FriendRepo.FriendItem> items = new ArrayList<>();
    private final Set<String> selected = new LinkedHashSet<>();
    private final OnSelectionChangedListener listener;
    @Nullable
    private String pendingPreselect;

    public SelectFriendAdapter(@NonNull OnSelectionChangedListener listener) {
        this.listener = listener;
    }

    public void submitList(@Nullable List<FriendRepo.FriendItem> list) {
        items.clear();
        if (list != null) items.addAll(list);
        Set<String> visible = new LinkedHashSet<>();
        for (FriendRepo.FriendItem item : items) visible.add(item.getUser().getUid());
        selected.retainAll(visible);
        if (pendingPreselect != null && visible.contains(pendingPreselect)) {
            selected.add(pendingPreselect);
            pendingPreselect = null;
        }
        notifyDataSetChanged();
        listener.onSelectionChanged(selected.size());
    }

    public void preselect(@Nullable String uid) {
        if (uid == null) return;
        for (FriendRepo.FriendItem item : items) {
            if (uid.equals(item.getUser().getUid())) {
                selected.add(uid);
                notifyDataSetChanged();
                listener.onSelectionChanged(selected.size());
                return;
            }
        }
        pendingPreselect = uid;
    }

    @NonNull
    public List<String> getSelectedIds() {
        return new ArrayList<>(selected);
    }

    @NonNull
    public List<String> getSelectedNames() {
        List<String> names = new ArrayList<>();
        for (String uid : selected) {
            for (FriendRepo.FriendItem item : items) {
                if (uid.equals(item.getUser().getUid())) {
                    names.add(displayName(item));
                    break;
                }
            }
        }
        return names;
    }

    @NonNull
    public static String displayName(@NonNull FriendRepo.FriendItem item) {
        String nickname = item.getRequest() != null ? item.getRequest().getNickname() : null;
        if (nickname != null && !nickname.trim().isEmpty()) return nickname.trim();
        return GroupMemberAdapter.displayName(item.getUser());
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ViewHolder(ItemSelectFriendBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false));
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
        private final ItemSelectFriendBinding b;

        ViewHolder(ItemSelectFriendBinding binding) {
            super(binding.getRoot());
            this.b = binding;
        }

        void bind(FriendRepo.FriendItem item) {
            User user = item.getUser();
            String name = displayName(item);
            b.tvName.setText(name);
            b.tvSubtitle.setText(PhoneUtils.formatDisplayPhone(user.getPhone()));
            AvatarUtils.bind(b.tvAvatarInitial, b.imgAvatar, name, user.getAvatarUrl());

            String uid = user.getUid();
            b.cbSelect.setChecked(selected.contains(uid));
            itemView.setOnClickListener(v -> {
                if (!selected.remove(uid)) selected.add(uid);
                b.cbSelect.setChecked(selected.contains(uid));
                listener.onSelectionChanged(selected.size());
            });
        }
    }
}
