package com.cocotalk.application.ui.chat;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.cocotalk.application.R;
import com.cocotalk.application.utils.MessageText;
import com.cocotalk.application.data.model.Message;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.ChatRepo;
import com.cocotalk.application.databinding.ItemMessageTextReceivedBinding;
import com.cocotalk.application.databinding.ItemMessageTextSentBinding;
import com.cocotalk.application.databinding.ItemMessageTypingBinding;
import com.cocotalk.application.utils.AvatarUtils;
import com.cocotalk.application.utils.Constants;
import com.cocotalk.application.utils.TimeUtils;
import com.bumptech.glide.Glide;
import de.hdodenhof.circleimageview.CircleImageView;
import com.cocotalk.application.data.model.Attachment;
import com.cocotalk.application.databinding.ItemMessageImageBinding;
import com.cocotalk.application.databinding.ItemMessageMediaBinding;
import com.cocotalk.application.databinding.ItemMessageStickerBinding;
import com.cocotalk.application.databinding.ItemMessageSystemBinding;
import com.cocotalk.application.utils.StickerCatalog;
import com.cocotalk.application.utils.MediaFileUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class MessageAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public static final int VT_TEXT_SENT = 1;
    public static final int VT_TEXT_RECEIVED = 2;
    public static final int VT_IMAGE_SENT = 11;
    public static final int VT_IMAGE_RECEIVED = 12;
    public static final int VT_VIDEO_SENT = 21;
    public static final int VT_VIDEO_RECEIVED = 22;
    public static final int VT_FILE_SENT = 31;
    public static final int VT_FILE_RECEIVED = 32;
    public static final int VT_AUDIO_SENT = 41;
    public static final int VT_AUDIO_RECEIVED = 42;
    public static final int VT_CALL_SENT = 51;
    public static final int VT_CALL_RECEIVED = 52;
    public static final int VT_STICKER_SENT = 61;
    public static final int VT_STICKER_RECEIVED = 62;
    public static final int VT_LOCATION_SENT = 71;
    public static final int VT_LOCATION_RECEIVED = 72;
    public static final int VT_SYSTEM = 90;
    public static final int VT_TYPING = 99;

    public static final int GROUP_SINGLE = 0;
    public static final int GROUP_FIRST = 1;
    public static final int GROUP_MIDDLE = 2;
    public static final int GROUP_LAST = 3;

    private static final long TIME_HEADER_GAP_MS = 15 * 60 * 1000L;

    public abstract static class BaseHolder extends RecyclerView.ViewHolder {
        protected int groupPosition = GROUP_SINGLE;
        protected boolean showTimeHeader;

        @Nullable
        protected final LinearLayout seenHeads;

        public BaseHolder(@NonNull View itemView) {
            super(itemView);
            seenHeads = itemView.findViewById(R.id.seenHeads);
        }

        public abstract void bind(@NonNull Message message, boolean isMine, boolean showAvatar);
    }

    public interface OnMessageActionListener {
        void onMessageLongClick(@NonNull Message message, boolean isMine);
    }

    private final List<Message> messages = new ArrayList<>();
    private final String myUid;
    @Nullable
    private OnMessageActionListener actionListener;
    private User otherUser;
    private Message lastMine;
    private Map<String, Long> deliveredAt = new HashMap<>();
    private final Set<String> expanded = new HashSet<>();
    private boolean otherTyping;
    private final Map<String, User> memberUsers = new HashMap<>();
    private boolean groupChat;
    private User typingUser;
    private final Map<String, String> nicknames = new HashMap<>();
    private final Map<Integer, List<User>> seenHeadsAt = new HashMap<>();
    private static final int MAX_SEEN_HEADS = 4;

    @Nullable
    private android.media.MediaPlayer audioPlayer;
    @Nullable
    private String playingAudioId;

    public void releaseAudio() {
        if (audioPlayer != null) {
            try {
                audioPlayer.release();
            } catch (Exception ignored) {
            }
            audioPlayer = null;
        }
        playingAudioId = null;
    }

    private void toggleAudio(@NonNull Context context, @NonNull Message m, @NonNull String url) {
        String id = m.getMessageId() != null ? m.getMessageId() : url;
        boolean same = id.equals(playingAudioId);
        releaseAudio();
        if (!same) {
            android.media.MediaPlayer player = new android.media.MediaPlayer();
            audioPlayer = player;
            playingAudioId = id;
            player.setAudioAttributes(new android.media.AudioAttributes.Builder()
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .build());
            player.setOnPreparedListener(android.media.MediaPlayer::start);
            player.setOnCompletionListener(mp -> {
                if (audioPlayer == mp) {
                    releaseAudio();
                    notifyDataSetChanged();
                }
            });
            player.setOnErrorListener((mp, what, extra) -> {
                if (audioPlayer == mp) {
                    releaseAudio();
                    Toast.makeText(context, R.string.voice_play_failed, Toast.LENGTH_SHORT).show();
                    notifyDataSetChanged();
                }
                return true;
            });
            try {
                player.setDataSource(url);
                player.prepareAsync();
            } catch (Exception e) {
                releaseAudio();
                Toast.makeText(context, R.string.voice_play_failed, Toast.LENGTH_SHORT).show();
            }
        }
        notifyDataSetChanged();
    }

    static void openMap(@NonNull Context context, double lat, double lng) {
        String q = lat + "," + lng;
        try {
            context.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse("geo:" + q + "?q=" + q)));
        } catch (android.content.ActivityNotFoundException e) {
            try {
                context.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse("https://www.google.com/maps/search/?api=1&query=" + q)));
            } catch (android.content.ActivityNotFoundException ignored) {
                Toast.makeText(context, R.string.location_no_map_app, Toast.LENGTH_SHORT).show();
            }
        }
    }

    public MessageAdapter(@NonNull String myUid) {
        this.myUid = myUid;
    }

    public void setOnMessageActionListener(@Nullable OnMessageActionListener listener) {
        this.actionListener = listener;
    }

    public int positionOf(@Nullable String messageId) {
        if (messageId == null) return -1;
        for (int i = 0; i < messages.size(); i++) {
            if (messageId.equals(messages.get(i).getMessageId())) return i;
        }
        return -1;
    }

    public void toggleTime(@NonNull Message m) {
        String id = m.getMessageId();
        if (id == null) return;
        if (!expanded.remove(id)) expanded.add(id);
        int pos = positionOf(id);
        if (pos >= 0) notifyItemChanged(pos);
    }

    private boolean dispatchLongClick(@NonNull View v, @NonNull Message m) {
        if (m.isPending() || Constants.MSG_TYPE_SYSTEM.equals(m.getType())) return false;
        if (actionListener != null) {
            actionListener.onMessageLongClick(m, isMine(m));
            return true;
        }
        ClipboardManager cm = (ClipboardManager) v.getContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("message", contentOf(v, m)));
            Toast.makeText(v.getContext(), R.string.message_copied, Toast.LENGTH_SHORT).show();
        }
        return true;
    }

    public void submitList(@Nullable List<Message> list) {
        messages.clear();
        if (list != null) messages.addAll(list);
        lastMine = null;
        for (int i = messages.size() - 1; i >= 0; i--) {
            if (isMine(messages.get(i))) { lastMine = messages.get(i); break; }
        }
        computeSeenHeads();
        notifyDataSetChanged();
    }

    public void setOtherUser(@Nullable User user) {
        this.otherUser = user;
        computeSeenHeads();
        notifyDataSetChanged();
    }

    public void setGroupMembers(@Nullable Map<String, User> users) {
        groupChat = true;
        memberUsers.clear();
        if (users != null) memberUsers.putAll(users);
        computeSeenHeads();
        notifyDataSetChanged();
    }

    public void setNicknames(@Nullable Map<String, String> map) {
        nicknames.clear();
        if (map != null) nicknames.putAll(map);
        notifyDataSetChanged();
    }

    @Nullable
    private String nameOf(@Nullable User u) {
        if (u == null) return null;
        String nick = u.getUid() != null ? nicknames.get(u.getUid()) : null;
        if (nick != null && !nick.trim().isEmpty()) return nick;
        return u.getDisplayName();
    }

    public void setTypingUser(@Nullable User user) {
        this.typingUser = user;
    }

    @Nullable
    private User senderOf(@NonNull Message m) {
        if (!groupChat) return otherUser;
        return m.getSenderId() != null ? memberUsers.get(m.getSenderId()) : null;
    }

    private void computeSeenHeads() {
        seenHeadsAt.clear();
        Map<String, User> readers = new LinkedHashMap<>();
        if (groupChat) {
            for (Map.Entry<String, User> e : memberUsers.entrySet()) {
                if (!myUid.equals(e.getKey()) && e.getValue() != null) readers.put(e.getKey(), e.getValue());
            }
        } else if (otherUser != null && otherUser.getUid() != null
                && !myUid.equals(otherUser.getUid())) {
            readers.put(otherUser.getUid(), otherUser);
        }
        for (Map.Entry<String, User> r : readers.entrySet()) {
            String uid = r.getKey();
            for (int i = messages.size() - 1; i >= 0; i--) {
                Message m = messages.get(i);
                if (Constants.MSG_TYPE_SYSTEM.equals(m.getType())) continue;
                boolean read = uid.equals(m.getSenderId())
                        || (m.getSeenBy() != null && m.getSeenBy().contains(uid));
                if (read) {
                    List<User> list = seenHeadsAt.get(i);
                    if (list == null) {
                        list = new ArrayList<>();
                        seenHeadsAt.put(i, list);
                    }
                    list.add(r.getValue());
                    break;
                }
            }
        }
    }

    private void bindSeenHeads(@Nullable LinearLayout row, int position) {
        if (row == null) return;
        List<User> users = seenHeadsAt.get(position);
        row.removeAllViews();
        if (users == null || users.isEmpty()) {
            row.setVisibility(View.GONE);
            return;
        }
        Context ctx = row.getContext();
        LayoutInflater inflater = LayoutInflater.from(ctx);
        int shown = Math.min(users.size(), MAX_SEEN_HEADS);
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < users.size(); i++) {
            User u = users.get(i);
            String name = nameOf(u);
            if (name != null && !name.isEmpty()) {
                if (names.length() > 0) names.append(", ");
                names.append(name);
            }
            if (i >= shown) continue;
            View head = inflater.inflate(R.layout.item_seen_head, row, false);
            TextView initial = head.findViewById(R.id.tvSeenInitial);
            CircleImageView avatar = head.findViewById(R.id.imgSeenAvatar);
            AvatarUtils.bind(initial, avatar, name, u.getAvatarUrl());
            row.addView(head);
        }
        if (users.size() > shown) {
            TextView more = new TextView(ctx);
            more.setText(ctx.getString(R.string.seen_heads_more, users.size() - shown));
            more.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            more.setTextColor(ContextCompat.getColor(ctx, R.color.md_on_surface_variant));
            more.setPadding((int) dp(ctx, 2), 0, 0, 0);
            row.addView(more);
        }
        row.setContentDescription(ctx.getString(R.string.cd_seen_by, names.toString()));
        row.setVisibility(View.VISIBLE);
    }

    public void setDeliveredAt(@Nullable Map<String, Long> map) {
        this.deliveredAt = map != null ? map : new HashMap<>();
        if (lastMine != null) notifyDataSetChanged();
    }

    public void setOtherTyping(boolean typing) {
        if (otherTyping == typing) return;
        otherTyping = typing;
        if (typing) notifyItemInserted(messages.size());
        else notifyItemRemoved(messages.size());
    }

    public boolean isOtherTyping() { return otherTyping; }

    public int getMessageCount() { return messages.size(); }

    private boolean isMine(Message m) {
        return myUid.equals(m.getSenderId());
    }

    public boolean isSeen(@NonNull Message m) {
        if (m.getSeenBy() == null) return false;
        for (String uid : m.getSeenBy()) {
            if (!myUid.equals(uid)) return true;
        }
        return false;
    }

    @Nullable
    public String statusFor(@NonNull View view, @NonNull Message m) {
        if (m != lastMine || isSeen(m)) return null;
        if (m.isPending()) return view.getContext().getString(R.string.message_sending);
        for (Map.Entry<String, Long> e : deliveredAt.entrySet()) {
            if (!myUid.equals(e.getKey()) && e.getValue() != null && e.getValue() >= m.getCreatedAt()) {
                return view.getContext().getString(R.string.message_delivered);
            }
        }
        return view.getContext().getString(R.string.message_sent);
    }


    @Override
    public int getItemViewType(int position) {
        if (position >= messages.size()) return VT_TYPING;
        Message m = messages.get(position);
        boolean mine = isMine(m);
        String type = m.getType() != null ? m.getType() : Constants.MSG_TYPE_TEXT;
        switch (type) {
            case Constants.MSG_TYPE_SYSTEM: return VT_SYSTEM;
            case Constants.MSG_TYPE_IMAGE: return mine ? VT_IMAGE_SENT : VT_IMAGE_RECEIVED;
            case Constants.MSG_TYPE_VIDEO: return mine ? VT_VIDEO_SENT : VT_VIDEO_RECEIVED;
            case Constants.MSG_TYPE_FILE:  return mine ? VT_FILE_SENT : VT_FILE_RECEIVED;
            case Constants.MSG_TYPE_AUDIO: return mine ? VT_AUDIO_SENT : VT_AUDIO_RECEIVED;
            case Constants.MSG_TYPE_CALL:  return mine ? VT_CALL_SENT : VT_CALL_RECEIVED;
            case Constants.MSG_TYPE_STICKER: return mine ? VT_STICKER_SENT : VT_STICKER_RECEIVED;
            case Constants.MSG_TYPE_LOCATION: return mine ? VT_LOCATION_SENT : VT_LOCATION_RECEIVED;
            default:                       return mine ? VT_TEXT_SENT : VT_TEXT_RECEIVED;
        }
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(
            @NonNull ViewGroup parent,
            int viewType
    ) {

        LayoutInflater inflater =
                LayoutInflater.from(parent.getContext());

        switch (viewType) {

            case VT_TYPING:

                return new TypingHolder(
                        ItemMessageTypingBinding.inflate(
                                inflater, parent, false
                        )
                );

            case VT_SYSTEM:

                return new SystemHolder(
                        ItemMessageSystemBinding.inflate(
                                inflater, parent, false
                        )
                );

            case VT_STICKER_SENT:
            case VT_STICKER_RECEIVED:

                return new StickerHolder(
                        ItemMessageStickerBinding.inflate(
                                inflater, parent, false
                        )
                );

            case VT_TEXT_SENT:

                return new SentTextHolder(
                        ItemMessageTextSentBinding.inflate(
                                inflater, parent, false
                        )
                );

            case VT_TEXT_RECEIVED:

                return new ReceivedTextHolder(
                        ItemMessageTextReceivedBinding.inflate(
                                inflater, parent, false
                        )
                );

            case VT_IMAGE_SENT:
            case VT_IMAGE_RECEIVED:

            case VT_VIDEO_SENT:
            case VT_VIDEO_RECEIVED:

            case VT_FILE_SENT:
            case VT_FILE_RECEIVED:

            case VT_CALL_SENT:
            case VT_CALL_RECEIVED:

            case VT_AUDIO_SENT:
            case VT_AUDIO_RECEIVED:

            case VT_LOCATION_SENT:
            case VT_LOCATION_RECEIVED:

                return new MediaMessageHolder(
                        ItemMessageMediaBinding.inflate(
                                inflater, parent, false
                        )
                );

            default:

                boolean sent = viewType % 2 == 1;

                return sent
                        ? new SentTextHolder(
                        ItemMessageTextSentBinding.inflate(
                                inflater, parent, false
                        )
                )
                        : new ReceivedTextHolder(
                        ItemMessageTextReceivedBinding.inflate(
                                inflater, parent, false
                        )
                );
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (holder instanceof TypingHolder) {
            ((TypingHolder) holder).bind();
            return;
        }
        BaseHolder h = (BaseHolder) holder;
        Message m = messages.get(position);
        boolean mine = isMine(m);

        boolean header = needsTimeHeader(position);
        boolean joinPrev = !header && position > 0 && sameSender(messages.get(position - 1), m);
        boolean joinNext = position + 1 < messages.size()
                && !needsTimeHeader(position + 1)
                && sameSender(m, messages.get(position + 1));
        if (joinPrev && joinNext) h.groupPosition = GROUP_MIDDLE;
        else if (joinPrev) h.groupPosition = GROUP_LAST;
        else if (joinNext) h.groupPosition = GROUP_FIRST;
        else h.groupPosition = GROUP_SINGLE;
        h.showTimeHeader = header;

        boolean showAvatar = !mine && !joinNext
                && !(otherTyping && position == messages.size() - 1);
        h.bind(m, mine, showAvatar);
        bindSeenHeads(h.seenHeads, position);
    }

    @Override
    public void onViewRecycled(
            @NonNull RecyclerView.ViewHolder holder
    ) {

        if (holder instanceof TypingHolder) {

            ((TypingHolder) holder).stop();
        }

        if (holder instanceof MediaMessageHolder) {

            ((MediaMessageHolder) holder).clearMedia();
        }

        super.onViewRecycled(holder);
    }

    @Override
    public int getItemCount() {
        return messages.size() + (otherTyping ? 1 : 0);
    }

    private boolean needsTimeHeader(int position) {
        if (position == 0) return true;
        return messages.get(position).getCreatedAt() - messages.get(position - 1).getCreatedAt()
                > TIME_HEADER_GAP_MS;
    }

    private static boolean sameSender(@NonNull Message a, @NonNull Message b) {
        return a.getSenderId() != null && a.getSenderId().equals(b.getSenderId());
    }

    private static CharSequence contentOf(@NonNull View view, @NonNull Message m) {
        if (m.isRecalled()) return view.getContext().getString(R.string.message_recalled);
        return ChatRepo.previewFor(view.getContext(), m);
    }

    private static float dp(@NonNull Context ctx, float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                ctx.getResources().getDisplayMetrics());
    }

    public static GradientDrawable bubbleBackground(@NonNull Context ctx, boolean mine, int groupPosition) {
        float big = dp(ctx, 18), small = dp(ctx, 4);
        boolean topSmall = groupPosition == GROUP_MIDDLE || groupPosition == GROUP_LAST;
        boolean bottomSmall = groupPosition == GROUP_MIDDLE || groupPosition == GROUP_FIRST;
        float tl = big, tr = big, br = big, bl = big;
        if (mine) {
            if (topSmall) tr = small;
            if (bottomSmall) br = small;
        } else {
            if (topSmall) tl = small;
            if (bottomSmall) bl = small;
        }
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadii(new float[]{tl, tl, tr, tr, br, br, bl, bl});
        d.setColor(ContextCompat.getColor(ctx, mine ? R.color.md_primary : R.color.md_surface_container_high));
        return d;
    }

    private static void applyGroupSpacing(@NonNull View root, int groupPosition) {
        Context ctx = root.getContext();
        boolean firstOfGroup = groupPosition == GROUP_SINGLE || groupPosition == GROUP_FIRST;
        root.setPadding(root.getPaddingLeft(), (int) dp(ctx, firstOfGroup ? 8 : 1),
                root.getPaddingRight(), (int) dp(ctx, 1));
    }

    public static void bindTimeHeader(@NonNull TextView tvHeader, boolean show, long createdAt) {
        tvHeader.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) tvHeader.setText(TimeUtils.formatHeaderTime(tvHeader.getContext(), createdAt));
    }

    static boolean isEmojiOnly(@Nullable String text) {
        if (text == null) return false;
        String t = text.trim();
        if (t.isEmpty() || t.length() > 24) return false;
        int emoji = 0;
        for (int i = 0; i < t.length(); ) {
            int cp = t.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == 0x200D || cp == 0xFE0F || (cp >= 0x1F3FB && cp <= 0x1F3FF)) continue;
            boolean isEmoji = (cp >= 0x1F000 && cp <= 0x1FAFF) || (cp >= 0x2600 && cp <= 0x27BF)
                    || (cp >= 0x2B00 && cp <= 0x2BFF) || cp == 0x2764;
            if (!isEmoji) return false;
            emoji++;
        }
        return emoji >= 1 && emoji <= 3;
    }

    private void bindBubble(@NonNull TextView tv, @NonNull Message m, boolean mine, int groupPosition) {
        CharSequence content = contentOf(tv, m);
        tv.setText(content);
        boolean text = Constants.MSG_TYPE_TEXT.equals(m.getType()) && !m.isRecalled();
        if (text && isEmojiOnly(m.getText())) {
            tv.setBackground(null);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 40);
            tv.setTypeface(null, Typeface.NORMAL);
            return;
        }
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tv.setTypeface(null, text ? Typeface.NORMAL : Typeface.ITALIC);
        tv.setBackground(bubbleBackground(tv.getContext(), mine, groupPosition));
    }

    private void bindClicks(@NonNull TextView bubble, @NonNull Message m, @NonNull RecyclerView.ViewHolder holder) {
        bubble.setOnClickListener(v -> {
            String id = m.getMessageId();
            if (id == null) return;
            if (!expanded.remove(id)) expanded.add(id);
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) notifyItemChanged(pos);
        });
        bubble.setOnLongClickListener(v -> dispatchLongClick(v, m));
    }

    private boolean isExpanded(@NonNull Message m) {
        return m.getMessageId() != null && expanded.contains(m.getMessageId());
    }

    class SentTextHolder extends BaseHolder {
        private final ItemMessageTextSentBinding b;

        SentTextHolder(ItemMessageTextSentBinding binding) {
            super(binding.getRoot());
            this.b = binding;
        }

        @Override
        public void bind(@NonNull Message m, boolean isMine, boolean showAvatar) {
            applyGroupSpacing(itemView, groupPosition);
            bindTimeHeader(b.tvTimeHeader, showTimeHeader, m.getCreatedAt());
            bindBubble(b.tvMessage, m, true, groupPosition);
            bindClicks(b.tvMessage, m, this);

            String status = statusFor(itemView, m);
            String time = isExpanded(m) ? TimeUtils.formatMessageTime(m.getCreatedAt()) : null;
            String line = time != null && status != null ? time + " · " + status
                    : time != null ? time : status;
            b.tvTime.setVisibility(line != null ? View.VISIBLE : View.GONE);
            if (line != null) b.tvTime.setText(line);
        }
    }

    class ReceivedTextHolder extends BaseHolder {
        private final ItemMessageTextReceivedBinding b;

        ReceivedTextHolder(ItemMessageTextReceivedBinding binding) {
            super(binding.getRoot());
            this.b = binding;
        }

        @Override
        public void bind(@NonNull Message m, boolean isMine, boolean showAvatar) {
            applyGroupSpacing(itemView, groupPosition);
            bindTimeHeader(b.tvTimeHeader, showTimeHeader, m.getCreatedAt());
            bindBubble(b.tvMessage, m, false, groupPosition);
            bindClicks(b.tvMessage, m, this);

            boolean expandedTime = isExpanded(m);
            b.tvTime.setVisibility(expandedTime ? View.VISIBLE : View.GONE);
            if (expandedTime) b.tvTime.setText(TimeUtils.formatMessageTime(m.getCreatedAt()));

            b.avatarContainer.setVisibility(showAvatar ? View.VISIBLE : View.INVISIBLE);
            User sender = senderOf(m);
            if (showAvatar) {
                String name = sender != null ? nameOf(sender) : null;
                String url = sender != null ? sender.getAvatarUrl() : null;
                AvatarUtils.bind(b.tvAvatarInitial, b.imgAvatar, name, url);
            }
            boolean showName = groupChat
                    && (groupPosition == GROUP_SINGLE || groupPosition == GROUP_FIRST);
            b.tvSenderName.setVisibility(showName ? View.VISIBLE : View.GONE);
            if (showName) {
                b.tvSenderName.setText(sender != null && nameOf(sender) != null
                        ? nameOf(sender)
                        : itemView.getContext().getString(R.string.unknown_user));
            }
        }
    }

    class SystemHolder extends BaseHolder {
        private final ItemMessageSystemBinding b;

        SystemHolder(ItemMessageSystemBinding binding) {
            super(binding.getRoot());
            this.b = binding;
        }

        @Override
        public void bind(@NonNull Message m, boolean isMine, boolean showAvatar) {
            bindTimeHeader(b.tvTimeHeader, showTimeHeader, m.getCreatedAt());
            b.tvSystem.setText(MessageText.systemText(itemView.getContext(), m));
        }
    }

    class StickerHolder extends BaseHolder {
        private final ItemMessageStickerBinding b;

        StickerHolder(ItemMessageStickerBinding binding) {
            super(binding.getRoot());
            this.b = binding;
        }

        @Override
        public void bind(@NonNull Message m, boolean isMine, boolean showAvatar) {
            applyGroupSpacing(itemView, groupPosition);
            bindTimeHeader(b.tvTimeHeader, showTimeHeader, m.getCreatedAt());
            b.messageRow.setGravity(isMine ? Gravity.END | Gravity.BOTTOM : Gravity.START | Gravity.BOTTOM);
            b.contentColumn.setGravity(isMine ? Gravity.END : Gravity.START);

            User sender = senderOf(m);
            if (isMine) {
                b.avatarContainer.setVisibility(View.GONE);
            } else {
                b.avatarContainer.setVisibility(showAvatar ? View.VISIBLE : View.INVISIBLE);
                if (showAvatar) {
                    AvatarUtils.bind(b.tvAvatarInitial, b.imgAvatar,
                            sender != null ? nameOf(sender) : null,
                            sender != null ? sender.getAvatarUrl() : null);
                }
            }
            boolean showName = !isMine && groupChat
                    && (groupPosition == GROUP_SINGLE || groupPosition == GROUP_FIRST);
            b.tvSenderName.setVisibility(showName ? View.VISIBLE : View.GONE);
            if (showName) {
                b.tvSenderName.setText(sender != null && nameOf(sender) != null
                        ? nameOf(sender)
                        : itemView.getContext().getString(R.string.unknown_user));
            }

            int res = m.isRecalled() ? 0 : StickerCatalog.drawableFor(m.getStickerId());
            if (res != 0) {
                b.imgSticker.setVisibility(View.VISIBLE);
                b.imgSticker.setImageResource(res);
                b.tvFallback.setVisibility(View.GONE);
            } else {
                b.imgSticker.setVisibility(View.GONE);
                b.imgSticker.setImageDrawable(null);
                b.tvFallback.setVisibility(View.VISIBLE);
                b.tvFallback.setText(contentOf(itemView, m));
                b.tvFallback.setTextColor(ContextCompat.getColor(itemView.getContext(),
                        isMine ? R.color.md_on_primary : R.color.md_on_surface));
                b.tvFallback.setBackground(bubbleBackground(itemView.getContext(), isMine, groupPosition));
            }

            View.OnClickListener timeClick = v -> toggleTime(m);
            b.imgSticker.setOnClickListener(timeClick);
            b.tvFallback.setOnClickListener(timeClick);
            b.imgSticker.setOnLongClickListener(v -> dispatchLongClick(v, m));
            b.tvFallback.setOnLongClickListener(v -> dispatchLongClick(v, m));

            String status = isMine ? statusFor(itemView, m) : null;
            String time = isExpanded(m) ? TimeUtils.formatMessageTime(m.getCreatedAt()) : null;
            String line = time != null && status != null ? time + " · " + status
                    : time != null ? time : status;
            b.tvTime.setVisibility(line != null ? View.VISIBLE : View.GONE);
            if (line != null) b.tvTime.setText(line);
        }
    }

    class TypingHolder extends RecyclerView.ViewHolder {
        private final ItemMessageTypingBinding b;
        private final List<ObjectAnimator> animators = new ArrayList<>();

        TypingHolder(ItemMessageTypingBinding binding) {
            super(binding.getRoot());
            this.b = binding;
        }

        void bind() {
            User who = groupChat ? typingUser : otherUser;
            String name = who != null ? nameOf(who) : null;
            String url = who != null ? who.getAvatarUrl() : null;
            AvatarUtils.bind(b.tvAvatarInitial, b.imgAvatar, name, url);
            b.typingBubble.setBackground(bubbleBackground(itemView.getContext(), false, GROUP_SINGLE));
            start();
        }

        void start() {
            stop();
            View[] dots = {b.dot1, b.dot2, b.dot3};
            float lift = -dp(itemView.getContext(), 4);
            for (int i = 0; i < dots.length; i++) {
                ObjectAnimator a = ObjectAnimator.ofFloat(dots[i], View.TRANSLATION_Y, 0f, lift, 0f);
                a.setDuration(600);
                a.setStartDelay(i * 150L);
                a.setRepeatCount(ValueAnimator.INFINITE);
                a.start();
                animators.add(a);
            }
        }

        void stop() {
            for (ObjectAnimator a : animators) a.cancel();
            animators.clear();
        }
    }

    class MediaMessageHolder extends BaseHolder {

        private final ItemMessageMediaBinding b;

        MediaMessageHolder(ItemMessageMediaBinding binding) {

            super(binding.getRoot());

            this.b = binding;
        }

        @Override
        public void bind(
                @NonNull Message m,
                boolean isMine,
                boolean showAvatar
        ) {

            resetMediaViews();

            applyGroupSpacing(itemView, groupPosition);

            bindTimeHeader(
                    b.tvTimeHeader,
                    showTimeHeader,
                    m.getCreatedAt()
            );

            b.messageRow.setGravity(
                    isMine
                            ? Gravity.END | Gravity.BOTTOM
                            : Gravity.START | Gravity.BOTTOM
            );

            bindSenderAvatar(m, isMine, showAvatar);

            if (m.isRecalled()) {

                showFallback(
                        itemView.getContext().getString(
                                R.string.message_recalled
                        )
                );

            } else {

                String type = m.getType();

                Attachment attachment = getAttachment(m);

                if (Constants.MSG_TYPE_CALL.equals(type)) {

                    bindCall(m, isMine);

                } else if (Constants.MSG_TYPE_LOCATION.equals(type)) {

                    bindLocation(m);

                } else if (attachment == null
                        || !MediaFileUtils.isValidUrl(
                        attachment.getUrl()
                )) {

                    showFallback(itemView.getContext().getString(R.string.media_not_found));

                } else if (Constants.MSG_TYPE_IMAGE.equals(type)) {

                    bindImage(attachment);

                } else if (Constants.MSG_TYPE_VIDEO.equals(type)) {

                    bindVideo(attachment);

                } else if (Constants.MSG_TYPE_FILE.equals(type)) {

                    bindFile(attachment);

                } else if (Constants.MSG_TYPE_AUDIO.equals(type)) {

                    bindAudio(m, attachment);

                } else {

                    showFallback(itemView.getContext().getString(R.string.media_unsupported));
                }
            }

            bindMessageStatus(m, isMine);

            View.OnLongClickListener menuListener = v -> dispatchLongClick(v, m);

            b.imageCard.setOnLongClickListener(menuListener);
            b.imgMessage.setOnLongClickListener(menuListener);
            b.tvMediaTitle.setOnLongClickListener(menuListener);
            b.tvImageFallback.setOnLongClickListener(menuListener);
        }

        private Attachment getAttachment(Message message) {

            List<Attachment> attachments =
                    message.getAttachments();

            if (attachments == null || attachments.isEmpty()) {
                return null;
            }

            return attachments.get(0);
        }

        private void bindImage(Attachment attachment) {

            b.imgMessage.setVisibility(View.VISIBLE);

            b.imgMessage.setContentDescription(b.imgMessage.getContext().getString(R.string.cd_image));

            Glide.with(b.imgMessage)
                    .load(attachment.getUrl())
                    .centerCrop()
                    .placeholder(
                            android.R.drawable.ic_menu_gallery
                    )
                    .error(
                            android.R.drawable.ic_menu_report_image
                    )
                    .into(b.imgMessage);

            b.imgMessage.setOnClickListener(v ->

                    MediaViewerActivity.open(
                            v.getContext(),
                            attachment,
                            Constants.MSG_TYPE_IMAGE
                    )
            );
        }

        private void bindVideo(Attachment attachment) {

            b.imgMessage.setVisibility(View.VISIBLE);

            b.imgMessage.setContentDescription(b.imgMessage.getContext().getString(R.string.cd_video));

            String thumbnailUrl =
                    getVideoThumbnailUrl(attachment.getUrl());

            Glide.with(b.imgMessage)
                    .load(thumbnailUrl)
                    .centerCrop()
                    .placeholder(
                            android.R.drawable.ic_media_play
                    )
                    .error(
                            android.R.drawable.ic_media_play
                    )
                    .into(b.imgMessage);

            b.tvMediaTitle.setVisibility(View.VISIBLE);

            b.tvMediaTitle.setText(
                    attachment.getFileName() != null
                            ? attachment.getFileName()
                            : "Video"
            );

            b.tvMediaDetail.setVisibility(View.VISIBLE);

            b.tvMediaDetail.setText(
                    MediaFileUtils.formatDuration(
                            attachment.getDuration()
                    )
                            + " · "
                            + MediaFileUtils.formatFileSize(
                            attachment.getFileSize()
                    )
            );

            b.btnMediaAction.setVisibility(View.VISIBLE);
            b.btnMediaAction.setText(R.string.media_play_video);

            View.OnClickListener playListener = v ->

                    MediaViewerActivity.open(
                            v.getContext(),
                            attachment,
                            Constants.MSG_TYPE_VIDEO
                    );

            b.imgMessage.setOnClickListener(playListener);

            b.btnMediaAction.setOnClickListener(playListener);

            bindDownloadButton(attachment);
        }

        private void bindFile(Attachment attachment) {

            b.imgMessage.setVisibility(View.GONE);

            b.tvMediaTitle.setVisibility(View.VISIBLE);

            b.tvMediaTitle.setText(
                    attachment.getFileName() != null
                            ? attachment.getFileName()
                            : itemView.getContext().getString(R.string.media_attachment_file)
            );

            b.tvMediaTitle.setCompoundDrawablesWithIntrinsicBounds(
                    android.R.drawable.ic_menu_save,
                    0,
                    0,
                    0
            );

            b.tvMediaTitle.setCompoundDrawablePadding(
                    (int) dp(itemView.getContext(), 8)
            );

            b.tvMediaDetail.setVisibility(View.VISIBLE);

            b.tvMediaDetail.setText(
                    MediaFileUtils.formatFileSize(
                            attachment.getFileSize()
                    )
            );

            b.btnMediaAction.setVisibility(View.VISIBLE);

            b.btnMediaAction.setText(R.string.media_open_file);

            b.btnMediaAction.setOnClickListener(v ->

                    MediaFileUtils.openFile(
                            v.getContext(),
                            attachment
                    )
            );

            b.tvMediaTitle.setOnClickListener(v ->

                    MediaFileUtils.openFile(
                            v.getContext(),
                            attachment
                    )
            );

            bindDownloadButton(attachment);
        }

        private void bindAudio(Message m, Attachment attachment) {

            b.imgMessage.setVisibility(View.GONE);

            String id = m.getMessageId() != null ? m.getMessageId() : attachment.getUrl();
            boolean playing = id != null && id.equals(playingAudioId);

            b.tvMediaTitle.setVisibility(View.VISIBLE);
            b.tvMediaTitle.setText(R.string.voice_message_title);
            b.tvMediaTitle.setCompoundDrawablesWithIntrinsicBounds(
                    playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                    0, 0, 0);
            b.tvMediaTitle.setCompoundDrawablePadding((int) dp(itemView.getContext(), 8));

            b.tvMediaDetail.setVisibility(View.VISIBLE);
            b.tvMediaDetail.setText(MediaFileUtils.formatDuration(attachment.getDuration()));

            b.btnMediaAction.setVisibility(View.VISIBLE);
            b.btnMediaAction.setText(playing ? R.string.voice_pause : R.string.voice_play);

            View.OnClickListener toggle = v -> toggleAudio(v.getContext(), m, attachment.getUrl());
            b.btnMediaAction.setOnClickListener(toggle);
            b.tvMediaTitle.setOnClickListener(toggle);
        }

        private void bindLocation(Message m) {

            b.imgMessage.setVisibility(View.GONE);

            double lat = m.getLatitude();
            double lng = m.getLongitude();

            b.tvMediaTitle.setVisibility(View.VISIBLE);
            b.tvMediaTitle.setText(R.string.location_title);
            b.tvMediaTitle.setCompoundDrawablesWithIntrinsicBounds(
                    android.R.drawable.ic_dialog_map, 0, 0, 0);
            b.tvMediaTitle.setCompoundDrawablePadding((int) dp(itemView.getContext(), 8));

            b.tvMediaDetail.setVisibility(View.VISIBLE);
            b.tvMediaDetail.setText(String.format(java.util.Locale.US, "%.5f, %.5f", lat, lng));

            b.btnMediaAction.setVisibility(View.VISIBLE);
            b.btnMediaAction.setText(R.string.location_open_map);

            View.OnClickListener open = v -> openMap(v.getContext(), lat, lng);
            b.btnMediaAction.setOnClickListener(open);
            b.tvMediaTitle.setOnClickListener(open);
        }

        private void bindCall(Message message, boolean isMine) {

            b.imgMessage.setVisibility(View.GONE);

            boolean videoCall =
                    Constants.CALL_TYPE_VIDEO.equals(
                            message.getCallType()
                    )
                            || Constants.CALL_TYPE_VIDEO.equals(
                            message.getText()
                    );

            b.tvMediaTitle.setVisibility(View.VISIBLE);

            b.tvMediaTitle.setText(
                    videoCall
                            ? itemView.getContext().getString(R.string.call_title_video)
                            : itemView.getContext().getString(R.string.call_title_voice)
            );

            b.tvMediaTitle.setCompoundDrawablesWithIntrinsicBounds(
                    videoCall
                            ? android.R.drawable.ic_menu_camera
                            : android.R.drawable.ic_menu_call,
                    0,
                    0,
                    0
            );

            b.tvMediaTitle.setCompoundDrawablePadding(
                    (int) dp(itemView.getContext(), 8)
            );

            String direction =
                    itemView.getContext().getString(isMine ? R.string.call_outgoing : R.string.call_incoming);

            String status = message.getCallStatus();

            String detail;

            if (Constants.CALL_STATUS_MISSED.equals(status)) {

                detail = itemView.getContext().getString(R.string.call_status_missed);

            } else if (Constants.CALL_STATUS_BUSY.equals(status)) {

                detail = itemView.getContext().getString(R.string.call_status_busy);

            } else if ("declined".equals(status)) {

                detail = itemView.getContext().getString(R.string.call_status_declined);

            } else if ("cancelled".equals(status)) {

                detail = itemView.getContext().getString(R.string.call_status_cancelled);

            } else if (Constants.CALL_STATUS_ENDED.equals(status)) {

                detail = itemView.getContext().getString(R.string.call_status_ended);

                if (message.getCallDuration() > 0) {

                    detail += " · "
                            + MediaFileUtils.formatDuration(
                            message.getCallDuration()
                    );
                }

            } else {

                detail = itemView.getContext().getString(R.string.call_status_unknown);
            }

            b.tvMediaDetail.setVisibility(View.VISIBLE);

            b.tvMediaDetail.setText(
                    direction + "\n" + detail
            );
        }

        private void bindDownloadButton(Attachment attachment) {

            b.btnMediaDownload.setVisibility(View.VISIBLE);

            b.btnMediaDownload.setOnClickListener(v ->

                    MediaFileUtils.download(
                            v.getContext(),
                            attachment.getUrl(),
                            attachment.getFileName(),
                            attachment.getFileType()
                    )
            );
        }

        private String getVideoThumbnailUrl(String videoUrl) {

            if (videoUrl == null
                    || !videoUrl.contains("/video/upload/")) {
                return videoUrl;
            }

            int query = videoUrl.indexOf('?');

            String url = query >= 0
                    ? videoUrl.substring(0, query)
                    : videoUrl;

            int lastSlash = url.lastIndexOf('/');
            int lastDot = url.lastIndexOf('.');

            if (lastDot > lastSlash) {

                url = url.substring(0, lastDot);
            }

            return url.replace(
                    "/video/upload/",
                    "/video/upload/so_0,w_480,c_limit/"
            ) + ".jpg";
        }

        private void bindSenderAvatar(
                Message m,
                boolean isMine,
                boolean showAvatar
        ) {

            User sender = senderOf(m);

            if (isMine) {

                b.avatarContainer.setVisibility(View.GONE);

            } else {

                b.avatarContainer.setVisibility(
                        showAvatar
                                ? View.VISIBLE
                                : View.INVISIBLE
                );

                if (showAvatar) {

                    AvatarUtils.bind(
                            b.tvAvatarInitial,
                            b.imgAvatar,
                            sender != null
                                    ? nameOf(sender)
                                    : null,
                            sender != null
                                    ? sender.getAvatarUrl()
                                    : null
                    );
                }
            }
        }

        private void bindMessageStatus(
                Message message,
                boolean isMine
        ) {

            String status = isMine
                    ? statusFor(itemView, message)
                    : null;

            String time = isExpanded(message)
                    ? TimeUtils.formatMessageTime(
                    message.getCreatedAt()
            )
                    : null;

            String line = time != null && status != null
                    ? time + " · " + status
                    : time != null ? time : status;

            b.tvTime.setGravity(
                    isMine ? Gravity.END : Gravity.START
            );

            b.tvTime.setVisibility(
                    line != null ? View.VISIBLE : View.GONE
            );

            b.tvTime.setText(line);
        }

        private void showFallback(String text) {

            b.imgMessage.setVisibility(View.GONE);

            b.tvImageFallback.setVisibility(View.VISIBLE);

            b.tvImageFallback.setText(text);
        }

        private void resetMediaViews() {

            Glide.with(b.imgMessage).clear(b.imgMessage);

            b.imgMessage.setImageDrawable(null);

            b.imgMessage.setVisibility(View.GONE);

            b.tvImageFallback.setVisibility(View.GONE);

            b.tvMediaTitle.setVisibility(View.GONE);
            b.tvMediaTitle.setText(null);

            b.tvMediaTitle.setCompoundDrawablesWithIntrinsicBounds(
                    0, 0, 0, 0
            );

            b.tvMediaDetail.setVisibility(View.GONE);
            b.tvMediaDetail.setText(null);

            b.btnMediaAction.setVisibility(View.GONE);
            b.btnMediaDownload.setVisibility(View.GONE);

            b.imgMessage.setOnClickListener(null);
            b.imgMessage.setOnLongClickListener(null);

            b.imageCard.setOnClickListener(null);
            b.imageCard.setOnLongClickListener(null);

            b.tvMediaTitle.setOnClickListener(null);
            b.tvMediaTitle.setOnLongClickListener(null);

            b.btnMediaAction.setOnClickListener(null);
            b.btnMediaDownload.setOnClickListener(null);
        }

        void clearMedia() {

            resetMediaViews();
        }
    }
}
