/*
 * One UI 9 pop-up: a card that rises from the bottom of the screen, scaling up
 * from 94 % while it fades in (340 ms), over a blurred backdrop on Android 12+.
 */
package com.drnoob.datamonitor.ui.widget;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.drnoob.datamonitor.R;

import java.util.ArrayList;
import java.util.List;

public class OneUiDialog {

    public interface OnOptionSelected {
        void onSelected(int index);
    }

    private final Context context;
    private final String title;
    private final String message;
    private final List<String> options = new ArrayList<>();
    private int checked = -1;
    private String negative, positive;
    private Runnable onNegative, onPositive;
    private OnOptionSelected onOptionSelected;
    private Dialog dialog;

    public OneUiDialog(Context context, String title) {
        this.context = context;
        this.title = title;
        this.message = null;
    }

    public OneUiDialog(Context context, String title, @Nullable String message) {
        this.context = context;
        this.title = title;
        this.message = message;
    }

    public OneUiDialog addOption(String label, boolean selected) {
        options.add(label);
        if (selected) checked = options.size() - 1;
        return this;
    }

    public OneUiDialog onOptionSelected(OnOptionSelected l) {
        this.onOptionSelected = l;
        return this;
    }

    public OneUiDialog setNegative(String label, Runnable action) {
        this.negative = label;
        this.onNegative = action;
        return this;
    }

    public OneUiDialog setPositive(String label, Runnable action) {
        this.positive = label;
        this.onPositive = action;
        return this;
    }

    public Dialog getDialog() { return dialog; }

    public void show() {
        dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        View root = LayoutInflater.from(context).inflate(R.layout.oneui_dialog, null);
        dialog.setContentView(root);

        TextView titleView = root.findViewById(R.id.oneui_dialog_title);
        titleView.setText(title);

        LinearLayout body = root.findViewById(R.id.oneui_dialog_body);
        if (message != null) {
            TextView m = new TextView(context);
            m.setText(message);
            m.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            m.setLineSpacing(0f, 1.15f);
            m.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            m.setTypeface(Typeface.create("sec", Typeface.NORMAL));
            body.addView(m);
        }
        for (int i = 0; i < options.size(); i++) {
            final int index = i;
            View row = LayoutInflater.from(context).inflate(R.layout.oneui_dialog_option, body, false);
            TextView text = row.findViewById(R.id.oneui_option_text);
            View radio = row.findViewById(R.id.oneui_option_radio);
            text.setText(options.get(i));
            radio.setBackgroundResource(i == checked
                    ? R.drawable.oneui_radio_on : R.drawable.oneui_radio_off);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i == 0) lp.topMargin = (int) (4 * context.getResources().getDisplayMetrics().density);
            row.setLayoutParams(lp);
            row.setOnClickListener(v -> {
                checked = index;
                for (int c = 0; c < body.getChildCount(); c++) {
                    View child = body.getChildAt(c);
                    View r = child.findViewById(R.id.oneui_option_radio);
                    if (r != null) {
                        r.setBackgroundResource(c == index
                                ? R.drawable.oneui_radio_on : R.drawable.oneui_radio_off);
                    }
                }
                if (onOptionSelected != null) onOptionSelected.onSelected(index);
            });
            body.addView(row);
        }

        LinearLayout buttons = root.findViewById(R.id.oneui_dialog_buttons);
        float d = context.getResources().getDisplayMetrics().density;
        if (negative != null) buttons.addView(button(negative, false, () -> {
            dismiss();
            if (onNegative != null) onNegative.run();
        }), weight());
        if (negative != null && positive != null) {
            View divider = new View(context);
            divider.setBackgroundColor(ContextCompat.getColor(context, R.color.oneui_divider));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams((int) d, (int) (18 * d));
            dlp.gravity = Gravity.CENTER_VERTICAL;
            buttons.addView(divider, dlp);
        }
        if (positive != null) buttons.addView(button(positive, true, () -> {
            dismiss();
            if (onPositive != null) onPositive.run();
        }), weight());
        if (buttons.getChildCount() == 0) buttons.setVisibility(View.GONE);

        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.dimAmount = 0.22f;
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setAttributes(lp);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                w.setBackgroundBlurRadius((int) (28 * d));
            }
            w.getDecorView().setPadding((int) (12 * d), 0, (int) (12 * d), (int) (12 * d));
        }

        dialog.show();

        root.setAlpha(0f);
        root.setScaleX(0.94f);
        root.setScaleY(0.94f);
        root.setTranslationY(root.getHeight() / 3f);
        root.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(340)
                .setInterpolator(new PathInterpolator(0.22f, 0.25f, 0f, 1f))
                .start();
    }

    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private TextView button(String label, boolean accent, Runnable action) {
        TextView t = new TextView(context);
        t.setText(label);
        t.setGravity(Gravity.CENTER);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        t.setTypeface(Typeface.create("sec", Typeface.BOLD));
        t.setTextColor(ContextCompat.getColor(context,
                accent ? R.color.primary : R.color.text_secondary));
        t.setBackground(ContextCompat.getDrawable(context, R.drawable.oneui_ripple_circle));
        t.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (40 * context.getResources().getDisplayMetrics().density)));
        t.setOnClickListener(v -> action.run());
        return t;
    }

    public void dismiss() {
        if (dialog == null || !dialog.isShowing()) return;
        View root = dialog.findViewById(R.id.oneui_dialog_card);
        if (root == null) {
            dialog.dismiss();
            return;
        }
        root.animate()
                .translationY(root.getHeight() / 3f)
                .alpha(0f)
                .setDuration(240)
                .setInterpolator(new PathInterpolator(0.22f, 0.25f, 0f, 1f))
                .withEndAction(dialog::dismiss)
                .start();
    }
}
