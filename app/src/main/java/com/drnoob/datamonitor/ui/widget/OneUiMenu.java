/*
 * One UI 9 overflow menu: grows from the top-right corner of its button
 * (scale 0.85 -> 1 over 240 ms) as a frosted card over a blurred backdrop.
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

import androidx.core.content.ContextCompat;

import com.drnoob.datamonitor.R;

public class OneUiMenu {

    public interface OnItemClick {
        void onClick(int index);
    }

    public static void show(Context context, View anchor, String[] items, OnItemClick listener) {
        float d = context.getResources().getDisplayMetrics().density;
        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        View card = LayoutInflater.from(context).inflate(R.layout.oneui_menu, null);
        dialog.setContentView(card);

        LinearLayout list = card.findViewById(R.id.oneui_menu_items);
        for (int i = 0; i < items.length; i++) {
            final int index = i;
            TextView t = (TextView) LayoutInflater.from(context)
                    .inflate(R.layout.oneui_menu_item, list, false);
            t.setText(items[i]);
            t.setTypeface(Typeface.create("sec", Typeface.NORMAL));
            t.setOnClickListener(v -> {
                dialog.dismiss();
                if (listener != null) listener.onClick(index);
            });
            list.addView(t);
        }

        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.TOP | Gravity.END);
            WindowManager.LayoutParams lp = w.getAttributes();
            int[] loc = new int[2];
            anchor.getLocationOnScreen(loc);
            int screenW = context.getResources().getDisplayMetrics().widthPixels;
            lp.x = (int) (16 * d);
            lp.y = Math.max(loc[1] - (int) (8 * d), (int) (24 * d));
            lp.dimAmount = 0.18f;
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setAttributes(lp);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                w.setBackgroundBlurRadius((int) (28 * d));
            }
        }

        dialog.show();

        card.setPivotX(card.getWidth());
        card.setPivotY(0f);
        card.setScaleX(0.85f);
        card.setScaleY(0.85f);
        card.setAlpha(0f);
        card.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(240)
                .setInterpolator(new PathInterpolator(0.22f, 0.25f, 0f, 1f))
                .start();
    }

    public static int sp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v,
                c.getResources().getDisplayMetrics());
    }
}
