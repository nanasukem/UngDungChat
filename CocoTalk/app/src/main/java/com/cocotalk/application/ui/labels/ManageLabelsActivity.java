package com.cocotalk.application.ui.labels;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.cocotalk.application.R;
import com.cocotalk.application.data.model.ConversationLabel;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.data.repository.LabelRepo;
import com.cocotalk.application.databinding.ActivityManageLabelsBinding;
import com.cocotalk.application.databinding.DialogEditLabelBinding;
import com.cocotalk.application.ui.conversations.ConversationAdapter;
import com.cocotalk.application.utils.Constants;
import com.cocotalk.application.utils.LocaleHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Quản lý thẻ phân loại (riêng của mình):
 *  - Xem danh sách thẻ + số cuộc trò chuyện đang gắn
 *  - Tạo thẻ mới, đổi tên / đổi màu, xóa thẻ
 * Gắn thẻ cho cuộc trò chuyện: nhấn giữ cuộc trò chuyện ở tab Tin nhắn → "Gắn thẻ phân loại".
 */
public class ManageLabelsActivity extends AppCompatActivity {

    private ActivityManageLabelsBinding binding;
    private final LabelRepo labelRepo = new LabelRepo();
    private ListenerRegistration registration;
    private LabelAdapter adapter;
    private String myUid;
    private final List<ConversationLabel> labels = new ArrayList<>();

    public static void start(@NonNull Context context) {
        context.startActivity(new Intent(context, ManageLabelsActivity.class));
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityManageLabelsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        myUid = new AuthRepo().getCurrentUid();
        if (myUid == null) {
            Toast.makeText(this, R.string.msg_not_logged_in, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        binding.toolbar.setNavigationOnClickListener(v -> finish());

        adapter = new LabelAdapter(new LabelAdapter.Listener() {
            @Override
            public void onEdit(@NonNull ConversationLabel label) {
                showEditDialog(label);
            }

            @Override
            public void onDelete(@NonNull ConversationLabel label) {
                confirmDelete(label);
            }
        });
        binding.rvLabels.setAdapter(adapter);
        binding.fabAddLabel.setOnClickListener(v -> showEditDialog(null));

        registration = labelRepo.listenLabels(myUid, new LabelRepo.LabelsCallback() {
            @Override
            public void onResult(@NonNull List<ConversationLabel> list) {
                labels.clear();
                labels.addAll(list);
                adapter.submitList(list);
                binding.tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onError(String message) {
                showError(message);
            }
        });
    }

    /** Hộp thoại tạo thẻ (label == null) hoặc sửa thẻ: nhập tên + chọn màu. */
    private void showEditDialog(@Nullable ConversationLabel label) {
        DialogEditLabelBinding d = DialogEditLabelBinding.inflate(LayoutInflater.from(this));
        d.etName.setFilters(new InputFilter[]{new InputFilter.LengthFilter(Constants.LABEL_NAME_MAX_LENGTH)});
        if (label != null && label.getName() != null) {
            d.etName.setText(label.getName());
            d.etName.setSelection(d.etName.length());
        }

        // Màu mặc định: màu hiện tại của thẻ, hoặc màu kế tiếp chưa dùng khi tạo mới
        final String[] selected = {label != null && label.getColor() != null
                ? label.getColor() : nextUnusedColor()};
        List<ImageView> swatches = new ArrayList<>();
        int size = getResources().getDimensionPixelSize(R.dimen.label_swatch_size);
        int margin = getResources().getDimensionPixelSize(R.dimen.label_swatch_margin);
        for (String color : Constants.LABEL_COLORS) {
            ImageView swatch = new ImageView(this);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = size;
            lp.height = size;
            lp.setMargins(margin, margin, margin, margin);
            swatch.setLayoutParams(lp);
            swatch.setBackgroundResource(R.drawable.bg_color_swatch);
            swatch.setBackgroundTintList(ColorStateList.valueOf(ConversationAdapter.parseColor(color)));
            swatch.setScaleType(ImageView.ScaleType.CENTER);
            swatch.setImageResource(R.drawable.ic_check);
            swatch.setImageTintList(ColorStateList.valueOf(0xFFFFFFFF));
            swatch.setTag(color);
            swatch.setContentDescription(getString(R.string.label_color));
            swatch.setOnClickListener(v -> {
                selected[0] = color;
                for (ImageView s : swatches) {
                    s.setImageAlpha(color.equalsIgnoreCase((String) s.getTag()) ? 255 : 0);
                }
            });
            swatch.setImageAlpha(color.equalsIgnoreCase(selected[0]) ? 255 : 0);
            swatches.add(swatch);
            d.colorContainer.addView(swatch);
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(label == null ? R.string.label_create : R.string.label_edit)
                .setView(d.getRoot())
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_save, null)
                .create();
        dialog.setOnShowListener(di -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = d.etName.getText() != null ? d.etName.getText().toString().trim() : "";
            if (name.isEmpty()) {
                d.tilName.setError(getString(R.string.label_name_required));
                return;
            }
            if (isDuplicateName(name, label)) {
                d.tilName.setError(getString(R.string.label_name_exists));
                return;
            }
            LabelRepo.CompleteCallback cb = new LabelRepo.CompleteCallback() {
                @Override
                public void onSuccess() { }

                @Override
                public void onError(String message) {
                    showError(message);
                }
            };
            if (label == null) {
                labelRepo.createLabel(myUid, name, selected[0], cb);
            } else {
                labelRepo.updateLabel(myUid, label.getId(), name, selected[0], cb);
            }
            dialog.dismiss();
        }));
        dialog.show();
    }

    private void confirmDelete(@NonNull ConversationLabel label) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.label_delete)
                .setMessage(getString(R.string.label_delete_confirm, label.getName()))
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_remove, (dialog, which) ->
                        labelRepo.deleteLabel(myUid, label.getId(), new LabelRepo.CompleteCallback() {
                            @Override
                            public void onSuccess() { }

                            @Override
                            public void onError(String message) {
                                showError(message);
                            }
                        }))
                .show();
    }

    /** Không cho 2 thẻ trùng tên (không phân biệt hoa thường). */
    private boolean isDuplicateName(@NonNull String name, @Nullable ConversationLabel editing) {
        String key = name.toLowerCase(Locale.ROOT);
        for (ConversationLabel l : labels) {
            if (editing != null && l.getId() != null && l.getId().equals(editing.getId())) continue;
            if (l.getName() != null && l.getName().trim().toLowerCase(Locale.ROOT).equals(key)) return true;
        }
        return false;
    }

    @NonNull
    private String nextUnusedColor() {
        for (String color : Constants.LABEL_COLORS) {
            boolean used = false;
            for (ConversationLabel l : labels) {
                if (color.equalsIgnoreCase(l.getColor())) {
                    used = true;
                    break;
                }
            }
            if (!used) return color;
        }
        return Constants.LABEL_COLORS[labels.size() % Constants.LABEL_COLORS.length];
    }

    private void showError(String message) {
        Toast.makeText(this, getString(R.string.group_action_failed, message), Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (registration != null) {
            registration.remove();
            registration = null;
        }
    }
}
