/*
 * One UI confirmation sheet: title, optional body, cancel/confirm footer.
 * Every delete confirmation in the app uses this, so they all look the same.
 */
package com.drnoob.datamonitor.ui.widget;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;

import com.drnoob.datamonitor.R;
import com.google.android.material.bottomsheet.BottomSheetDialog;

public class OneUiConfirmSheet {

    private final Context context;
    private final BottomSheetDialog dialog;
    private final View root;

    private String title;
    private String body;
    private String positiveLabel;
    private String negativeLabel;
    private Runnable onPositive;
    private Runnable onNegative;
    private Runnable onDismiss;
    private boolean cancelable = true;
    private final java.util.List<String> optionLabels = new java.util.ArrayList<>();
    private final java.util.List<Runnable> optionActions = new java.util.ArrayList<>();
    private final java.util.List<Boolean> optionAccents = new java.util.ArrayList<>();

    public OneUiConfirmSheet(Context context) {
        this.context = context;
        this.dialog = new OneUiSheet(context);
        this.root = LayoutInflater.from(context).inflate(R.layout.layout_confirm_sheet, null);
    }

    public OneUiConfirmSheet setTitle(String title) {
        this.title = title;
        return this;
    }

    public OneUiConfirmSheet setBody(@Nullable String body) {
        this.body = body;
        return this;
    }

    public OneUiConfirmSheet setNegative(String label, @Nullable Runnable action) {
        this.negativeLabel = label;
        this.onNegative = action;
        return this;
    }

    public OneUiConfirmSheet setPositive(String label, @Nullable Runnable action) {
        this.positiveLabel = label;
        this.onPositive = action;
        return this;
    }

    /** A stacked full-width action row, for sheets that need more than two actions. */
    public OneUiConfirmSheet addOption(String label, boolean accent, @Nullable Runnable action) {
        optionLabels.add(label);
        optionAccents.add(accent);
        optionActions.add(action);
        return this;
    }

    public OneUiConfirmSheet setCancelable(boolean cancelable) {
        this.cancelable = cancelable;
        return this;
    }

    public OneUiConfirmSheet setOnDismiss(@Nullable Runnable action) {
        this.onDismiss = action;
        return this;
    }

    public BottomSheetDialog getDialog() {
        return dialog;
    }

    public OneUiConfirmSheet show() {
        TextView titleView = root.findViewById(R.id.confirm_title);
        titleView.setText(title);

        TextView bodyView = root.findViewById(R.id.confirm_body);
        if (body != null && !body.isEmpty()) {
            bodyView.setText(body);
            bodyView.setVisibility(View.VISIBLE);
        } else {
            bodyView.setVisibility(View.GONE);
        }

        android.widget.LinearLayout options = root.findViewById(R.id.confirm_options);
        for (int i = 0; i < optionLabels.size(); i++) {
            TextView row = (TextView) LayoutInflater.from(context)
                    .inflate(R.layout.layout_sheet_option_row, options, false);
            row.setText(optionLabels.get(i));
            row.setTextColor(androidx.core.content.ContextCompat.getColor(context,
                    optionAccents.get(i) ? R.color.primary : R.color.text_primary));
            final Runnable action = optionActions.get(i);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dialog.dismiss();
                    if (action != null) {
                        action.run();
                    }
                }
            });
            options.addView(row);
        }
        options.setVisibility(optionLabels.isEmpty() ? View.GONE : View.VISIBLE);

        ConstraintLayout footer = root.findViewById(R.id.footer);
        TextView cancel = footer.findViewById(R.id.cancel);
        TextView confirm = footer.findViewById(R.id.ok);

        boolean hasFooter = negativeLabel != null || positiveLabel != null;
        footer.setVisibility(hasFooter ? View.VISIBLE : View.GONE);

        if (negativeLabel != null) {
            cancel.setText(negativeLabel);
            cancel.setVisibility(View.VISIBLE);
            cancel.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dialog.cancel();
                    if (onNegative != null) {
                        onNegative.run();
                    }
                }
            });
        } else {
            // One button: no divider beside it, and it takes the row instead of its half.
            OneUiFooter.showOnly(footer, confirm);
        }

        if (positiveLabel != null) {
            confirm.setText(positiveLabel);
            confirm.setVisibility(View.VISIBLE);
            confirm.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dialog.dismiss();
                    if (onPositive != null) {
                        onPositive.run();
                    }
                }
            });
        } else {
            OneUiFooter.showOnly(footer, cancel);
        }

        // A sheet with no action row and no footer would trap the user: always let it close.
        boolean nothingToTap = !hasFooter && optionLabels.isEmpty();
        dialog.setCancelable(cancelable || nothingToTap);
        if (onDismiss != null) {
            dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
                @Override
                public void onDismiss(android.content.DialogInterface dialogInterface) {
                    onDismiss.run();
                }
            });
        }
        dialog.setContentView(root);
        dialog.show();
        return this;
    }

    public void dismiss() {
        dialog.dismiss();
    }
}
