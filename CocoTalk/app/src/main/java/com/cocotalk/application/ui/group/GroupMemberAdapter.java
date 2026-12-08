package com.cocotalk.application.ui.group;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.cocotalk.application.R;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.databinding.ItemGroupMemberBinding;
import com.cocotalk.application.utils.AvatarUtils;
import com.cocotalk.application.utils.PhoneUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Danh sách thành viên trong màn hình Thông tin nhóm (RecyclerView). */
public class GroupMemberAdapter extends RecyclerView.Adapter<GroupMemberAdapter.ViewHolder> {

    public interface OnRemoveClickListener {
        void onRemoveClick(@NonNull String uid, @NonNull String displayName);
    }

    /** Bấm vào một thành viên → đặt biệt danh. realName = tên thật (không phải biệt danh). */
    public interface OnMemberClickListener {
        void onMemberClick(@NonNull String uid, @NonNull String realName, @Nullable String nickname);
    }

    private final List<String> memberIds = new ArrayList<>();
    private final List<String> adminIds = new ArrayList<>();
    private final Map<String, User> users = new HashMap<>();
    /** uid → biệt danh trong nhóm. */
    private final Map<String, String> nicknames = new HashMap<>();
    private final String myUid;
    private final OnRemoveClickListener listener;
    @Nullable
    private final OnMemberClickListener memberClickListener;

    public GroupMemberAdapter(@NonNull String myUid, @NonNull OnRemoveClickListener listener) {
        this(myUid, listener, null);
    }

    public GroupMemberAdapter(@NonNull String myUid,
                              @NonNull OnRemoveClickListener listener,
                              @Nullable OnMemberClickListener memberClickListener) {
        this.myUid = myUid;
        this.listener = listener;
        this.memberClickListener = memberClickListener;
    }

    /** Cập nhật biệt danh (gọi trước submit, hoặc tự vẽ lại). */
    public void setNicknames(@Nullable Map<String, String> map) {
        nicknames.clear();
        if (map != null) nicknames.putAll(map);
        notifyDataSetChanged();
    }

    /**
     * @param members uid các thành viên
     * @param admins  uid trưởng nhóm
     * @param userMap uid → thông tin người dùng (có thể chưa đủ, sẽ hiện tên mặc định)
     */
    public void submit(@Nullable List<String> members,
                       @Nullable List<String> admins,
                       @Nullable Map<String, User> userMap) {
        memberIds.clear();
        adminIds.clear();
        users.clear();
        if (admins != null) adminIds.addAll(admins);
        if (userMap != null) users.putAll(userMap);
        if (members != null) {
            // Trưởng nhóm lên đầu, sau đó là mình, còn lại giữ thứ tự tham gia
            for (String uid : members) if (adminIds.contains(uid)) memberIds.add(uid);
            if (members.contains(myUid) && !memberIds.contains(myUid)) memberIds.add(myUid);
            for (String uid : members) if (!memberIds.contains(uid)) memberIds.add(uid);
        }
        notifyDataSetChanged();
    }

    public boolean isAdmin(@Nullable String uid) {
        return uid != null && adminIds.contains(uid);
    }

    /** Tên hiển thị → số điện thoại → null. */
    @NonNull
    public static String displayName(@Nullable User user) {
        if (user == null) return "";
        if (user.getDisplayName() != null && !user.getDisplayName().trim().isEmpty()) {
            return user.getDisplayName();
        }
        return PhoneUtils.formatDisplayPhone(user.getPhone());
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ViewHolder(ItemGroupMemberBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.bind(memberIds.get(position));
    }

    @Override
    public int getItemCount() {
        return memberIds.size();
    }

    class ViewHolder extends RecyclerView.ViewHolder {
        private final ItemGroupMemberBinding b;

        ViewHolder(ItemGroupMemberBinding binding) {
            super(binding.getRoot());
            this.b = binding;
        }

        void bind(String uid) {
            User user = users.get(uid);
            String realName = displayName(user);
            if (realName.isEmpty()) realName = itemView.getContext().getString(R.string.unknown_user);
            String nick = nicknames.get(uid);
            boolean hasNick = nick != null && !nick.trim().isEmpty();
            String name = hasNick ? nick : realName; // có biệt danh → hiện biệt danh thay tên thật
            boolean isMe = uid.equals(myUid);

            b.tvName.setText(isMe
                    ? itemView.getContext().getString(R.string.group_you_suffix, name)
                    : name);
            String role = itemView.getContext().getString(
                    isAdmin(uid) ? R.string.group_role_admin : R.string.group_role_member);
            // Có biệt danh thì dòng phụ kèm tên thật, VD "Nguyễn Văn An · Trưởng nhóm"
            b.tvRole.setText(hasNick
                    ? itemView.getContext().getString(R.string.member_real_name_role, realName, role)
                    : role);
            AvatarUtils.bind(b.tvAvatarInitial, b.imgAvatar, realName,
                    user != null ? user.getAvatarUrl() : null);
            b.viewOnline.setVisibility(user != null && user.isOnline() ? View.VISIBLE : View.GONE);

            // Chỉ trưởng nhóm thấy nút xóa, và không xóa được chính mình (dùng "Rời nhóm")
            boolean canRemove = isAdmin(myUid) && !isMe;
            b.btnRemove.setVisibility(canRemove ? View.VISIBLE : View.GONE);
            final String finalName = realName;
            b.btnRemove.setOnClickListener(v -> listener.onRemoveClick(uid, finalName));
            if (memberClickListener != null) {
                final String finalNick = hasNick ? nick : null;
                itemView.setOnClickListener(v -> memberClickListener.onMemberClick(uid, finalName, finalNick));
            } else {
                itemView.setOnClickListener(null);
            }
        }
    }
}
