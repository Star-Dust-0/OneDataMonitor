/*
 * One UI 9 floating bottom bar: a translucent pill holding icon + label items,
 * with a selection pill that glides between slots (320 ms). The page scrolls
 * under it; a soft fade above the bar keeps text from colliding with it.
 */
package com.drnoob.datamonitor.ui.widget;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.drnoob.datamonitor.R;

public class OneUiBottomBar extends FrameLayout {

    public interface OnItemSelected {
        void onItemSelected(int index);
    }

    private static final long SLIDE_MS = 320L;

    private final PathInterpolator easing = new PathInterpolator(0.22f, 0.25f, 0f, 1f);
    private final LinearLayout row;
    private final View indicator;
    private int selected = 0;
    private int count = 0;
    private OnItemSelected listener;

    public OneUiBottomBar(Context c) { this(c, null); }

    public OneUiBottomBar(Context c, @Nullable AttributeSet a) {
        super(c, a);
        float d = getResources().getDisplayMetrics().density;

        setBackground(ContextCompat.getDrawable(c, R.drawable.oneui_nav_bg));
        setElevation(8 * d);

        indicator = new View(c);
        indicator.setBackground(ContextCompat.getDrawable(c, R.drawable.oneui_nav_indicator));
        LayoutParams ilp = new LayoutParams((int) (52 * d), (int) (44 * d));
        ilp.gravity = Gravity.CENTER_VERTICAL;
        addView(indicator, ilp);

        row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    public void setItems(String[] labels, int[] icons) {
        row.removeAllViews();
        count = Math.min(labels.length, icons.length);
        for (int i = 0; i < count; i++) {
            final int index = i;
            LinearLayout item = new LinearLayout(getContext());
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setLayoutParams(new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
            item.setBackground(ContextCompat.getDrawable(getContext(), R.drawable.oneui_ripple_circle));

            ImageView icon = new ImageView(getContext());
            int s = (int) (24 * getResources().getDisplayMetrics().density);
            icon.setLayoutParams(new LinearLayout.LayoutParams(s, s));
            icon.setImageResource(icons[i]);
            item.addView(icon);

            TextView label = new TextView(getContext());
            label.setText(labels[i]);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            label.setTypeface(Typeface.create("sec", Typeface.NORMAL));
            label.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            llp.topMargin = (int) (3 * getResources().getDisplayMetrics().density);
            label.setLayoutParams(llp);
            item.addView(label);

            item.setOnClickListener(v -> select(index, true));
            row.addView(item);
        }
        applyColors();
        requestLayout();
        post(this::placeIndicator);
    }

    public void select(int index, boolean notify) {
        if (index < 0 || index >= count) return;
        selected = index;
        applyColors();
        placeIndicator();
        if (notify && listener != null) listener.onItemSelected(index);
    }

    public int getSelected() { return selected; }

    public void setOnItemSelected(OnItemSelected l) { this.listener = l; }

    private void applyColors() {
        int on = ContextCompat.getColor(getContext(), R.color.primary);
        int off = ContextCompat.getColor(getContext(), R.color.text_secondary);
        for (int i = 0; i < row.getChildCount(); i++) {
            LinearLayout item = (LinearLayout) row.getChildAt(i);
            ImageView icon = (ImageView) item.getChildAt(0);
            TextView label = (TextView) item.getChildAt(1);
            int color = i == selected ? on : off;
            icon.setColorFilter(color);
            label.setTextColor(color);
        }
    }

    private void placeIndicator() {
        int w = row.getWidth();
        if (w == 0 || count == 0) return;
        float seg = (float) w / count;
        float d = getResources().getDisplayMetrics().density;
        float targetX = seg * selected + (seg - 52 * d) / 2f;

        ObjectAnimator anim = ObjectAnimator.ofFloat(indicator, "translationX", indicator.getTranslationX(), targetX);
        anim.setDuration(SLIDE_MS);
        anim.setInterpolator(easing);
        anim.start();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (changed && count > 0) {
            float d = getResources().getDisplayMetrics().density;
            float seg = (float) row.getWidth() / count;
            indicator.setTranslationX(seg * selected + (seg - 52 * d) / 2f);
        }
    }

    /** The soft fade that sits above the bar so scrolling content dissolves into it. */
    public static GradientDrawable fade(Context c) {
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{ContextCompat.getColor(c, R.color.background), 0x00FFFFFF});
        return g;
    }
}
