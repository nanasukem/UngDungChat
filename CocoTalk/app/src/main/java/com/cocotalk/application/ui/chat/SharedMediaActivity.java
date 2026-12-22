package com.cocotalk.application.ui.chat;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.cocotalk.application.R;
import com.cocotalk.application.data.model.Message;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.data.repository.ChatRepo;
import com.cocotalk.application.databinding.ActivitySharedMediaBinding;
import com.cocotalk.application.utils.ChatVisibilityHelper;
import com.cocotalk.application.utils.LocaleHelper;
import com.google.android.material.tabs.TabLayout;

import java.util.List;

public class SharedMediaActivity extends AppCompatActivity {

    private static final String EXTRA_CONVERSATION_ID = "extra_conversation_id";
    private static final String EXTRA_TAB = "extra_tab";

    private ActivitySharedMediaBinding binding;
    private final SharedMediaAdapter adapter = new SharedMediaAdapter();
    @Nullable
    private SharedMedia data;
    private int currentTab;

    public static void start(@NonNull Context context, @NonNull String conversationId, int tab) {
        Intent intent = new Intent(context, SharedMediaActivity.class);
        intent.putExtra(EXTRA_CONVERSATION_ID, conversationId);
        intent.putExtra(EXTRA_TAB, tab);
        context.startActivity(intent);
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivitySharedMediaBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        String conversationId = getIntent().getStringExtra(EXTRA_CONVERSATION_ID);
        String myUid = new AuthRepo().getCurrentUid();
        if (conversationId == null || myUid == null) {
            finish();
            return;
        }

        binding.rvItems.setAdapter(adapter);
        binding.tabs.addTab(binding.tabs.newTab().setText(R.string.shared_tab_media));
        binding.tabs.addTab(binding.tabs.newTab().setText(R.string.shared_tab_files));
        binding.tabs.addTab(binding.tabs.newTab().setText(R.string.shared_tab_links));
        currentTab = getIntent().getIntExtra(EXTRA_TAB, SharedMedia.KIND_MEDIA);
        TabLayout.Tab initial = binding.tabs.getTabAt(currentTab);
        if (initial != null) initial.select();
        binding.tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                currentTab = tab.getPosition();
                render();
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) { }

            @Override
            public void onTabReselected(TabLayout.Tab tab) { }
        });
        render();

        long deletedAt = ChatVisibilityHelper.getDeletedAt(this, myUid, conversationId);
        new ChatRepo().getMessagesOnce(conversationId, new ChatRepo.MessagesCallback() {
            @Override
            public void onResult(@NonNull List<Message> messages) {
                if (isFinishing() || isDestroyed()) return;
                data = SharedMedia.from(messages, deletedAt);
                render();
            }

            @Override
            public void onError(String message) {
                if (isFinishing() || isDestroyed()) return;
                data = SharedMedia.from(null, 0L);
                render();
                if (message != null) Toast.makeText(SharedMediaActivity.this, message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void render() {
        boolean loading = data == null;
        binding.progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        if (currentTab == SharedMedia.KIND_MEDIA) {
            if (!(binding.rvItems.getLayoutManager() instanceof GridLayoutManager)) {
                binding.rvItems.setLayoutManager(new GridLayoutManager(this, 3));
            }
        } else if (binding.rvItems.getLayoutManager() == null
                || binding.rvItems.getLayoutManager() instanceof GridLayoutManager) {
            binding.rvItems.setLayoutManager(new LinearLayoutManager(this));
        }
        if (loading) {
            adapter.submitList(null);
            binding.tvEmpty.setVisibility(View.GONE);
            return;
        }
        List<SharedMedia.Item> list;
        int empty;
        if (currentTab == SharedMedia.KIND_FILE) {
            list = data.files;
            empty = R.string.shared_empty_files;
        } else if (currentTab == SharedMedia.KIND_LINK) {
            list = data.links;
            empty = R.string.shared_empty_links;
        } else {
            list = data.media;
            empty = R.string.shared_empty_media;
        }
        adapter.submitList(list);
        binding.tvEmpty.setText(empty);
        binding.tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
    }
}
