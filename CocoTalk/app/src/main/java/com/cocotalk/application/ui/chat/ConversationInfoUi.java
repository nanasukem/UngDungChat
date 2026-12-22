package com.cocotalk.application.ui.chat;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.cocotalk.application.R;
import com.cocotalk.application.data.model.Conversation;
import com.cocotalk.application.data.model.ConversationLabel;
import com.cocotalk.application.data.model.Message;
import com.cocotalk.application.data.repository.ChatRepo;
import com.cocotalk.application.data.repository.LabelRepo;
import com.cocotalk.application.databinding.ItemInfoRowBinding;
import com.cocotalk.application.databinding.ViewInfoMediaBinding;
import com.cocotalk.application.ui.conversations.ConversationAdapter;
import com.cocotalk.application.ui.labels.ManageLabelsActivity;
import com.cocotalk.application.utils.ChatVisibilityHelper;
import com.cocotalk.application.utils.MuteHelper;
import com.cocotalk.application.utils.TimeUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ConversationInfoUi {

    public static final String EXTRA_RESULT_ACTION = "chat_info_action";
    public static final String EXTRA_MESSAGE_ID = "chat_info_message_id";
    public static final String ACTION_SEARCH = "search";
    public static final String ACTION_DELETED = "deleted";
    public static final String ACTION_JUMP = "jump";

    private ConversationInfoUi() { }

    public static void finishWith(@NonNull Activity activity, @NonNull String action, @Nullable String messageId) {
        Intent data = new Intent();
        data.putExtra(EXTRA_RESULT_ACTION, action);
        if (messageId != null) data.putExtra(EXTRA_MESSAGE_ID, messageId);
        activity.setResult(Activity.RESULT_OK, data);
        activity.finish();
    }

    public static void setupRow(@NonNull ItemInfoRowBinding row, int icon, @Nullable String title,
                                boolean chevron, @NonNull View.OnClickListener click) {
        row.imgRowIcon.setImageResource(icon);
        if (title != null) row.tvRowTitle.setText(title);
        row.imgRowChevron.setVisibility(chevron ? View.VISIBLE : View.GONE);
        row.getRoot().setOnClickListener(click);
    }

    public static void showSubtitle(@NonNull ItemInfoRowBinding row, @Nullable String text) {
        row.tvRowSubtitle.setVisibility(text != null ? View.VISIBLE : View.GONE);
        if (text != null) row.tvRowSubtitle.setText(text);
    }

    public static void makeDanger(@NonNull Context context, @NonNull ItemInfoRowBinding row) {
        int error = androidx.core.content.ContextCompat.getColor(context, R.color.md_error);
        row.tvRowTitle.setTextColor(error);
        row.imgRowIcon.setImageTintList(android.content.res.ColorStateList.valueOf(error));
    }

    public static void loadMedia(@NonNull Activity activity, @NonNull String myUid,
                                 @NonNull String conversationId, @NonNull MediaCallback callback) {
        long deletedAt = ChatVisibilityHelper.getDeletedAt(activity, myUid, conversationId);
        new ChatRepo().getMessagesOnce(conversationId, new ChatRepo.MessagesCallback() {
            @Override
            public void onResult(@NonNull List<Message> messages) {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                callback.onLoaded(SharedMedia.from(messages, deletedAt), messages);
            }

            @Override
            public void onError(String message) {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                callback.onLoaded(SharedMedia.from(null, 0L), new ArrayList<>());
            }
        });
    }

    public interface MediaCallback {
        void onLoaded(@NonNull SharedMedia media, @NonNull List<Message> allMessages);
    }

    public static void bindMedia(@NonNull Activity activity, @NonNull ViewInfoMediaBinding b,
                                 @NonNull String conversationId, @Nullable SharedMedia media) {
        View.OnClickListener openAll = v -> {
            int tab = SharedMedia.KIND_MEDIA;
            if (media != null && media.media.isEmpty()) {
                if (!media.files.isEmpty()) tab = SharedMedia.KIND_FILE;
                else if (!media.links.isEmpty()) tab = SharedMedia.KIND_LINK;
            }
            SharedMediaActivity.start(activity, conversationId, tab);
        };
        b.getRoot().setOnClickListener(openAll);
        b.btnMediaAll.setOnClickListener(openAll);

        ImageView[] tiles = {b.imgMedia1, b.imgMedia2, b.imgMedia3, b.imgMedia4};
        if (media == null) {
            b.mediaStrip.setVisibility(View.GONE);
            b.tvMediaSummary.setVisibility(View.VISIBLE);
            b.tvMediaSummary.setText(R.string.chat_info_loading);
            return;
        }
        boolean hasMedia = !media.media.isEmpty();
        b.mediaStrip.setVisibility(hasMedia ? View.VISIBLE : View.GONE);
        for (int i = 0; i < tiles.length; i++) {
            ImageView tile = tiles[i];
            if (i < media.media.size()) {
                SharedMedia.Item item = media.media.get(i);
                tile.setVisibility(View.VISIBLE);
                tile.setContentDescription(activity.getString(item.video ? R.string.cd_video : R.string.cd_image));
                Glide.with(tile).load(SharedMedia.thumbnailUrl(item)).centerCrop().into(tile);
                tile.setOnClickListener(v -> SharedMediaAdapter.open(activity, item));
            } else {
                tile.setVisibility(View.INVISIBLE);
                tile.setOnClickListener(null);
            }
        }
        int files = media.files.size();
        int links = media.links.size();
        if (!hasMedia && files == 0 && links == 0) {
            b.tvMediaSummary.setVisibility(View.VISIBLE);
            b.tvMediaSummary.setText(R.string.chat_info_media_empty);
        } else if (files > 0 || links > 0) {
            b.tvMediaSummary.setVisibility(View.VISIBLE);
            b.tvMediaSummary.setText(activity.getString(R.string.chat_info_media_summary, files, links));
        } else {
            b.tvMediaSummary.setVisibility(View.GONE);
        }
    }

    @NonNull
    public static String muteState(@NonNull Context context, @NonNull String conversationId) {
        long until = MuteHelper.getMutedUntil(context, conversationId);
        if (until == 0L) return context.getString(R.string.chat_info_notif_on);
        if (until == MuteHelper.FOREVER) return context.getString(R.string.chat_info_notif_off_forever);
        return context.getString(R.string.chat_info_notif_off_until, TimeUtils.formatHeaderTime(context, until));
    }

    public static void toggleMute(@NonNull Activity activity, @NonNull String conversationId,
                                  @NonNull Runnable onChanged) {
        if (MuteHelper.isMuted(activity, conversationId)) {
            MuteHelper.unmute(activity, conversationId);
            Toast.makeText(activity, R.string.msg_unmuted, Toast.LENGTH_SHORT).show();
            onChanged.run();
        } else {
            showMuteDialog(activity, conversationId, onChanged);
        }
    }

    public static void showMuteDialog(@NonNull Activity activity, @NonNull String conversationId,
                                      @NonNull Runnable onChanged) {
        boolean muted = MuteHelper.isMuted(activity, conversationId);
        List<String> items = new ArrayList<>();
        if (muted) items.add(activity.getString(R.string.chat_info_unmute));
        items.add(activity.getString(R.string.mute_1h));
        items.add(activity.getString(R.string.mute_4h));
        items.add(activity.getString(R.string.mute_until_8am));
        items.add(activity.getString(R.string.mute_forever));
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.mute_title)
                .setItems(items.toArray(new String[0]), (d, which) -> {
                    if (muted && which == 0) {
                        MuteHelper.unmute(activity, conversationId);
                        Toast.makeText(activity, R.string.msg_unmuted, Toast.LENGTH_SHORT).show();
                    } else {
                        MuteHelper.mute(activity, conversationId, muted ? which - 1 : which);
                        Toast.makeText(activity, R.string.msg_muted, Toast.LENGTH_SHORT).show();
                    }
                    onChanged.run();
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    public static boolean isPinned(@Nullable Conversation c, @NonNull String myUid) {
        return c != null && c.getPinnedBy() != null && c.getPinnedBy().contains(myUid);
    }

    @NonNull
    public static String sortState(@NonNull Context context, @NonNull String myUid, @NonNull String conversationId,
                                   @Nullable Conversation c, @NonNull List<ConversationLabel> labels) {
        List<String> parts = new ArrayList<>();
        if (isPinned(c, myUid)) parts.add(context.getString(R.string.chat_info_sort_pinned));
        for (ConversationLabel l : labels) {
            if (l.contains(conversationId) && l.getName() != null) parts.add(l.getName());
        }
        return parts.isEmpty() ? context.getString(R.string.chat_info_labels_none) : TextUtils.join(" · ", parts);
    }

    public static void showSortDialog(@NonNull Activity activity, @NonNull String myUid,
                                      @NonNull String conversationId, @Nullable Conversation c,
                                      @NonNull List<ConversationLabel> labels) {
        boolean pinned = isPinned(c, myUid);
        String[] items = {
                activity.getString(pinned ? R.string.action_unpin_conversation : R.string.action_pin_conversation),
                activity.getString(R.string.action_label_conversation),
                activity.getString(R.string.manage_labels)
        };
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.chat_info_sort)
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        if (c == null) {
                            Toast.makeText(activity, R.string.chat_info_need_message, Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (pinned) {
                            new ChatRepo().setConversationPinned(conversationId, myUid, false, toastOnError(activity));
                        } else {
                            pinConversation(activity, myUid, conversationId);
                        }
                    } else if (which == 1) {
                        showLabelPicker(activity, myUid, conversationId, labels);
                    } else {
                        ManageLabelsActivity.start(activity);
                    }
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    public static final int MAX_PINNED_CONVERSATIONS = 3;

    public static void pinConversation(@NonNull Activity activity, @NonNull String myUid,
                                       @NonNull String conversationId) {
        ChatRepo repo = new ChatRepo();
        repo.getMyPinnedConversations(myUid, new ChatRepo.ConversationsCallback() {
            @Override
            public void onResult(@NonNull List<Conversation> pinned) {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                List<Conversation> others = new ArrayList<>();
                for (Conversation c : pinned) {
                    if (!conversationId.equals(c.getId())) others.add(c);
                }
                if (others.size() < MAX_PINNED_CONVERSATIONS) {
                    repo.setConversationPinned(conversationId, myUid, true, toastOnError(activity));
                    return;
                }
                resolveNames(activity, myUid, others, names -> new MaterialAlertDialogBuilder(activity)
                        .setTitle(activity.getString(R.string.pinned_conv_limit_choose, MAX_PINNED_CONVERSATIONS))
                        .setItems(names, (d, which) -> {
                            repo.setConversationPinned(others.get(which).getId(), myUid, false, toastOnError(activity));
                            repo.setConversationPinned(conversationId, myUid, true, toastOnError(activity));
                            Toast.makeText(activity, R.string.pinned_conv_replaced, Toast.LENGTH_SHORT).show();
                        })
                        .setNegativeButton(R.string.action_cancel, null)
                        .show());
            }

            @Override
            public void onError(String message) {
                Toast.makeText(activity, activity.getString(R.string.group_action_failed, message),
                        Toast.LENGTH_LONG).show();
            }
        });
    }

    private interface NamesCallback {
        void onNames(@NonNull String[] names);
    }

    private static void resolveNames(@NonNull Activity activity, @NonNull String myUid,
                                     @NonNull List<Conversation> list, @NonNull NamesCallback cb) {
        String[] names = new String[list.size()];
        int[] remaining = {list.size()};
        Runnable done = () -> {
            if (--remaining[0] == 0 && !activity.isFinishing() && !activity.isDestroyed()) cb.onNames(names);
        };
        for (int i = 0; i < list.size(); i++) {
            Conversation c = list.get(i);
            final int idx = i;
            if (com.cocotalk.application.utils.Constants.CONVERSATION_TYPE_GROUP.equals(c.getType())) {
                names[idx] = c.getGroupName() != null && !c.getGroupName().trim().isEmpty()
                        ? c.getGroupName().trim() : activity.getString(R.string.action_new_group);
                done.run();
                continue;
            }
            String other = com.cocotalk.application.ui.conversations.ConversationsViewModel.otherMember(c, myUid);
            String nick = other != null ? c.nicknameOf(other) : null;
            if (nick != null && !nick.isEmpty() || other == null) {
                names[idx] = nick != null && !nick.isEmpty() ? nick : activity.getString(R.string.unknown_user);
                done.run();
                continue;
            }
            new com.cocotalk.application.data.repository.UserRepo().getUserByUid(other,
                    new com.cocotalk.application.data.repository.UserRepo.UserCallback() {
                        @Override
                        public void onResult(@Nullable com.cocotalk.application.data.model.User user) {
                            names[idx] = user != null && user.getDisplayName() != null
                                    && !user.getDisplayName().trim().isEmpty()
                                    ? user.getDisplayName().trim() : activity.getString(R.string.unknown_user);
                            done.run();
                        }

                        @Override
                        public void onError(String message) {
                            names[idx] = activity.getString(R.string.unknown_user);
                            done.run();
                        }
                    });
        }
    }

    public static void showAddToGroup(@NonNull Activity activity, @NonNull String myUid,
                                      @NonNull String otherUid, @NonNull String displayName) {
        com.cocotalk.application.data.repository.UserRepo userRepo =
                new com.cocotalk.application.data.repository.UserRepo();
        userRepo.getUserByUid(myUid, new com.cocotalk.application.data.repository.UserRepo.UserCallback() {
            @Override
            public void onResult(@Nullable com.cocotalk.application.data.model.User me) {
                String myName = me != null && me.getDisplayName() != null ? me.getDisplayName() : "";
                userRepo.getUserByUid(otherUid, new com.cocotalk.application.data.repository.UserRepo.UserCallback() {
                    @Override
                    public void onResult(@Nullable com.cocotalk.application.data.model.User other) {
                        String realName = other != null && other.getDisplayName() != null
                                && !other.getDisplayName().trim().isEmpty()
                                ? other.getDisplayName().trim() : displayName;
                        loadGroupsAndShow(activity, myUid, myName, otherUid, displayName, realName);
                    }

                    @Override
                    public void onError(String message) {
                        loadGroupsAndShow(activity, myUid, myName, otherUid, displayName, displayName);
                    }
                });
            }

            @Override
            public void onError(String message) {
                loadGroupsAndShow(activity, myUid, "", otherUid, displayName, displayName);
            }
        });
    }

    private static void loadGroupsAndShow(@NonNull Activity activity, @NonNull String myUid,
                                          @NonNull String myName, @NonNull String otherUid,
                                          @NonNull String name, @NonNull String realName) {
        new ChatRepo().getMyGroups(myUid, new ChatRepo.ConversationsCallback() {
            @Override
            public void onResult(@NonNull List<Conversation> groups) {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                List<Conversation> candidates = new ArrayList<>();
                for (Conversation g : groups) {
                    if (g.getMembers() == null || !g.getMembers().contains(otherUid)) candidates.add(g);
                }
                String[] items = new String[candidates.size() + 1];
                items[0] = activity.getString(R.string.chat_info_create_group_with, name);
                for (int i = 0; i < candidates.size(); i++) {
                    Conversation g = candidates.get(i);
                    items[i + 1] = g.getGroupName() != null && !g.getGroupName().trim().isEmpty()
                            ? g.getGroupName().trim() : activity.getString(R.string.action_new_group);
                }
                new MaterialAlertDialogBuilder(activity)
                        .setTitle(activity.getString(R.string.chat_info_add_to_group, name))
                        .setItems(items, (d, which) -> {
                            if (which == 0) {
                                com.cocotalk.application.ui.group.CreateGroupActivity.startCreateWith(activity, otherUid);
                                return;
                            }
                            Conversation g = candidates.get(which - 1);
                            String groupName = items[which];
                            new MaterialAlertDialogBuilder(activity)
                                    .setMessage(activity.getString(R.string.chat_info_add_to_group_confirm, name, groupName))
                                    .setNegativeButton(R.string.action_cancel, null)
                                    .setPositiveButton(R.string.group_add_button, (d2, w2) ->
                                            new com.cocotalk.application.data.repository.GroupRepo().addMembers(
                                                    g.getId(), myName,
                                                    java.util.Collections.singletonList(otherUid),
                                                    java.util.Collections.singletonList(realName),
                                                    new ChatRepo.CompleteCallback() {
                                                        @Override
                                                        public void onSuccess() {
                                                            Toast.makeText(activity, activity.getString(
                                                                    R.string.chat_info_added_to_group, name, groupName),
                                                                    Toast.LENGTH_SHORT).show();
                                                        }

                                                        @Override
                                                        public void onError(String message) {
                                                            Toast.makeText(activity, activity.getString(
                                                                    R.string.group_action_failed, message),
                                                                    Toast.LENGTH_LONG).show();
                                                        }
                                                    }))
                                    .show();
                        })
                        .setNegativeButton(R.string.action_cancel, null)
                        .show();
            }

            @Override
            public void onError(String message) {
                Toast.makeText(activity, activity.getString(R.string.group_action_failed, message),
                        Toast.LENGTH_LONG).show();
            }
        });
    }

    public static void showLabelPicker(@NonNull Activity activity, @NonNull String myUid,
                                       @NonNull String conversationId, @NonNull List<ConversationLabel> labels) {
        if (labels.isEmpty()) {
            new MaterialAlertDialogBuilder(activity)
                    .setTitle(R.string.action_label_conversation)
                    .setMessage(R.string.label_none_yet)
                    .setNegativeButton(R.string.action_cancel, null)
                    .setPositiveButton(R.string.manage_labels, (d, w) -> ManageLabelsActivity.start(activity))
                    .show();
            return;
        }
        final List<ConversationLabel> snapshot = new ArrayList<>(labels);
        CharSequence[] names = new CharSequence[snapshot.size()];
        boolean[] checked = new boolean[snapshot.size()];
        for (int i = 0; i < snapshot.size(); i++) {
            ConversationLabel l = snapshot.get(i);
            SpannableString text = new SpannableString("\u25CF  " + (l.getName() != null ? l.getName() : ""));
            text.setSpan(new ForegroundColorSpan(ConversationAdapter.parseColor(l.getColor())),
                    0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            names[i] = text;
            checked[i] = l.contains(conversationId);
        }
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.action_label_conversation)
                .setMultiChoiceItems(names, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setNeutralButton(R.string.manage_labels, (d, w) -> ManageLabelsActivity.start(activity))
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_save, (d, w) -> {
                    Set<String> selected = new HashSet<>();
                    for (int i = 0; i < snapshot.size(); i++) {
                        if (checked[i]) selected.add(snapshot.get(i).getId());
                    }
                    new LabelRepo().setConversationLabels(myUid, conversationId, snapshot, selected,
                            new LabelRepo.CompleteCallback() {
                                @Override
                                public void onSuccess() { }

                                @Override
                                public void onError(String message) {
                                    if (message != null) Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
                                }
                            });
                })
                .show();
    }

    public static void confirmDelete(@NonNull Activity activity, @NonNull String myUid,
                                     @NonNull String conversationId, @NonNull String displayName) {
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.delete_conversation_title)
                .setMessage(activity.getString(R.string.delete_conversation_confirm_msg, displayName))
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.action_delete_conversation, (d, w) -> {
                    ChatVisibilityHelper.deleteConversation(activity, myUid, conversationId);
                    ChatVisibilityHelper.setPendingUndoConversationId(conversationId);
                    finishWith(activity, ACTION_DELETED, null);
                })
                .show();
    }

    @NonNull
    public static ChatRepo.CompleteCallback toastOnError(@NonNull Context context) {
        return new ChatRepo.CompleteCallback() {
            @Override
            public void onSuccess() { }

            @Override
            public void onError(String message) {
                Toast.makeText(context, context.getString(R.string.group_action_failed, message),
                        Toast.LENGTH_LONG).show();
            }
        };
    }
}
