package com.cocotalk.application.ui.conversations;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.cocotalk.application.R;
import com.cocotalk.application.utils.MessageText;
import com.cocotalk.application.data.model.Conversation;
import com.cocotalk.application.data.model.ConversationLabel;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.databinding.ItemConversationBinding;
import com.cocotalk.application.utils.AvatarUtils;
import com.cocotalk.application.utils.Constants;
import com.cocotalk.application.utils.PhoneUtils;
import com.cocotalk.application.utils.TimeUtils;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class ConversationAdapter extends RecyclerView.Adapter<ConversationAdapter.ViewHolder> {

    public interface OnConversationClickListener {
        void onConversationClick(@NonNull Conversation conversation,
                                 @NonNull String title,
                                 @Nullable String otherUid,
                                 @Nullable String avatarUrl);
    }

    public interface OnConversationLongClickListener {
        void onConversationLongClick(@NonNull Conversation conversation, boolean pinned);
    }

    @Nullable
    private OnConversationLongClickListener longClickListener;

    public interface OnConversationMoreListener {
        void onMore(@NonNull Conversation conversation, boolean pinned, @NonNull View anchor);
    }

    @Nullable
    private OnConversationMoreListener moreListener;

    public void setOnConversationMoreListener(@Nullable OnConversationMoreListener listener) {
        this.moreListener = listener;
    }

    private final List<Conversation> allItems = new ArrayList<>();
    private final List<Conversation> items = new ArrayList<>();
    private final Map<String, User> users = new HashMap<>();
    private final String myUid;
    private final OnConversationClickListener listener;
    private String query = "";

    private final List<ConversationLabel> labels = new ArrayList<>();
    private final Map<String, List<ConversationLabel>> labelsByConversation = new HashMap<>();
    @Nullable
    private Set<String> friendUids;
    private boolean unreadOnly;
    private final Set<String> labelFilter = new HashSet<>();
    private boolean strangerFilter;
    private boolean groupsOnly;
    private final Map<String, Long> deletedMap = new HashMap<>();
    private final Set<String> hiddenIds = new HashSet<>();
    private boolean queryMatchesHiddenPin;

    public ConversationAdapter(@Nullable String myUid, @NonNull OnConversationClickListener listener) {
        this.myUid = myUid;
        this.listener = listener;
    }

    public void setOnConversationLongClickListener(@Nullable OnConversationLongClickListener listener) {
        this.longClickListener = listener;
    }

    public void submitList(@Nullable List<Conversation> list) {
        allItems.clear();
        if (list != null) allItems.addAll(list);
        allItems.sort((a, b) -> Boolean.compare(isPinned(b), isPinned(a)));
        applyFilter();
    }

    public boolean isPinned(@NonNull Conversation c) {
        return myUid != null && c.getPinnedBy() != null && c.getPinnedBy().contains(myUid);
    }

    public void setUsers(@Nullable Map<String, User> map) {
        users.clear();
        if (map != null) users.putAll(map);
        applyFilter();
    }

    public void setLabels(@Nullable List<ConversationLabel> list) {
        labels.clear();
        labelsByConversation.clear();
        if (list != null) {
            labels.addAll(list);
            for (ConversationLabel label : list) {
                if (label.getConversationIds() == null) continue;
                for (String convId : label.getConversationIds()) {
                    List<ConversationLabel> forConv = labelsByConversation.get(convId);
                    if (forConv == null) {
                        forConv = new ArrayList<>();
                        labelsByConversation.put(convId, forConv);
                    }
                    forConv.add(label);
                }
            }
        }
        applyFilter();
    }

    public void setFriendUids(@Nullable Set<String> uids) {
        friendUids = uids != null ? new HashSet<>(uids) : null;
        applyFilter();
    }

    public void setFilters(boolean unreadOnly, @Nullable Set<String> labelIds, boolean strangers) {
        setFilters(unreadOnly, labelIds, strangers, false);
    }

    public void setFilters(boolean unreadOnly, @Nullable Set<String> labelIds, boolean strangers, boolean groupsOnly) {
        this.unreadOnly = unreadOnly;
        labelFilter.clear();
        if (labelIds != null) labelFilter.addAll(labelIds);
        this.strangerFilter = strangers;
        this.groupsOnly = groupsOnly;
        applyFilter();
    }

    public boolean hasActiveFilter() {
        return unreadOnly || !labelFilter.isEmpty() || strangerFilter || groupsOnly;
    }

    @NonNull
    public List<ConversationLabel> getLabelsOf(@NonNull Conversation c) {
        List<ConversationLabel> list = labelsByConversation.get(c.getId());
        return list != null ? list : new ArrayList<>();
    }

    public boolean isStranger(@NonNull Conversation c) {
        if (friendUids == null || Constants.CONVERSATION_TYPE_GROUP.equals(c.getType())) return false;
        String otherUid = ConversationsViewModel.otherMember(c, myUid);
        return otherUid != null && !friendUids.contains(otherUid);
    }

    public void setVisibilityState(@Nullable Map<String, Long> deleted, @Nullable Set<String> hidden) {
        deletedMap.clear();
        if (deleted != null) deletedMap.putAll(deleted);
        hiddenIds.clear();
        if (hidden != null) hiddenIds.addAll(hidden);
        applyFilter();
    }

    public void setQueryMatchesHiddenPin(boolean matches) {
        this.queryMatchesHiddenPin = matches;
    }

    public boolean isHidden(@NonNull Conversation c) {
        return hiddenIds.contains(c.getId());
    }

    public boolean isDeletedForMe(@NonNull Conversation c) {
        Long deletedAt = deletedMap.get(c.getId());
        if (deletedAt == null) return false;
        return c.getLastMessageTime() <= deletedAt;
    }

    @NonNull
    public List<Conversation> getDeletedConversations() {
        List<Conversation> out = new ArrayList<>();
        for (Conversation c : allItems) {
            if (isDeletedForMe(c)) out.add(c);
        }
        return out;
    }

    @NonNull
    public String getDisplayTitle(@NonNull Conversation c, @Nullable android.content.Context context) {
        return resolveTitle(c, context);
    }

    public void filter(@Nullable String text) {
        query = normalize(text);
        applyFilter();
    }

    public boolean isSearching() {
        return !query.isEmpty();
    }

    public int getTotalCount() {
        return allItems.size();
    }

    private void applyFilter() {
        items.clear();
        for (Conversation c : allItems) {
            if (isDeletedForMe(c)) continue;
            if (hiddenIds.contains(c.getId())) {
                if (query.isEmpty()) continue;
                if (queryMatchesHiddenPin || matchesNameOnly(c)) items.add(c);
                continue;
            }
            if (!passesFilters(c)) continue;
            if (query.isEmpty() || matches(c)) items.add(c);
        }
        notifyDataSetChanged();
    }

    private boolean passesFilters(@NonNull Conversation c) {
        if (groupsOnly && !Constants.CONVERSATION_TYPE_GROUP.equals(c.getType())) return false;
        if (unreadOnly && unreadOf(c) <= 0) return false;
        if (labelFilter.isEmpty() && !strangerFilter) return true;
        if (strangerFilter && isStranger(c)) return true;
        for (ConversationLabel label : getLabelsOf(c)) {
            if (labelFilter.contains(label.getId())) return true;
        }
        return false;
    }

    private int unreadOf(@NonNull Conversation c) {
        Integer unread = (c.getUnreadCount() != null && myUid != null) ? c.getUnreadCount().get(myUid) : null;
        return unread != null ? unread : 0;
    }

    private boolean matchesNameOnly(@NonNull Conversation c) {
        if (normalize(resolveTitle(c, null)).contains(query)) return true;
        if (!Constants.CONVERSATION_TYPE_GROUP.equals(c.getType())) {
            String otherUid = ConversationsViewModel.otherMember(c, myUid);
            User other = otherUid != null ? users.get(otherUid) : null;
            if (other != null && normalize(other.getDisplayName()).contains(query)) return true;
        }
        return false;
    }

    private boolean matches(@NonNull Conversation c) {
        if (normalize(resolveTitle(c, null)).contains(query)) return true;
        if (!Constants.CONVERSATION_TYPE_GROUP.equals(c.getType())) {
            String otherUid = ConversationsViewModel.otherMember(c, myUid);
            User other = otherUid != null ? users.get(otherUid) : null;
            if (other != null && normalize(other.getDisplayName()).contains(query)) return true;
            if (other != null && other.getPhone() != null) {
                String digits = query.replaceAll("[^0-9]", "");
                if (!digits.isEmpty() && other.getPhone().replaceAll("[^0-9]", "").contains(digits)) {
                    return true;
                }
            }
        }
        return normalize(c.getLastMessage()).contains(query);
    }

    @NonNull
    private String resolveTitle(@NonNull Conversation c, @Nullable android.content.Context context) {
        if (Constants.CONVERSATION_TYPE_GROUP.equals(c.getType())) {
            if (c.getGroupName() != null && !c.getGroupName().isEmpty()) return c.getGroupName();
            return context != null ? context.getString(R.string.action_new_group) : "";
        }
        String otherUid = ConversationsViewModel.otherMember(c, myUid);
        String nick = c.nicknameOf(otherUid);
        if (nick != null) return nick;
        User other = otherUid != null ? users.get(otherUid) : null;
        if (other != null) {
            return other.getDisplayName() != null && !other.getDisplayName().isEmpty()
                    ? other.getDisplayName() : PhoneUtils.formatDisplayPhone(other.getPhone());
        }
        return context != null ? context.getString(R.string.unknown_user) : "";
    }

    public static int parseColor(@Nullable String hex) {
        try {
            if (hex != null) return Color.parseColor(hex);
        } catch (IllegalArgumentException ignored) {
        }
        return Color.parseColor(Constants.LABEL_COLORS[0]);
    }

    @NonNull
    static String normalize(@Nullable String text) {
        if (text == null) return "";
        String s = Normalizer.normalize(text.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd').replace('Đ', 'D');
        return s.toLowerCase(Locale.ROOT);
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ViewHolder(ItemConversationBinding.inflate(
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
        private final ItemConversationBinding b;

        ViewHolder(ItemConversationBinding binding) {
            super(binding.getRoot());
            this.b = binding;
        }

        void bind(Conversation c) {
            boolean isGroup = Constants.CONVERSATION_TYPE_GROUP.equals(c.getType());
            String otherUid = isGroup ? null : ConversationsViewModel.otherMember(c, myUid);
            User other = otherUid != null ? users.get(otherUid) : null;

            String title = resolveTitle(c, itemView.getContext());
            String avatarUrl;
            if (isGroup) {
                avatarUrl = c.getGroupAvatar();
            } else if (other != null) {
                avatarUrl = other.getAvatarUrl();
            } else {
                avatarUrl = null;
            }
            b.tvName.setText(title);
            AvatarUtils.bind(b.tvAvatarInitial, b.imgAvatar, title, avatarUrl);

            boolean isHiddenConv = hiddenIds.contains(c.getId());
            if (isHiddenConv) {
                b.tvLastMessage.setText(R.string.hidden_chat_preview);
                b.tvLastMessage.setTypeface(null, Typeface.ITALIC);
                b.tvLastMessage.setTextColor(ContextCompat.getColor(itemView.getContext(),
                        R.color.md_on_surface_variant));
                b.tvTime.setText(TimeUtils.formatConversationTime(itemView.getContext(), c.getLastMessageTime()));
                b.tvUnread.setVisibility(View.GONE);
                b.tvName.setTypeface(null, Typeface.NORMAL);
            } else {
                String last = MessageText.conversationPreview(itemView.getContext(), c);
                if (myUid != null && myUid.equals(c.getLastSenderId())) {
                    last = itemView.getContext().getString(R.string.prefix_you, last);
                } else if (isGroup && c.getLastSenderId() != null && !c.getLastSenderId().isEmpty()) {
                    String senderName = c.nicknameOf(c.getLastSenderId());
                    if (senderName == null) {
                        User sender = users.get(c.getLastSenderId());
                        if (sender != null && sender.getDisplayName() != null && !sender.getDisplayName().isEmpty()) {
                            senderName = sender.getDisplayName();
                        }
                    }
                    if (senderName != null) last = senderName + ": " + last;
                }
                b.tvLastMessage.setText(last);
                boolean typing = com.cocotalk.application.data.repository.ChatRepo
                        .someoneElseTyping(c.getTyping(), myUid);
                if (typing) b.tvLastMessage.setText(R.string.typing_indicator);
                b.tvTime.setText(TimeUtils.formatConversationTime(itemView.getContext(), c.getLastMessageTime()));

                Integer unread = (c.getUnreadCount() != null && myUid != null) ? c.getUnreadCount().get(myUid) : null;
                boolean hasUnread = unread != null && unread > 0;
                b.tvUnread.setVisibility(hasUnread ? View.VISIBLE : View.GONE);
                if (hasUnread) b.tvUnread.setText(unread > 99 ? "99+" : String.valueOf(unread));

                b.tvName.setTypeface(null, hasUnread ? Typeface.BOLD : Typeface.NORMAL);
                b.tvLastMessage.setTypeface(null, hasUnread ? Typeface.BOLD : Typeface.NORMAL);
                b.tvLastMessage.setTextColor(ContextCompat.getColor(itemView.getContext(),
                        typing ? R.color.md_primary
                                : hasUnread ? R.color.md_on_surface : R.color.md_on_surface_variant));
                if (typing) b.tvLastMessage.setTypeface(null, Typeface.ITALIC);
                b.tvTime.setTextColor(ContextCompat.getColor(itemView.getContext(),
                        hasUnread ? R.color.md_primary : R.color.md_on_surface_variant));
            }

            final String finalTitle = title;
            final String finalAvatar = avatarUrl;
            itemView.setOnClickListener(v -> listener.onConversationClick(c, finalTitle, otherUid, finalAvatar));

            List<ConversationLabel> convLabels = getLabelsOf(c);
            if (convLabels.isEmpty()) {
                b.tvLabel.setVisibility(View.GONE);
            } else {
                ConversationLabel first = convLabels.get(0);
                int color = parseColor(first.getColor());
                String text = first.getName() != null ? first.getName() : "";
                if (convLabels.size() > 1) text += " +" + (convLabels.size() - 1);
                b.tvLabel.setText(text);
                b.tvLabel.setTextColor(color);
                b.tvLabel.setBackgroundTintList(ColorStateList.valueOf(
                        (color & 0x00FFFFFF) | 0x2E000000));
                b.tvLabel.setVisibility(View.VISIBLE);
            }

            boolean pinned = isPinned(c);
            b.ivPinned.setVisibility(pinned ? View.VISIBLE : View.GONE);
            itemView.setOnLongClickListener(v -> {
                if (moreListener != null) {
                    moreListener.onMore(c, pinned, b.btnMore);
                    return true;
                }
                if (longClickListener == null) return false;
                longClickListener.onConversationLongClick(c, pinned);
                return true;
            });
            b.btnMore.setVisibility(moreListener != null ? View.VISIBLE : View.GONE);
            b.btnMore.setOnClickListener(v -> {
                if (moreListener != null) moreListener.onMore(c, pinned, v);
            });
        }
    }
}
