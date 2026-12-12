package com.cocotalk.application.ui.conversations;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.cocotalk.application.R;
import com.cocotalk.application.data.model.Conversation;
import com.cocotalk.application.data.model.ConversationLabel;
import com.cocotalk.application.data.model.FriendRequest;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.data.repository.ChatRepo;
import com.cocotalk.application.data.repository.FriendRepo;
import com.cocotalk.application.data.repository.LabelRepo;
import com.cocotalk.application.databinding.FragmentConversationsBinding;
import com.cocotalk.application.databinding.PopupConversationFilterBinding;
import com.cocotalk.application.ui.chat.ChatActivity;
import com.cocotalk.application.ui.group.CreateGroupActivity;
import com.cocotalk.application.ui.labels.ManageLabelsActivity;
import com.cocotalk.application.ui.settings.PinLockActivity;
import com.cocotalk.application.utils.ChatVisibilityHelper;
import com.cocotalk.application.utils.Constants;
import com.cocotalk.application.utils.SampleData;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Tab "Tin nhắn": danh sách cuộc trò chuyện realtime từ Firestore. */
public class ConversationsFragment extends Fragment {
    private static final String TAG = "ConversationsFragment";

    private FragmentConversationsBinding binding;
    private ConversationAdapter adapter;
    @Nullable
    private ConversationsViewModel viewModel;
    @Nullable
    private PopupWindow filterPopup;
    @Nullable
    private String myUid;
    @Nullable
    private Runnable pendingPinAction;

    private final ActivityResultLauncher<Intent> hiddenPinLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        Runnable action = pendingPinAction;
                        pendingPinAction = null;
                        if (result.getResultCode() == Activity.RESULT_OK && action != null && isAdded()) {
                            action.run();
                        }
                    }
            );

    @Override
    public void onResume() {
        super.onResume();
        refreshVisibilityState();
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentConversationsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        myUid = SampleData.ENABLED ? SampleData.MY_UID : new AuthRepo().getCurrentUid();

        adapter = new ConversationAdapter(myUid, (conversation, title, otherUid, avatarUrl) -> {
            if (myUid != null && ChatVisibilityHelper.isHidden(requireContext(), myUid, conversation.getId())) {
                promptVerifyHiddenPin(() ->
                        ChatActivity.start(requireContext(), conversation.getId(), conversation.getType(),
                                conversation.getMembers(), otherUid, title, avatarUrl));
            } else {
                ChatActivity.start(requireContext(), conversation.getId(), conversation.getType(),
                        conversation.getMembers(), otherUid, title, avatarUrl);
            }
        });
        binding.rvConversations.setAdapter(adapter);
        refreshVisibilityState();

        // Nhấn giữ một cuộc trò chuyện → ghim / bỏ ghim, gắn thẻ phân loại, chặn / bỏ chặn (chat 1-1)
        adapter.setOnConversationLongClickListener((conversation, pinned) -> {
            if (myUid == null || SampleData.ENABLED) return;
            boolean isGroup = Constants.CONVERSATION_TYPE_GROUP.equals(conversation.getType());
            String otherUid = isGroup ? null : ConversationsViewModel.otherMember(conversation, myUid);
            if (otherUid == null) {
                showConversationOptionsDialog(conversation, pinned, null, false);
                return;
            }
            new FriendRepo().getFriendRelation(myUid, otherUid, new FriendRepo.FriendRelationCallback() {
                @Override
                public void onResult(@Nullable FriendRequest relation) {
                    if (!isAdded()) return;
                    boolean blocked = relation != null
                            && Constants.FRIEND_STATUS_BLOCKED.equals(relation.getStatus());
                    showConversationOptionsDialog(conversation, pinned, otherUid, blocked);
                }

                @Override
                public void onError(String message) {
                    if (!isAdded()) return;
                    showConversationOptionsDialog(conversation, pinned, otherUid, false);
                }
            });
        });

        // Nút trên thanh tiêu đề: "+" tạo nhóm; biểu tượng nhóm lọc danh sách nhóm đang có; bộ lọc
        binding.toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_new_group) {
                CreateGroupActivity.startCreate(requireContext());
                return true;
            }
            if (item.getItemId() == R.id.action_groups) {
                if (viewModel != null) {
                    viewModel.setFilterGroupsOnly(!viewModel.isFilterGroupsOnly());
                    applyFilters();
                }
                return true;
            }
            if (item.getItemId() == R.id.action_filter) {
                showFilterPopup();
                return true;
            }
            return false;
        });

        // Tìm cuộc trò chuyện: lọc ngay khi gõ (theo tên bạn bè, tên nhóm, SĐT, tin nhắn cuối).
        // Khi xoay màn hình, EditText tự khôi phục chữ đã gõ -> TextWatcher lọc lại.
        binding.searchBar.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                String raw = s.toString();
                boolean pinMatch = myUid != null
                        && ChatVisibilityHelper.verifyHiddenPin(requireContext(), myUid, raw.trim());
                adapter.setQueryMatchesHiddenPin(pinMatch);
                adapter.filter(raw);
                updateEmptyState();
            }
        });
        binding.searchBar.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard();
                return true;
            }
            return false;
        });

        if (myUid == null) {
            binding.tvPlaceholder.setVisibility(View.VISIBLE);
            return;
        }

        binding.btnClearFilter.setOnClickListener(v -> {
            if (viewModel == null) return;
            viewModel.clearFilters();
            applyFilters();
        });

        viewModel = new ViewModelProvider(this).get(ConversationsViewModel.class);
        // Khôi phục bộ lọc đã chọn (VD sau khi xoay màn hình)
        applyFilters();
        viewModel.getConversations().observe(getViewLifecycleOwner(), list -> {
            adapter.submitList(list);
            updateEmptyState();
        });
        viewModel.getUsers().observe(getViewLifecycleOwner(), users -> {
            adapter.setUsers(users);
            updateEmptyState();
        });
        viewModel.getLabels().observe(getViewLifecycleOwner(), labels -> {
            adapter.setLabels(labels);
            // Thẻ đang lọc có thể vừa bị xóa / đổi tên → cập nhật tóm tắt bộ lọc
            applyFilters();
        });
        viewModel.getFriendUids().observe(getViewLifecycleOwner(), uids -> {
            adapter.setFriendUids(uids);
            updateEmptyState();
        });
        viewModel.getError().observe(getViewLifecycleOwner(), message -> {
            // Nếu thấy lỗi "requires an index" trong Logcat: bấm vào link trong lỗi để tạo index
            if (message != null) Log.e(TAG, "Lỗi tải danh sách chat: " + message);
        });
        ChatVisibilityHelper.getVisibilityVersion().observe(getViewLifecycleOwner(), v -> refreshVisibilityState());
        viewModel.start(myUid);
    }

    private static final int OPT_PIN = 0;
    private static final int OPT_LABEL = 1;
    private static final int OPT_HIDE = 2;
    private static final int OPT_BLOCK = 3;
    private static final int OPT_DELETE = 4;

    private void showConversationOptionsDialog(@NonNull Conversation conversation,
                                               boolean pinned,
                                               @Nullable String otherUid,
                                               boolean isBlocked) {
        if (getContext() == null || myUid == null) return;
        boolean isHidden = ChatVisibilityHelper.isHidden(requireContext(), myUid, conversation.getId());

        List<String> optionList = new ArrayList<>();
        List<Integer> actionIds = new ArrayList<>();

        optionList.add(getString(pinned ? R.string.action_unpin_conversation : R.string.action_pin_conversation));
        actionIds.add(OPT_PIN);

        optionList.add(getString(R.string.action_label_conversation));
        actionIds.add(OPT_LABEL);

        optionList.add(getString(isHidden ? R.string.action_unhide_conversation : R.string.action_hide_conversation));
        actionIds.add(OPT_HIDE);

        if (otherUid != null) {
            optionList.add(getString(isBlocked
                    ? R.string.conversations_action_unblock
                    : R.string.contacts_action_block));
            actionIds.add(OPT_BLOCK);
        }

        optionList.add(getString(R.string.action_delete_conversation));
        actionIds.add(OPT_DELETE);

        String[] items = optionList.toArray(new String[0]);

        new AlertDialog.Builder(requireContext())
                .setItems(items, (dialog, which) -> {
                    int action = actionIds.get(which);
                    if (action == OPT_PIN) {
                        new ChatRepo().setConversationPinned(
                                conversation.getId(), myUid, !pinned, new ChatRepo.CompleteCallback() {
                                    @Override
                                    public void onSuccess() { }

                                    @Override
                                    public void onError(String message) {
                                        if (getContext() != null) {
                                            Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
                                        }
                                    }
                                });
                    } else if (action == OPT_LABEL) {
                        showLabelPicker(conversation);
                    } else if (action == OPT_HIDE) {
                        handleHideOrUnhide(conversation, isHidden);
                    } else if (action == OPT_BLOCK && otherUid != null) {
                        if (isBlocked) {
                            new FriendRepo().unblockUser(myUid, otherUid, new FriendRepo.CompleteCallback() {
                                @Override
                                public void onSuccess() {
                                    if (getContext() != null) {
                                        Toast.makeText(getContext(), R.string.msg_user_unblocked, Toast.LENGTH_SHORT).show();
                                    }
                                }

                                @Override
                                public void onError(String message) {
                                    if (getContext() != null && message != null) {
                                        Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
                                    }
                                }
                            });
                        } else {
                            String displayName = getString(R.string.unknown_user);
                            if (viewModel != null && viewModel.getUsers().getValue() != null) {
                                User u = viewModel.getUsers().getValue().get(otherUid);
                                if (u != null && u.getDisplayName() != null && !u.getDisplayName().trim().isEmpty()) {
                                    displayName = u.getDisplayName().trim();
                                }
                            }
                            new MaterialAlertDialogBuilder(requireContext())
                                    .setTitle(R.string.contacts_block_confirm_title)
                                    .setMessage(getString(R.string.contacts_block_confirm_msg, displayName))
                                    .setNegativeButton(R.string.btn_cancel, null)
                                    .setPositiveButton(R.string.contacts_action_block, (d, w) ->
                                            new FriendRepo().blockUser(myUid, otherUid, new FriendRepo.CompleteCallback() {
                                                @Override
                                                public void onSuccess() {
                                                    if (getContext() != null) {
                                                        Toast.makeText(getContext(), R.string.msg_user_blocked, Toast.LENGTH_SHORT).show();
                                                    }
                                                }

                                                @Override
                                                public void onError(String message) {
                                                    if (getContext() != null && message != null) {
                                                        Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
                                                    }
                                                }
                                            }))
                                    .show();
                        }
                    } else if (action == OPT_DELETE) {
                        confirmDeleteConversation(conversation);
                    }
                })
                .show();
    }

    private void refreshVisibilityState() {
        if (getContext() == null || adapter == null || myUid == null) return;
        adapter.setVisibilityState(
                ChatVisibilityHelper.getDeletedMap(requireContext(), myUid),
                ChatVisibilityHelper.getHiddenIds(requireContext(), myUid)
        );
        updateEmptyState();
    }

    private void confirmDeleteConversation(@NonNull Conversation conversation) {
        if (getContext() == null || myUid == null) return;
        String title = adapter.getDisplayTitle(conversation, requireContext());
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.delete_conversation_title)
                .setMessage(getString(R.string.delete_conversation_confirm_msg, title))
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.action_delete_conversation, (d, w) -> {
                    ChatVisibilityHelper.deleteConversation(requireContext(), myUid, conversation.getId());
                    refreshVisibilityState();
                    if (binding != null) {
                        Snackbar.make(binding.getRoot(), R.string.msg_conversation_deleted, Snackbar.LENGTH_LONG)
                                .setAction(R.string.action_undo, v -> {
                                    if (getContext() == null || myUid == null) return;
                                    ChatVisibilityHelper.restoreConversation(requireContext(), myUid, conversation.getId());
                                    refreshVisibilityState();
                                    Toast.makeText(getContext(), R.string.msg_conversation_restored, Toast.LENGTH_SHORT).show();
                                })
                                .show();
                    }
                })
                .show();
    }

    private void handleHideOrUnhide(@NonNull Conversation conversation, boolean currentlyHidden) {
        if (getContext() == null || myUid == null) return;
        if (currentlyHidden) {
            promptVerifyHiddenPin(() -> {
                ChatVisibilityHelper.unhideConversation(requireContext(), myUid, conversation.getId());
                refreshVisibilityState();
                Toast.makeText(getContext(), R.string.msg_conversation_unhidden, Toast.LENGTH_SHORT).show();
            });
            return;
        }
        if (!ChatVisibilityHelper.hasHiddenPin(requireContext(), myUid)) {
            promptCreateHiddenPin(() -> {
                ChatVisibilityHelper.hideConversation(requireContext(), myUid, conversation.getId());
                refreshVisibilityState();
                Toast.makeText(getContext(), R.string.msg_conversation_hidden, Toast.LENGTH_LONG).show();
            });
        } else {
            ChatVisibilityHelper.hideConversation(requireContext(), myUid, conversation.getId());
            refreshVisibilityState();
            Toast.makeText(getContext(), R.string.msg_conversation_hidden, Toast.LENGTH_LONG).show();
        }
    }

    private void promptCreateHiddenPin(@NonNull Runnable onPinCreated) {
        if (getContext() == null || myUid == null) return;
        pendingPinAction = onPinCreated;
        hiddenPinLauncher.launch(PinLockActivity.createHiddenSetupIntent(requireContext(), myUid));
    }

    private void promptVerifyHiddenPin(@NonNull Runnable onVerified) {
        if (getContext() == null || myUid == null) return;
        pendingPinAction = onVerified;
        hiddenPinLauncher.launch(PinLockActivity.createHiddenVerifyIntent(requireContext(), myUid));
    }

    /** Chưa có cuộc trò chuyện nào -> tvPlaceholder; có nhưng tìm / lọc không khớp -> tvNoResult. */
    private void updateEmptyState() {
        if (binding == null || adapter == null) return;
        boolean noData = adapter.getTotalCount() == 0;
        boolean filtering = adapter.isSearching() || adapter.hasActiveFilter();
        boolean noResult = !noData && filtering && adapter.getItemCount() == 0;
        binding.tvPlaceholder.setVisibility(noData ? View.VISIBLE : View.GONE);
        binding.tvNoResult.setVisibility(noResult ? View.VISIBLE : View.GONE);
        binding.tvNoResult.setText(adapter.hasActiveFilter()
                ? R.string.filter_no_result : R.string.search_no_result);
    }

    // ===================== Bộ lọc =====================

    /** Đẩy bộ lọc trong ViewModel xuống adapter, cập nhật thanh "Đang lọc" và màu nút lọc. */
    private void applyFilters() {
        if (binding == null || adapter == null || viewModel == null) return;
        adapter.setFilters(viewModel.isFilterUnreadOnly(), viewModel.getFilterLabelIds(),
                viewModel.isFilterStrangers(), viewModel.isFilterGroupsOnly());

        List<String> parts = new ArrayList<>();
        if (viewModel.isFilterGroupsOnly()) parts.add(getString(R.string.filter_groups));
        if (viewModel.isFilterUnreadOnly()) parts.add(getString(R.string.filter_unread));
        List<ConversationLabel> labels = viewModel.getLabels().getValue();
        if (labels != null) {
            for (ConversationLabel l : labels) {
                if (viewModel.getFilterLabelIds().contains(l.getId())) parts.add(l.getName());
            }
        }
        if (viewModel.isFilterStrangers()) parts.add(getString(R.string.filter_strangers_short));

        boolean active = !parts.isEmpty();
        boolean filterMenuActive = viewModel.isFilterUnreadOnly()
                || !viewModel.getFilterLabelIds().isEmpty()
                || viewModel.isFilterStrangers();
        binding.filterBar.setVisibility(active ? View.VISIBLE : View.GONE);
        if (active) {
            binding.tvFilterSummary.setText(getString(R.string.filter_active, String.join(" · ", parts)));
        }

        int primaryColor = ContextCompat.getColor(requireContext(), R.color.md_primary);
        int defaultColor = MaterialColors.getColor(binding.toolbar, androidx.appcompat.R.attr.colorControlNormal);

        android.view.MenuItem groupsItem = binding.toolbar.getMenu().findItem(R.id.action_groups);
        if (groupsItem != null && groupsItem.getIcon() != null) {
            Drawable icon = groupsItem.getIcon().mutate();
            icon.setTintList(ColorStateList.valueOf(viewModel.isFilterGroupsOnly() ? primaryColor : defaultColor));
            groupsItem.setIcon(icon);
        }

        android.view.MenuItem filterItem = binding.toolbar.getMenu().findItem(R.id.action_filter);
        if (filterItem != null && filterItem.getIcon() != null) {
            Drawable icon = filterItem.getIcon().mutate();
            // Đang lọc: tô màu chính; không lọc: trả về màu mặc định như các nút khác
            icon.setTintList(ColorStateList.valueOf(filterMenuActive ? primaryColor : defaultColor));
            filterItem.setIcon(icon);
        }
        updateEmptyState();
    }

    /** Menu lọc nổi ngay dưới nút lọc; mọi thay đổi áp dụng ngay, không cần bấm "Xong". */
    private void showFilterPopup() {
        if (viewModel == null || binding == null) return;
        if (filterPopup != null && filterPopup.isShowing()) {
            filterPopup.dismiss();
            return;
        }
        PopupConversationFilterBinding p = PopupConversationFilterBinding.inflate(getLayoutInflater());

        // Theo trạng thái
        p.rgStatus.check(viewModel.isFilterUnreadOnly() ? R.id.rbUnread : R.id.rbAll);
        p.rgStatus.setOnCheckedChangeListener((group, checkedId) -> {
            viewModel.setFilterUnreadOnly(checkedId == R.id.rbUnread);
            applyFilters();
        });

        // Theo thẻ phân loại: mỗi thẻ một ô tick, biểu tượng thẻ tô màu của thẻ
        List<ConversationLabel> labels = viewModel.getLabels().getValue();
        boolean hasLabels = labels != null && !labels.isEmpty();
        p.tvNoLabels.setVisibility(hasLabels ? View.GONE : View.VISIBLE);
        if (hasLabels) {
            int height = (int) (48 * getResources().getDisplayMetrics().density);
            int padding = (int) (8 * getResources().getDisplayMetrics().density);
            for (ConversationLabel label : labels) {
                MaterialCheckBox cb = new MaterialCheckBox(requireContext());
                cb.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height));
                cb.setPaddingRelative(padding, 0, 0, 0);
                cb.setText(label.getName());
                cb.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
                cb.setTextColor(ContextCompat.getColor(requireContext(), R.color.md_on_surface));
                Drawable tag = ContextCompat.getDrawable(requireContext(), R.drawable.ic_label);
                if (tag != null) {
                    tag = tag.mutate();
                    tag.setTint(ConversationAdapter.parseColor(label.getColor()));
                }
                cb.setCompoundDrawablesRelativeWithIntrinsicBounds(tag, null, null, null);
                cb.setCompoundDrawablePadding(padding + padding / 2);
                cb.setChecked(viewModel.getFilterLabelIds().contains(label.getId()));
                cb.setOnCheckedChangeListener((button, checked) -> {
                    if (checked) viewModel.getFilterLabelIds().add(label.getId());
                    else viewModel.getFilterLabelIds().remove(label.getId());
                    applyFilters();
                });
                p.labelContainer.addView(cb);
            }
        }
        p.cbStrangers.setChecked(viewModel.isFilterStrangers());
        p.cbStrangers.setOnCheckedChangeListener((button, checked) -> {
            viewModel.setFilterStrangers(checked);
            applyFilters();
        });

        PopupWindow popup = new PopupWindow(p.getRoot(),
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setElevation(8 * getResources().getDisplayMetrics().density);
        p.btnManageLabels.setOnClickListener(v -> {
            popup.dismiss();
            ManageLabelsActivity.start(requireContext());
        });

        // Danh sách thẻ dài: giới hạn chiều cao phần thẻ để menu vừa màn hình
        int maxScroll = (int) (getResources().getDisplayMetrics().heightPixels * 0.35f);
        p.scrollLabels.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        if (p.scrollLabels.getMeasuredHeight() > maxScroll) {
            p.scrollLabels.getLayoutParams().height = maxScroll;
        }

        View anchor = binding.toolbar.findViewById(R.id.action_filter);
        if (anchor != null) {
            popup.showAsDropDown(anchor, 0, 0, Gravity.END);
        } else {
            popup.showAsDropDown(binding.toolbar, 0, 0, Gravity.END);
        }
        filterPopup = popup;
    }

    /** Hộp thoại chọn thẻ cho một cuộc trò chuyện (tick nhiều thẻ). */
    private void showLabelPicker(@NonNull Conversation conversation) {
        if (viewModel == null || myUid == null) return;
        List<ConversationLabel> labels = viewModel.getLabels().getValue();
        if (labels == null || labels.isEmpty()) {
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.action_label_conversation)
                    .setMessage(R.string.label_none_yet)
                    .setNegativeButton(R.string.action_cancel, null)
                    .setPositiveButton(R.string.manage_labels, (d, w) ->
                            ManageLabelsActivity.start(requireContext()))
                    .show();
            return;
        }
        // Tên thẻ kèm chấm màu "● HỌC" để dễ nhận ra
        CharSequence[] names = new CharSequence[labels.size()];
        boolean[] checked = new boolean[labels.size()];
        for (int i = 0; i < labels.size(); i++) {
            ConversationLabel l = labels.get(i);
            SpannableString text = new SpannableString("\u25CF  " + (l.getName() != null ? l.getName() : ""));
            text.setSpan(new ForegroundColorSpan(ConversationAdapter.parseColor(l.getColor())),
                    0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            names[i] = text;
            checked[i] = l.contains(conversation.getId());
        }
        final String uid = myUid;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.action_label_conversation)
                .setMultiChoiceItems(names, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setNeutralButton(R.string.manage_labels, (d, w) -> ManageLabelsActivity.start(requireContext()))
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_save, (d, w) -> {
                    Set<String> selected = new HashSet<>();
                    for (int i = 0; i < labels.size(); i++) {
                        if (checked[i]) selected.add(labels.get(i).getId());
                    }
                    new LabelRepo().setConversationLabels(uid, conversation.getId(), labels, selected,
                            new LabelRepo.CompleteCallback() {
                                @Override
                                public void onSuccess() { }

                                @Override
                                public void onError(String message) {
                                    if (getContext() != null) {
                                        Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
                                    }
                                }
                            });
                })
                .show();
    }

    private void focusSearch() {
        binding.searchBar.requestFocus();
        InputMethodManager imm = (InputMethodManager)
                requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(binding.searchBar, InputMethodManager.SHOW_IMPLICIT);
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager)
                requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(binding.searchBar.getWindowToken(), 0);
        binding.searchBar.clearFocus();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (filterPopup != null) {
            filterPopup.dismiss();
            filterPopup = null;
        }
        binding = null;
    }
}
