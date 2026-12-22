package com.cocotalk.application.ui.conversations;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.cocotalk.application.R;

final class ConversationMenu {

    private final Context context;
    private final LinearLayout root;
    @Nullable
    private PopupWindow popup;

    ConversationMenu(@NonNull Context context) {
        this.context = context;
        this.root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_filter_popup));
        root.setPadding(0, dp(6), 0, dp(6));
    }

    private int dp(int v) {
        return Math.round(v * context.getResources().getDisplayMetrics().density);
    }

    @NonNull
    ConversationMenu item(@NonNull CharSequence text, boolean danger, boolean submenu, @NonNull Runnable action) {
        return addRow(text, danger, submenu ? R.drawable.ic_chevron_right : 0, null, action);
    }

    @NonNull
    ConversationMenu checkItem(@NonNull CharSequence text, boolean checked, @NonNull Runnable action) {
        return addRow(text, false, checked ? R.drawable.ic_check : 0, null, action);
    }

    @NonNull
    ConversationMenu divider() {
        View line = new View(context);
        line.setBackgroundColor(ContextCompat.getColor(context, R.color.md_outline_variant));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1) / 2 + 1));
        lp.setMargins(dp(16), dp(4), dp(16), dp(4));
        root.addView(line, lp);
        return this;
    }

    private ConversationMenu addRow(@NonNull CharSequence text, boolean danger, int endIcon,
                                    @Nullable Drawable startIcon, @NonNull Runnable action) {
        TextView row = new TextView(context);
        row.setText(text);
        row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        row.setTextColor(ContextCompat.getColor(context, danger ? R.color.md_error : R.color.md_on_surface));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinHeight(dp(44));
        row.setPadding(dp(18), dp(8), dp(14), dp(8));
        row.setSingleLine(true);
        row.setEllipsize(android.text.TextUtils.TruncateAt.END);
        TypedValue outValue = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outValue, true);
        row.setBackgroundResource(outValue.resourceId);
        if (endIcon != 0) {
            Drawable icon = ContextCompat.getDrawable(context, endIcon);
            if (icon != null) {
                icon = icon.mutate();
                icon.setBounds(0, 0, dp(18), dp(18));
                icon.setTint(ContextCompat.getColor(context, R.color.md_on_surface_variant));
            }
            row.setCompoundDrawablesRelative(startIcon, null, icon, null);
        } else if (startIcon != null) {
            row.setCompoundDrawablesRelative(startIcon, null, null, null);
        }
        row.setOnClickListener(v -> {
            dismiss();
            action.run();
        });
        root.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return this;
    }

    void show(@NonNull View anchor) {
        popup = new PopupWindow(root, dp(250), ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setElevation(dp(8));
        popup.showAsDropDown(anchor, 0, 0, Gravity.END);
    }

    void dismiss() {
        if (popup != null && popup.isShowing()) popup.dismiss();
    }
}
