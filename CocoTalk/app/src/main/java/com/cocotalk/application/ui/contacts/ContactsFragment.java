package com.cocotalk.application.ui.contacts;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.cocotalk.application.R;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.data.repository.FriendRepo;
import com.cocotalk.application.databinding.FragmentContactsBinding;
import com.cocotalk.application.ui.chat.ChatActivity;
import com.cocotalk.application.ui.search.SearchUserActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Collections;
import java.util.List;

public class ContactsFragment extends Fragment {
    private FragmentContactsBinding binding;
    private AuthRepo authRepo;
    private ContactsViewModel viewModel;
    private FriendRequestAdapter requestAdapter;
    private FriendAdapter friendAdapter;

    private List<FriendRepo.FriendItem> latestIncoming = Collections.emptyList();
    private List<FriendRepo.FriendItem> latestSent = Collections.emptyList();
    private List<FriendRepo.FriendItem> latestAccepted = Collections.emptyList();
    @Nullable
    private Runnable pendingPinAction;

    private final androidx.activity.result.ActivityResultLauncher<Intent> hiddenPinLauncher =
            registerForActivityResult(
                    new androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        Runnable action = pendingPinAction;
                        pendingPinAction = null;
                        if (result.getResultCode() == android.app.Activity.RESULT_OK && action != null && isAdded()) {
                            action.run();
                        }
                    }
            );

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentContactsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        authRepo = new AuthRepo();
        viewModel = new ViewModelProvider(this).get(ContactsViewModel.class);

        setupRecyclerViews();
        setupToolbarAndActions();
        observeViewModel();

        String currentUid = authRepo.getCurrentUid();
        if (currentUid != null) {
            viewModel.startListening(currentUid);
        }
    }

    private void setupToolbarAndActions() {
        binding.cardAddFriend.setOnClickListener(v -> openAddFriendScreen());

        binding.searchBar.setOnClickListener(v -> openSearchUserScreen());

        binding.toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_add_friend) {
                openAddFriendScreen();
                return true;
            }
            return false;
        });
    }

    private void setupRecyclerViews() {
        requestAdapter = new FriendRequestAdapter(new FriendRequestAdapter.OnRequestActionListener() {
            @Override
            public void onAccept(FriendRepo.FriendItem item) {
                String currentUid = authRepo.getCurrentUid();
                if (currentUid == null || getContext() == null) return;
                String friendName = item.getUser() != null && item.getUser().getDisplayName() != null
                        && !item.getUser().getDisplayName().trim().isEmpty()
                        ? item.getUser().getDisplayName().trim()
                        : getString(R.string.unknown_user);
                viewModel.acceptRequest(currentUid, item.getRequest().getFriendUid(), friendName, requireContext());
            }

            @Override
            public void onDeclineOrCancel(FriendRepo.FriendItem item, boolean isSentByMe) {
                String currentUid = authRepo.getCurrentUid();
                if (currentUid == null) return;
                viewModel.declineOrCancelRequest(currentUid, item.getRequest().getFriendUid(), isSentByMe);
            }
        });

        friendAdapter = new FriendAdapter();
        friendAdapter.setOnFriendClickListener(new FriendAdapter.OnFriendClickListener() {
            @Override
            public void onChatClick(User user, String displayName) {
                String myUid = authRepo.getCurrentUid();
                if (myUid == null || getContext() == null || user.getUid() == null) return;
                openDirectChatRespectingHidden(myUid, user, displayName);
            }

            @Override
            public void onLongClick(FriendRepo.FriendItem item, String displayName) {
                showFriendOptionsDialog(item, displayName);
            }
        });

        binding.rvFriendRequests.setAdapter(requestAdapter);
        binding.rvFriends.setAdapter(friendAdapter);
    }

    private void observeViewModel() {
        viewModel.getIncomingRequests().observe(getViewLifecycleOwner(), list -> {
            latestIncoming = list != null ? list : Collections.emptyList();
            renderLists();
        });

        viewModel.getSentRequests().observe(getViewLifecycleOwner(), list -> {
            latestSent = list != null ? list : Collections.emptyList();
            renderLists();
        });

        viewModel.getAcceptedFriends().observe(getViewLifecycleOwner(), list -> {
            latestAccepted = list != null ? list : Collections.emptyList();
            renderLists();
        });

        viewModel.getToastMessageRes().observe(getViewLifecycleOwner(), msgRes -> {
            if (msgRes != null && getContext() != null) {
                Toast.makeText(getContext(), msgRes, Toast.LENGTH_SHORT).show();
                viewModel.clearToast();
            }
        });

        viewModel.getToastMessageText().observe(getViewLifecycleOwner(), msgText -> {
            if (msgText != null && !msgText.isEmpty() && getContext() != null) {
                Toast.makeText(getContext(), msgText, Toast.LENGTH_LONG).show();
                viewModel.clearToastText();
            }
        });

        viewModel.getErrorMessage().observe(getViewLifecycleOwner(), message -> {
            if (message != null && !message.isEmpty() && getContext() != null) {
                if (authRepo.getCurrentUid() != null) {
                    Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
                }
                viewModel.clearError();
            }
        });
    }

    private void renderLists() {
        if (binding == null || getContext() == null) return;

        int totalRequests = latestIncoming.size() + latestSent.size();
        boolean hasRequests = totalRequests > 0;
        boolean hasFriends = !latestAccepted.isEmpty();

        binding.tvRequestsTitle.setVisibility(hasRequests ? View.VISIBLE : View.GONE);
        binding.rvFriendRequests.setVisibility(hasRequests ? View.VISIBLE : View.GONE);
        if (hasRequests) {
            binding.tvRequestsTitle.setText(getString(R.string.section_friend_requests) + " (" + totalRequests + ")");
        }
        requestAdapter.setRequests(latestIncoming, latestSent);

        binding.dividerRequests.setVisibility(hasRequests && hasFriends ? View.VISIBLE : View.GONE);

        binding.tvFriendsTitle.setVisibility(hasFriends ? View.VISIBLE : View.GONE);
        binding.rvFriends.setVisibility(hasFriends ? View.VISIBLE : View.GONE);
        if (hasFriends) {
            binding.tvFriendsTitle.setText(getString(R.string.section_friends) + " (" + latestAccepted.size() + ")");
        }
        friendAdapter.setFriends(latestAccepted);

        boolean isAllEmpty = !hasRequests && !hasFriends;
        binding.tvPlaceholder.setVisibility(isAllEmpty ? View.VISIBLE : View.GONE);
    }

    private void openDirectChatRespectingHidden(@NonNull String myUid,
                                                @NonNull User user,
                                                @NonNull String displayName) {
        if (getContext() == null || user.getUid() == null) return;
        String convId = com.cocotalk.application.data.repository.ChatRepo
                .directConversationId(myUid, user.getUid());
        if (com.cocotalk.application.utils.ChatVisibilityHelper.isHidden(requireContext(), myUid, convId)) {
            pendingPinAction = () -> ChatActivity.startDirect(
                    requireContext(), myUid, user.getUid(), displayName, user.getAvatarUrl());
            hiddenPinLauncher.launch(
                    com.cocotalk.application.ui.settings.PinLockActivity
                            .createHiddenVerifyIntent(requireContext(), myUid));
        } else {
            ChatActivity.startDirect(requireContext(), myUid, user.getUid(), displayName, user.getAvatarUrl());
        }
    }

    private void showFriendOptionsDialog(@NonNull FriendRepo.FriendItem item, @NonNull String displayName) {
        if (getContext() == null) return;
        String[] options = new String[]{
                getString(R.string.action_chat),
                getString(R.string.contacts_action_set_nickname),
                getString(R.string.contacts_action_block),
                getString(R.string.contacts_action_unfriend)
        };
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(displayName)
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        String myUid = authRepo.getCurrentUid();
                        User user = item.getUser();
                        if (myUid != null && user != null && user.getUid() != null) {
                            openDirectChatRespectingHidden(myUid, user, displayName);
                        }
                    } else if (which == 1) {
                        showNicknameDialog(item);
                    } else if (which == 2) {
                        confirmBlockUser(item, displayName);
                    } else if (which == 3) {
                        confirmUnfriend(item, displayName);
                    }
                })
                .show();
    }

    private void showNicknameDialog(@NonNull FriendRepo.FriendItem item) {
        if (getContext() == null) return;
        String currentNickname = item.getRequest().getNickname();
        String realName = item.getUser().getDisplayName() != null
                ? item.getUser().getDisplayName()
                : "";

        android.widget.EditText input = new android.widget.EditText(requireContext());
        input.setHint(getString(R.string.contacts_nickname_hint, realName));
        input.setSingleLine(true);
        if (currentNickname != null && !currentNickname.trim().isEmpty()) {
            input.setText(currentNickname.trim());
            input.setSelection(input.getText().length());
        }

        int padH = (int) (20 * getResources().getDisplayMetrics().density);
        int padV = (int) (8 * getResources().getDisplayMetrics().density);
        android.widget.FrameLayout container = new android.widget.FrameLayout(requireContext());
        container.setPadding(padH, padV, padH, padV);
        container.addView(input);

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.contacts_nickname_dialog_title)
                .setMessage(R.string.contacts_nickname_dialog_msg)
                .setView(container)
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.action_save, (dialog, which) -> {
                    String currentUid = authRepo.getCurrentUid();
                    if (currentUid != null) {
                        String newNick = input.getText() != null ? input.getText().toString().trim() : "";
                        viewModel.updateNickname(currentUid, item.getRequest().getFriendUid(), newNick);
                    }
                });

        if (currentNickname != null && !currentNickname.trim().isEmpty()) {
            builder.setNeutralButton(R.string.nickname_remove, (dialog, which) -> {
                String currentUid = authRepo.getCurrentUid();
                if (currentUid != null) {
                    viewModel.updateNickname(currentUid, item.getRequest().getFriendUid(), "");
                }
            });
        }
        builder.show();
    }

    private void confirmBlockUser(@NonNull FriendRepo.FriendItem item, @NonNull String displayName) {
        if (getContext() == null) return;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.contacts_block_confirm_title)
                .setMessage(getString(R.string.contacts_block_confirm_msg, displayName))
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.contacts_action_block, (dialog, which) -> {
                    String currentUid = authRepo.getCurrentUid();
                    if (currentUid != null) {
                        viewModel.blockUser(currentUid, item.getRequest().getFriendUid());
                    }
                })
                .show();
    }

    private void confirmUnfriend(@NonNull FriendRepo.FriendItem item, @NonNull String displayName) {
        if (getContext() == null) return;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.contacts_unfriend_confirm_title)
                .setMessage(getString(R.string.contacts_unfriend_confirm_msg, displayName))
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.contacts_action_unfriend, (dialog, which) -> {
                    String currentUid = authRepo.getCurrentUid();
                    if (currentUid != null) {
                        viewModel.unfriend(currentUid, item.getRequest().getFriendUid());
                    }
                })
                .show();
    }

    private void openAddFriendScreen() {
        if (getContext() == null) return;
        Intent intent = new Intent(getContext(), AddFriendActivity.class);
        startActivity(intent);
    }

    private void openSearchUserScreen() {
        if (getContext() == null) return;
        Intent intent = new Intent(getContext(), SearchUserActivity.class);
        startActivity(intent);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
