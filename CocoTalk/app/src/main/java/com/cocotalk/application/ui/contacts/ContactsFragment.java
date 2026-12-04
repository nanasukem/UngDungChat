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

        binding.searchBar.setOnClickListener(v -> openAddFriendScreen());

        binding.toolbar.setOnMenuItemClickListener(item -> {
            int itemId = item.getItemId();
            if (itemId == R.id.action_add_friend || itemId == R.id.action_search) {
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
                if (currentUid == null) return;
                viewModel.acceptRequest(currentUid, item.getRequest().getFriendUid());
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
                ChatActivity.startDirect(requireContext(), myUid, user.getUid(), displayName, user.getAvatarUrl());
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

        viewModel.getErrorMessage().observe(getViewLifecycleOwner(), message -> {
            if (message != null && !message.isEmpty() && getContext() != null) {
                Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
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

    private void showFriendOptionsDialog(@NonNull FriendRepo.FriendItem item, @NonNull String displayName) {
        if (getContext() == null) return;
        String[] options = new String[]{
                getString(R.string.action_chat),
                getString(R.string.contacts_action_unfriend)
        };
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(displayName)
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        String myUid = authRepo.getCurrentUid();
                        User user = item.getUser();
                        if (myUid != null && user != null && user.getUid() != null) {
                            ChatActivity.startDirect(requireContext(), myUid, user.getUid(), displayName, user.getAvatarUrl());
                        }
                    } else if (which == 1) {
                        confirmUnfriend(item, displayName);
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

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
