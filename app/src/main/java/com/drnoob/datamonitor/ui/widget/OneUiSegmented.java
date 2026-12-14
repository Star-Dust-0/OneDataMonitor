/*
 * One UI 9 segmented control: a pill track with a knob that glides between
 * options (320 ms, Samsung's easing) while the labels cross-fade.
 */
package com.drnoob.datamonitor.ui.widget;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.drnoob.datamonitor.R;

public class OneUiSegmented extends LinearLayout {

    public interface OnSelectListener {
        void onSelect(int index);
    }

    private static final long SLIDE_MS = 320L;

    private final PathInterpolator easing = new PathInterpolator(0.22f, 0.25f, 0f, 1f);
    private final View knob;
    private final LinearLayout row;
    private int selected = 0;
    private OnSelectListener listener;

    public OneUiSegmented(Context c) { this(c, null); }

    public OneUiSegmented(Context c, @Nullable AttributeSet a) {
        super(c, a);
        setOrientation(VERTICAL);
        setBackground(ContextCompat.getDrawable(c, R.drawable.oneui_segmented_track));
        float d = getResources().getDisplayMetrics().density;
        int pad = (int) (3 * d);
        setPadding(pad, pad, pad, pad);
        setMinimumHeight((int) (42 * d));

        knob = new View(c);
        knob.setBackground(ContextCompat.getDrawable(c, R.drawable.oneui_segmented_knob));

        row = new LinearLayout(c);
        row.setOrientation(HORIZONTAL);
        addView(knob, new LayoutParams(0, LayoutParams.MATCH_PARENT));
        addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    public void setOptions(String... options) {
        row.removeAllViews();
        for (int i = 0; i < options.length; i++) {
            final int index = i;
            TextView t = new TextView(getContext());
            t.setText(options[i]);
            t.setGravity(Gravity.CENTER);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            t.setTypeface(Typeface.create("sec", Typeface.BOLD));
            t.setSingleLine(true);
            t.setLayoutParams(new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
            t.setOnClickListener(v -> select(index, true));
            row.addView(t);
        }
        applyColors(false);
        requestLayout();
        post(this::layoutKnob);
    }

    public void select(int index, boolean notify) {
        if (index < 0 || index >= row.getChildCount()) return;
        selected = index;
        applyColors(true);
        layoutKnob();
        if (notify && listener != null) listener.onSelect(index);
    }

    public int getSelected() { return selected; }

    public void setOnSelectListener(OnSelectListener l) { this.listener = l; }

    private void applyColors(boolean animate) {
        int on = ContextCompat.getColor(getContext(), R.color.text_primary);
        int off = ContextCompat.getColor(getContext(), R.color.text_secondary);
        for (int i = 0; i < row.getChildCount(); i++) {
            TextView t = (TextView) row.getChildAt(i);
            int target = i == selected ? on : off;
            if (animate) {
                t.animate().alpha(1f).setDuration(200).start();
            }
            t.setTextColor(target);
        }
    }

    private void layoutKnob() {
        int w = row.getWidth();
        if (w == 0) return;
        int count = Math.max(1, row.getChildCount());
        int seg = w / count;
        LayoutParams lp = (LayoutParams) knob.getLayoutParams();
        lp.width = seg;
        lp.height = LayoutParams.MATCH_PARENT;
        knob.setLayoutParams(lp);

        ObjectAnimator anim = ObjectAnimator.ofFloat(knob, "translationX", knob.getTranslationX(), (float) seg * selected);
        anim.setDuration(SLIDE_MS);
        anim.setInterpolator(easing);
        anim.start();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (changed) {
            int w = row.getWidth();
            int count = Math.max(1, row.getChildCount());
            if (w > 0) {
                int seg = w / count;
                LayoutParams lp = (LayoutParams) knob.getLayoutParams();
                if (lp.width != seg) {
                    lp.width = seg;
                    knob.setLayoutParams(lp);
                }
                knob.setTranslationX((float) seg * selected);
            }
        }
    }
}
