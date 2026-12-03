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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.cocotalk.application.R;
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
import com.cocotalk.application.data.model.Attachment;
import com.cocotalk.application.databinding.ItemMessageImageBinding;
import com.cocotalk.application.databinding.ItemMessageMediaBinding;
import com.cocotalk.application.utils.MediaFileUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Adapter tin nhắn trong màn hình Chat – giao diện theo kiểu Messenger:
 *  - Tin liên tiếp của cùng một người được gom nhóm, bo góc thay đổi theo vị trí (đầu / giữa / cuối nhóm).
 *  - Giờ hiện ở giữa màn hình khi cách tin trước > 15 phút; bấm vào bong bóng để xem giờ của tin đó.
 *  - Tin cuối của mình hiện "Đang gửi / Đã gửi / Đã nhận"; khi người kia đã xem → avatar nhỏ của họ.
 *  - Tin chỉ có 1–3 emoji hiện to, không có bong bóng.
 *  - Khi người kia đang nhập → bong bóng 3 chấm nhảy ở cuối danh sách.
 *  - Nhấn giữ bong bóng để sao chép.
 *
 * QUY ƯỚC VỚI NGƯỜI 3 (Media & Gọi điện):
 *  - Mỗi loại tin có viewType riêng (hằng số VT_... bên dưới). Số lẻ = tin mình gửi, số chẵn = tin nhận.
 *  - Mọi ViewHolder kế thừa BaseHolder và cài đặt bind(message, isMine, showAvatar).
 *    Trước khi bind, adapter đã điền sẵn groupPosition / showTimeHeader – holder dùng
 *    bubbleBackground(...), bindTimeHeader(...), statusFor(...) để có cùng kiểu Messenger.
 *  - Người 3 thêm holder cho ảnh / video / file / audio / cuộc gọi vào onCreateViewHolder (chỗ đánh dấu TODO).
 */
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
    public static final int VT_TYPING = 99;

    /** Vị trí của tin trong một nhóm tin liên tiếp cùng người gửi. */
    public static final int GROUP_SINGLE = 0;
    public static final int GROUP_FIRST = 1;
    public static final int GROUP_MIDDLE = 2;
    public static final int GROUP_LAST = 3;

    /** Cách nhau hơn 15 phút → hiện giờ ở giữa màn hình và bắt đầu nhóm mới (giống Messenger). */
    private static final long TIME_HEADER_GAP_MS = 15 * 60 * 1000L;

    /** Lớp cha của mọi ViewHolder tin nhắn. */
    public abstract static class BaseHolder extends RecyclerView.ViewHolder {
        /** GROUP_SINGLE / FIRST / MIDDLE / LAST – adapter điền trước khi gọi bind. */
        protected int groupPosition = GROUP_SINGLE;
        /** true nếu cần hiện giờ ở giữa màn hình phía trên tin này. */
        protected boolean showTimeHeader;

        public BaseHolder(@NonNull View itemView) { super(itemView); }

        /**
         * @param isMine     tin do mình gửi
         * @param showAvatar chỉ true với tin nhận cuối cùng trong một nhóm tin liên tiếp của cùng người
         */
        public abstract void bind(@NonNull Message message, boolean isMine, boolean showAvatar);
    }

    private final List<Message> messages = new ArrayList<>();
    private final String myUid;
    private User otherUser;
    /** Tin cuối cùng do mình gửi – chỉ tin này hiện trạng thái. */
    private Message lastMine;
    private Map<String, Long> deliveredAt = new HashMap<>();
    /** Các tin đang được bấm để xem giờ. */
    private final Set<String> expanded = new HashSet<>();
    private boolean otherTyping;

    public MessageAdapter(@NonNull String myUid) {
        this.myUid = myUid;
    }

    public void submitList(@Nullable List<Message> list) {
        messages.clear();
        if (list != null) messages.addAll(list);
        lastMine = null;
        for (int i = messages.size() - 1; i >= 0; i--) {
            if (isMine(messages.get(i))) { lastMine = messages.get(i); break; }
        }
        notifyDataSetChanged();
    }

    /** Người kia trong chat 1-1 – dùng để vẽ avatar nhỏ cạnh tin nhận, avatar "đã xem" và bong bóng đang nhập. */
    public void setOtherUser(@Nullable User user) {
        this.otherUser = user;
        notifyDataSetChanged();
    }

    /** uid → thời điểm máy người đó nhận tin (từ conversations/{id}.deliveredAt). */
    public void setDeliveredAt(@Nullable Map<String, Long> map) {
        this.deliveredAt = map != null ? map : new HashMap<>();
        if (lastMine != null) notifyDataSetChanged();
    }

    /** Hiện / ẩn bong bóng "đang nhập" ở cuối danh sách. */
    public void setOtherTyping(boolean typing) {
        if (otherTyping == typing) return;
        otherTyping = typing;
        if (typing) notifyItemInserted(messages.size());
        else notifyItemRemoved(messages.size());
    }

    public boolean isOtherTyping() { return otherTyping; }

    /** Số tin nhắn (không tính bong bóng đang nhập). */
    public int getMessageCount() { return messages.size(); }

    private boolean isMine(Message m) {
        return myUid.equals(m.getSenderId());
    }

    // ===================== TRẠNG THÁI TIN =====================

    /** true nếu tin đã được người khác xem. */
    public boolean isSeen(@NonNull Message m) {
        if (m.getSeenBy() == null) return false;
        for (String uid : m.getSeenBy()) {
            if (!myUid.equals(uid)) return true;
        }
        return false;
    }

    /**
     * Trạng thái chữ của tin mình gửi: chỉ trả về cho tin cuối cùng của mình và khi CHƯA được xem
     * (đã xem thì hiện avatar nhỏ thay cho chữ, giống Messenger). Các trường hợp khác trả về null.
     */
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

    /** true nếu cần hiện avatar "đã xem" dưới tin này (tin cuối của mình và đã được xem). */
    public boolean showSeenAvatar(@NonNull Message m) {
        return m == lastMine && isSeen(m);
    }

    // ===================== VIEW TYPE =====================

    @Override
    public int getItemViewType(int position) {
        if (position >= messages.size()) return VT_TYPING;
        Message m = messages.get(position);
        boolean mine = isMine(m);
        String type = m.getType() != null ? m.getType() : Constants.MSG_TYPE_TEXT;
        switch (type) {
            case Constants.MSG_TYPE_IMAGE: return mine ? VT_IMAGE_SENT : VT_IMAGE_RECEIVED;
            case Constants.MSG_TYPE_VIDEO: return mine ? VT_VIDEO_SENT : VT_VIDEO_RECEIVED;
            case Constants.MSG_TYPE_FILE:  return mine ? VT_FILE_SENT : VT_FILE_RECEIVED;
            case Constants.MSG_TYPE_AUDIO: return mine ? VT_AUDIO_SENT : VT_AUDIO_RECEIVED;
            case Constants.MSG_TYPE_CALL:  return mine ? VT_CALL_SENT : VT_CALL_RECEIVED;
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

            // Hình ảnh
            case VT_IMAGE_SENT:
            case VT_IMAGE_RECEIVED:

                // Video
            case VT_VIDEO_SENT:
            case VT_VIDEO_RECEIVED:

                // File
            case VT_FILE_SENT:
            case VT_FILE_RECEIVED:

                // Cuộc gọi
            case VT_CALL_SENT:
            case VT_CALL_RECEIVED:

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

        // Avatar nhỏ chỉ ở tin cuối của nhóm tin nhận; nếu người kia đang nhập ngay sau
        // tin cuối cùng thì avatar chuyển xuống bong bóng "đang nhập".
        boolean showAvatar = !mine && !joinNext
                && !(otherTyping && position == messages.size() - 1);
        h.bind(m, mine, showAvatar);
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

    // ===================== TIỆN ÍCH CHO HOLDER =====================

    /** Nội dung chữ của tin: tin chữ → text; loại khác → "[Hình ảnh]"...; tin đã thu hồi → thông báo. */
    private static CharSequence contentOf(@NonNull View view, @NonNull Message m) {
        if (m.isRecalled()) return view.getContext().getString(R.string.message_recalled);
        return ChatRepo.previewFor(view.getContext(), m);
    }

    private static float dp(@NonNull Context ctx, float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                ctx.getResources().getDisplayMetrics());
    }

    /**
     * Nền bong bóng bo góc kiểu Messenger: góc phía người gửi nhỏ lại khi nối với tin trên / dưới.
     * Người 3 dùng lại cho bong bóng ảnh / file.
     */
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

    /** Khoảng cách: 1dp giữa các tin cùng nhóm, 8dp giữa các nhóm. */
    private static void applyGroupSpacing(@NonNull View root, int groupPosition) {
        Context ctx = root.getContext();
        boolean firstOfGroup = groupPosition == GROUP_SINGLE || groupPosition == GROUP_FIRST;
        root.setPadding(root.getPaddingLeft(), (int) dp(ctx, firstOfGroup ? 8 : 1),
                root.getPaddingRight(), (int) dp(ctx, 1));
    }

    /** Giờ ở giữa màn hình phía trên tin. */
    public static void bindTimeHeader(@NonNull TextView tvHeader, boolean show, long createdAt) {
        tvHeader.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) tvHeader.setText(TimeUtils.formatHeaderTime(tvHeader.getContext(), createdAt));
    }

    /** Tin chỉ gồm 1–3 emoji (không có chữ) → hiện to như Messenger. */
    static boolean isEmojiOnly(@Nullable String text) {
        if (text == null) return false;
        String t = text.trim();
        if (t.isEmpty() || t.length() > 24) return false;
        int emoji = 0;
        for (int i = 0; i < t.length(); ) {
            int cp = t.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == 0x200D || cp == 0xFE0F || (cp >= 0x1F3FB && cp <= 0x1F3FF)) continue; // ký tự nối / tông da
            boolean isEmoji = (cp >= 0x1F000 && cp <= 0x1FAFF) || (cp >= 0x2600 && cp <= 0x27BF)
                    || (cp >= 0x2B00 && cp <= 0x2BFF) || cp == 0x2764;
            if (!isEmoji) return false;
            emoji++;
        }
        return emoji >= 1 && emoji <= 3;
    }

    /** Chữ + kiểu chữ + nền cho bong bóng tin chữ. */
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

    /** Bấm bong bóng: hiện / ẩn giờ của tin. Nhấn giữ: sao chép nội dung. */
    private void bindClicks(@NonNull TextView bubble, @NonNull Message m, @NonNull RecyclerView.ViewHolder holder) {
        bubble.setOnClickListener(v -> {
            String id = m.getMessageId();
            if (id == null) return;
            if (!expanded.remove(id)) expanded.add(id);
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) notifyItemChanged(pos);
        });
        bubble.setOnLongClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) v.getContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("message", contentOf(v, m)));
                Toast.makeText(v.getContext(), R.string.message_copied, Toast.LENGTH_SHORT).show();
            }
            return true;
        });
    }

    private boolean isExpanded(@NonNull Message m) {
        return m.getMessageId() != null && expanded.contains(m.getMessageId());
    }

    // ===================== TIN CHỮ – MÌNH GỬI =====================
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

            // Dòng dưới bong bóng: giờ (khi bấm) và/hoặc trạng thái (tin cuối của mình)
            String status = statusFor(itemView, m);
            String time = isExpanded(m) ? TimeUtils.formatMessageTime(m.getCreatedAt()) : null;
            String line = time != null && status != null ? time + " · " + status
                    : time != null ? time : status;
            b.tvTime.setVisibility(line != null ? View.VISIBLE : View.GONE);
            if (line != null) b.tvTime.setText(line);

            // Đã xem → avatar nhỏ của người kia (giống Messenger)
            boolean seen = showSeenAvatar(m);
            b.seenAvatarContainer.setVisibility(seen ? View.VISIBLE : View.GONE);
            if (seen) {
                String name = otherUser != null ? otherUser.getDisplayName() : null;
                String url = otherUser != null ? otherUser.getAvatarUrl() : null;
                AvatarUtils.bind(b.tvSeenInitial, b.imgSeenAvatar, name, url);
            }
        }
    }

    // ===================== TIN CHỮ – NHẬN =====================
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

            // Avatar nhỏ chỉ hiện ở tin cuối của mỗi nhóm; INVISIBLE (không phải GONE) để bong bóng thẳng hàng
            b.avatarContainer.setVisibility(showAvatar ? View.VISIBLE : View.INVISIBLE);
            if (showAvatar) {
                String name = otherUser != null ? otherUser.getDisplayName() : null;
                String url = otherUser != null ? otherUser.getAvatarUrl() : null;
                AvatarUtils.bind(b.tvAvatarInitial, b.imgAvatar, name, url);
            }
            // Tên người gửi – dùng cho chat nhóm (tuần 3)
            b.tvSenderName.setVisibility(View.GONE);
        }
    }

    // ===================== ĐANG NHẬP (3 CHẤM NHẢY) =====================
    class TypingHolder extends RecyclerView.ViewHolder {
        private final ItemMessageTypingBinding b;
        private final List<ObjectAnimator> animators = new ArrayList<>();

        TypingHolder(ItemMessageTypingBinding binding) {
            super(binding.getRoot());
            this.b = binding;
        }

        void bind() {
            String name = otherUser != null ? otherUser.getDisplayName() : null;
            String url = otherUser != null ? otherUser.getAvatarUrl() : null;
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

            // Khoảng cách giữa các tin nhắn
            applyGroupSpacing(itemView, groupPosition);

            // Thời gian phía trên tin nhắn
            bindTimeHeader(
                    b.tvTimeHeader,
                    showTimeHeader,
                    m.getCreatedAt()
            );

            // Tin gửi bên phải, tin nhận bên trái
            b.messageRow.setGravity(
                    isMine
                            ? Gravity.END | Gravity.BOTTOM
                            : Gravity.START | Gravity.BOTTOM
            );

            bindSenderAvatar(isMine, showAvatar);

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

                } else if (attachment == null
                        || !MediaFileUtils.isValidUrl(
                        attachment.getUrl()
                )) {

                    showFallback("Không tìm thấy nội dung đính kèm");

                } else if (Constants.MSG_TYPE_IMAGE.equals(type)) {

                    bindImage(attachment);

                } else if (Constants.MSG_TYPE_VIDEO.equals(type)) {

                    bindVideo(attachment);

                } else if (Constants.MSG_TYPE_FILE.equals(type)) {

                    bindFile(attachment);

                } else {

                    showFallback("Nội dung không được hỗ trợ");
                }
            }

            bindMessageStatus(m, isMine);

            // Nhấn giữ để hiện hoặc ẩn giờ gửi
            View.OnLongClickListener timeListener = v -> {

                String id = m.getMessageId();

                if (id == null) {
                    return false;
                }

                if (!expanded.remove(id)) {
                    expanded.add(id);
                }

                int position = getAdapterPosition();

                if (position != RecyclerView.NO_POSITION) {
                    notifyItemChanged(position);
                }

                return true;
            };

            b.imageCard.setOnLongClickListener(timeListener);
            b.imgMessage.setOnLongClickListener(timeListener);
            b.tvMediaTitle.setOnLongClickListener(timeListener);
        }

        private Attachment getAttachment(Message message) {

            List<Attachment> attachments =
                    message.getAttachments();

            if (attachments == null || attachments.isEmpty()) {
                return null;
            }

            return attachments.get(0);
        }

        // ===================== HIỂN THỊ ẢNH =====================

        private void bindImage(Attachment attachment) {

            b.imgMessage.setVisibility(View.VISIBLE);

            b.imgMessage.setContentDescription("Hình ảnh");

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

        // ===================== HIỂN THỊ VIDEO =====================

        private void bindVideo(Attachment attachment) {

            b.imgMessage.setVisibility(View.VISIBLE);

            b.imgMessage.setContentDescription("Video");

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
            b.btnMediaAction.setText("Phát video");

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

        // ===================== HIỂN THỊ FILE =====================

        private void bindFile(Attachment attachment) {

            b.imgMessage.setVisibility(View.GONE);

            b.tvMediaTitle.setVisibility(View.VISIBLE);

            b.tvMediaTitle.setText(
                    attachment.getFileName() != null
                            ? attachment.getFileName()
                            : "File đính kèm"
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

            b.btnMediaAction.setText("Mở file");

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

        // ===================== HIỂN THỊ CUỘC GỌI =====================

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
                            ? "Cuộc gọi video"
                            : "Cuộc gọi thoại"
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
                    isMine ? "Cuộc gọi đi" : "Cuộc gọi đến";

            String status = message.getCallStatus();

            String detail;

            if (Constants.CALL_STATUS_MISSED.equals(status)) {

                detail = "Cuộc gọi nhỡ";

            } else if (Constants.CALL_STATUS_BUSY.equals(status)) {

                detail = "Người nhận đang bận";

            } else if ("declined".equals(status)) {

                detail = "Đã từ chối";

            } else if ("cancelled".equals(status)) {

                detail = "Đã hủy";

            } else if (Constants.CALL_STATUS_ENDED.equals(status)) {

                detail = "Đã kết thúc";

                if (message.getCallDuration() > 0) {

                    detail += " · "
                            + MediaFileUtils.formatDuration(
                            message.getCallDuration()
                    );
                }

            } else {

                detail = "Không có thông tin trạng thái";
            }

            b.tvMediaDetail.setVisibility(View.VISIBLE);

            b.tvMediaDetail.setText(
                    direction + "\n" + detail
            );
        }

        // ===================== TẢI FILE =====================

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

        // ===================== THUMBNAIL VIDEO =====================

        private String getVideoThumbnailUrl(String videoUrl) {

            if (videoUrl == null
                    || !videoUrl.contains("/video/upload/")) {
                return videoUrl;
            }

            // Bỏ query string nếu có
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

        // ===================== AVATAR NGƯỜI GỬI =====================

        private void bindSenderAvatar(
                boolean isMine,
                boolean showAvatar
        ) {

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
                            otherUser != null
                                    ? otherUser.getDisplayName()
                                    : null,
                            otherUser != null
                                    ? otherUser.getAvatarUrl()
                                    : null
                    );
                }
            }
        }

        // ===================== TRẠNG THÁI TIN NHẮN =====================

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

            boolean seen =
                    isMine && showSeenAvatar(message);

            b.seenAvatarContainer.setVisibility(
                    seen ? View.VISIBLE : View.GONE
            );

            if (seen) {

                AvatarUtils.bind(
                        b.tvSeenInitial,
                        b.imgSeenAvatar,
                        otherUser != null
                                ? otherUser.getDisplayName()
                                : null,
                        otherUser != null
                                ? otherUser.getAvatarUrl()
                                : null
                );
            }
        }

        // ===================== NỘI DUNG KHÔNG TỒN TẠI =====================

        private void showFallback(String text) {

            b.imgMessage.setVisibility(View.GONE);

            b.tvImageFallback.setVisibility(View.VISIBLE);

            b.tvImageFallback.setText(text);
        }

        // ===================== RESET VIEW =====================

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
