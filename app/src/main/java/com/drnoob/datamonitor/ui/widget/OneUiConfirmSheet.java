/*
 * One UI confirmation dialog backed by SESL AlertDialog.Builder so every confirmation and action
 * prompt in the app uses genuine One UI dialog geometry, padding, dividers, and animations.
 */
package com.drnoob.datamonitor.ui.widget;

import android.content.Context;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import java.util.ArrayList;
import java.util.List;

public class OneUiConfirmSheet {

    private final Context context;
    private AlertDialog dialog;

    private String title;
    private String body;
    private String positiveLabel;
    private String negativeLabel;
    private Runnable onPositive;
    private Runnable onNegative;
    private Runnable onDismiss;
    private boolean cancelable = true;
    private final List<String> optionLabels = new ArrayList<>();
    private final List<Runnable> optionActions = new ArrayList<>();

    public OneUiConfirmSheet(Context context) {
        this.context = context;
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

    /** A stacked action option, mapped onto AlertDialog buttons/items. */
    public OneUiConfirmSheet addOption(String label, boolean accent, @Nullable Runnable action) {
        optionLabels.add(label);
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

    @Nullable
    public AlertDialog getDialog() {
        return dialog;
    }

    public OneUiConfirmSheet show() {
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        if (title != null && !title.isEmpty()) {
            builder.setTitle(title);
        }
        if (body != null && !body.isEmpty()) {
            builder.setMessage(body);
        }

        boolean hasFooter = negativeLabel != null || positiveLabel != null;
        if (!optionLabels.isEmpty()) {
            if (optionLabels.size() <= 3 && !hasFooter) {
                builder.setPositiveButton(optionLabels.get(0), (d, w) -> {
                    Runnable action = optionActions.get(0);
                    if (action != null) {
                        action.run();
                    }
                });
                if (optionLabels.size() >= 2) {
                    builder.setNeutralButton(optionLabels.get(1), (d, w) -> {
                        Runnable action = optionActions.get(1);
                        if (action != null) {
                            action.run();
                        }
                    });
                }
                if (optionLabels.size() == 3) {
                    builder.setNegativeButton(optionLabels.get(2), (d, w) -> {
                        Runnable action = optionActions.get(2);
                        if (action != null) {
                            action.run();
                        }
                    });
                }
            } else {
                CharSequence[] items = optionLabels.toArray(new CharSequence[0]);
                builder.setItems(items, (d, which) -> {
                    Runnable action = optionActions.get(which);
                    if (action != null) {
                        action.run();
                    }
                });
            }
        }

        if (negativeLabel != null) {
            builder.setNegativeButton(negativeLabel, (d, w) -> {
                if (onNegative != null) {
                    onNegative.run();
                }
            });
        }
        if (positiveLabel != null) {
            builder.setPositiveButton(positiveLabel, (d, w) -> {
                if (onPositive != null) {
                    onPositive.run();
                }
            });
        }

        boolean nothingToTap = !hasFooter && optionLabels.isEmpty();
        builder.setCancelable(cancelable || nothingToTap);
        if (onDismiss != null) {
            builder.setOnDismissListener(d -> onDismiss.run());
        }

        dialog = builder.create();
        dialog.show();
        return this;
    }

    public void dismiss() {
        if (dialog != null) {
            dialog.dismiss();
        }
    }
}
