package com.cocotalk.application.ui.search;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.cocotalk.application.R;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.databinding.ActivitySearchUserBinding;
import com.cocotalk.application.ui.chat.ChatActivity;
import com.cocotalk.application.utils.LocaleHelper;

import java.util.List;

/**
 * Màn hình Tìm kiếm người dùng theo tên hoặc số điện thoại (Người 1 – Tuần 4).
 */
public class SearchUserActivity extends AppCompatActivity {

    private static final long SEARCH_DEBOUNCE_MS = 300L;

    private ActivitySearchUserBinding binding;
    private SearchUserViewModel viewModel;
    private SearchUserAdapter adapter;
    private AuthRepo authRepo;

    private final Handler debounceHandler = new Handler(Looper.getMainLooper());
    @Nullable
    private Runnable pendingSearch;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivitySearchUserBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        authRepo = new AuthRepo();
        viewModel = new ViewModelProvider(this).get(SearchUserViewModel.class);

        setupRecyclerView();
        setupListeners();
        observeViewModel();

        String myUid = authRepo.getCurrentUid();
        if (myUid != null) {
            viewModel.startListeningRelations(myUid);
        }

        // Khôi phục từ khóa sau khi xoay màn hình hoặc tự động mở bàn phím lúc mới vào
        String savedQuery = viewModel.getCurrentQuery().getValue();
        if (savedQuery != null && !savedQuery.isEmpty()) {
            binding.edtSearch.setText(savedQuery);
            binding.edtSearch.setSelection(savedQuery.length());
            binding.btnClear.setVisibility(View.VISIBLE);
        } else {
            binding.edtSearch.requestFocus();
            binding.edtSearch.post(() -> {
                InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(binding.edtSearch, InputMethodManager.SHOW_IMPLICIT);
                }
            });
        }
    }

    private void setupRecyclerView() {
        adapter = new SearchUserAdapter(new SearchUserAdapter.OnSearchUserActionListener() {
            @Override
            public void onChatClick(@NonNull User user, @NonNull String displayName) {
                String myUid = authRepo.getCurrentUid();
                if (myUid == null || user.getUid() == null) return;
                ChatActivity.startDirect(SearchUserActivity.this, myUid, user.getUid(), displayName, user.getAvatarUrl());
            }

            @Override
            public void onSendRequest(@NonNull User user) {
                if (user.getUid() != null) {
                    viewModel.sendFriendRequest(user.getUid());
                }
            }

            @Override
            public void onCancelRequest(@NonNull User user) {
                if (user.getUid() != null) {
                    viewModel.cancelFriendRequest(user.getUid());
                }
            }

            @Override
            public void onAcceptRequest(@NonNull User user) {
                if (user.getUid() != null) {
                    viewModel.acceptFriendRequest(user.getUid(), user.getDisplayName());
                }
            }
        });
        binding.rvResults.setAdapter(adapter);
    }

    private void setupListeners() {
        binding.btnBack.setOnClickListener(v -> finish());

        binding.btnClear.setOnClickListener(v -> {
            binding.edtSearch.setText("");
            binding.edtSearch.requestFocus();
        });

        binding.edtSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }

            @Override
            public void afterTextChanged(Editable s) {
                String query = s != null ? s.toString() : "";
                binding.btnClear.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);

                if (pendingSearch != null) {
                    debounceHandler.removeCallbacks(pendingSearch);
                }
                pendingSearch = () -> viewModel.search(query);
                debounceHandler.postDelayed(pendingSearch, SEARCH_DEBOUNCE_MS);
            }
        });

        binding.edtSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                if (pendingSearch != null) {
                    debounceHandler.removeCallbacks(pendingSearch);
                }
                String query = binding.edtSearch.getText() != null
                        ? binding.edtSearch.getText().toString()
                        : "";
                viewModel.search(query);
                hideKeyboard();
                return true;
            }
            return false;
        });
    }

    private void observeViewModel() {
        viewModel.getIsLoading().observe(this, loading -> {
            boolean busy = Boolean.TRUE.equals(loading);
            binding.progressBar.setVisibility(busy ? View.VISIBLE : View.GONE);
            if (busy) {
                binding.layoutEmptyState.setVisibility(View.GONE);
            }
        });

        viewModel.getResults().observe(this, this::renderResults);

        viewModel.getToastMessageRes().observe(this, msgRes -> {
            if (msgRes != null) {
                Toast.makeText(this, msgRes, Toast.LENGTH_SHORT).show();
                viewModel.clearToast();
            }
        });

        viewModel.getErrorMessage().observe(this, error -> {
            if (error != null && !error.isEmpty()) {
                Toast.makeText(this, error, Toast.LENGTH_LONG).show();
                viewModel.clearError();
            }
        });
    }

    private void renderResults(List<SearchUserViewModel.SearchUserItem> items) {
        adapter.submitList(items);

        String query = viewModel.getCurrentQuery().getValue();
        boolean hasQuery = query != null && !query.trim().isEmpty();
        boolean isBusy = Boolean.TRUE.equals(viewModel.getIsLoading().getValue());

        if (!hasQuery) {
            binding.tvResultsHeader.setVisibility(View.GONE);
            binding.layoutEmptyState.setVisibility(View.VISIBLE);
            binding.tvEmptyMessage.setText(R.string.search_user_prompt);
            return;
        }

        if (items == null || items.isEmpty()) {
            binding.tvResultsHeader.setVisibility(View.GONE);
            if (!isBusy) {
                binding.layoutEmptyState.setVisibility(View.VISIBLE);
                binding.tvEmptyMessage.setText(getString(R.string.search_user_empty, query.trim()));
            }
        } else {
            binding.layoutEmptyState.setVisibility(View.GONE);
            binding.tvResultsHeader.setVisibility(View.VISIBLE);
            binding.tvResultsHeader.setText(getString(R.string.search_user_results_count, items.size()));
        }
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(binding.edtSearch.getWindowToken(), 0);
        }
        binding.edtSearch.clearFocus();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (pendingSearch != null) {
            debounceHandler.removeCallbacks(pendingSearch);
        }
    }
}
