package com.cocotalk.application.ui.group;

import android.content.Context;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.cocotalk.application.R;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Hộp thoại đặt / gỡ biệt danh cho một thành viên (dùng chung cho chat 1-1 và nhóm).
 * Biệt danh chỉ có hiệu lực trong một cuộc trò chuyện, ai trong cuộc chat cũng thấy.
 */
public final class NicknameDialog {

    /** Độ dài tối đa của biệt danh. */
    public static final int MAX_LENGTH = 40;

    public interface OnNicknameChosen {
        /** @param nickname biệt danh mới; chuỗi rỗng = gỡ biệt danh */
        void onChosen(@NonNull String nickname);
    }

    private NicknameDialog() { }

    /**
     * @param realName    tên thật của người được đặt (hiện trong gợi ý ô nhập)
     * @param currentNick biệt danh hiện tại; null nếu chưa có
     */
    public static void show(@NonNull Context context,
                            @NonNull String realName,
                            @Nullable String currentNick,
                            @NonNull OnNicknameChosen listener) {
        EditText input = new EditText(context);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MAX_LENGTH)});
        input.setSingleLine(true);
        input.setHint(context.getString(R.string.nickname_hint, realName));
        if (currentNick != null) {
            input.setText(currentNick);
            input.setSelection(input.getText().length());
        }
        FrameLayout container = new FrameLayout(context);
        int pad = (int) (20 * context.getResources().getDisplayMetrics().density);
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(input);

        boolean hasNick = currentNick != null && !currentNick.trim().isEmpty();
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.nickname_edit_title)
                .setMessage(R.string.nickname_edit_message)
                .setView(container)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_save, (d, w) -> {
                    String nick = input.getText().toString().trim();
                    String old = hasNick ? currentNick.trim() : "";
                    if (!nick.equals(old)) listener.onChosen(nick);
                });
        if (hasNick) {
            builder.setNeutralButton(R.string.nickname_remove, (d, w) -> listener.onChosen(""));
        }
        builder.show();
    }
}
