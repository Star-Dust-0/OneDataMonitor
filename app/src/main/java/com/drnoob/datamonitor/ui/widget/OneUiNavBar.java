/*
 * One UI 9 bottom navigation: the selection pill wraps the icon and its label as one
 * block, and it glides between slots. Everything else stays a plain
 * BottomNavigationView, so the navigation wiring in MainActivity is untouched.
 */
package com.drnoob.datamonitor.ui.widget;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.drnoob.datamonitor.R;
import com.google.android.material.bottomnavigation.BottomNavigationView;

import java.util.ArrayList;
import java.util.List;

public class OneUiNavBar extends BottomNavigationView {

    private static final long SLIDE_MS = 320L;

    private final PathInterpolator easing = new PathInterpolator(0.22f, 0.25f, 0f, 1f);
    private final View pill;
    private int lastIndex = -1;

    public OneUiNavBar(Context context) {
        this(context, null);
    }

    public OneUiNavBar(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, com.google.android.material.R.attr.bottomNavigationStyle);
    }

    public OneUiNavBar(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);

        // The last word on this bar's height, and the only lever that decides it.
        //
        // The SESL BottomNavigationView's four-argument constructor ends by calling
        // setMinimumHeight(sesl_bottom_navigation_icon_mode_height) - 60dp in the branch this bar
        // takes - and that runs inside super(), after View's constructor has already read
        // android:minHeight from the layout. So the attribute loses, and layout_height is never
        // read either: the widget's onMeasure builds an EXACTLY spec from getSuggestedMinimumHeight
        // plus padding. That is why 80dp declared drew a 60dp bar and 63dp changed nothing.
        // Setting the minimum here, after super() has returned, is strictly later than the
        // override, so the drawn height becomes bottom_bar_height. Kept in the constructor rather
        // than an onMeasure override so the next person finds it where the override happens.
        setMinimumHeight(getResources().getDimensionPixelSize(R.dimen.bottom_bar_height));

        // SESL's NavigationBarView switches its own active indicator on as soon as
        // app:itemActiveIndicatorStyle is present, whatever size that style asks for
        // (NavigationBarView.java: "if (activeIndicatorStyleResId != 0)
        // setItemActiveIndicatorEnabled(true)"). With the style removed from the layout and the
        // library indicator off here, the capsule this class draws is the only selection
        // indicator on the bar.
        setItemActiveIndicatorEnabled(false);

        pill = new View(context);
        pill.setBackground(ContextCompat.getDrawable(context, R.drawable.oneui_nav_indicator));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(0, 0);
        // child 0 draws behind the menu items
        addView(pill, 0, lp);
    }

    @Override
    public void setSelectedItemId(int itemId) {
        super.setSelectedItemId(itemId);
        placePill(true);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        placePill(false);
        fitLabels();
    }

    /** The smallest label size this bar has needed so far, or 0 when nothing was shrunk yet. */
    private float fittedLabelSize = 0f;

    /**
     * "Diagnostics" is the longest of the four labels and the bar is 301dp wide, so on a 360dp
     * screen at a raised font scale it was the only one that ellipsised ("Diagnosti..."). The
     * labels shrink together, and only as far as the widest one needs, so the four stay the same
     * size and no label is ever cut. 8sp is the floor.
     */
    private void fitLabels() {
        List<TextView> labels = new ArrayList<>();
        collectLabels(this, labels);
        if (labels.isEmpty()) {
            return;
        }
        float scaledDensity = getResources().getDisplayMetrics().scaledDensity;
        float minSize = 8f * scaledDensity;
        float target = Float.MAX_VALUE;
        for (TextView label : labels) {
            CharSequence text = label.getText();
            if (text == null || text.length() == 0) {
                continue;
            }
            int available = label.getWidth() - label.getPaddingStart() - label.getPaddingEnd();
            if (available <= 0) {
                continue;
            }
            Paint paint = label.getPaint();
            float original = label.getTextSize();
            paint.setTextSize(original);
            if (paint.measureText(text.toString()) <= available) {
                continue;
            }
            float size = original;
            while (size > minSize && paint.measureText(text.toString()) > available) {
                size -= 0.25f * scaledDensity;
                paint.setTextSize(size);
            }
            paint.setTextSize(original);
            target = Math.min(target, size);
        }
        if (target == Float.MAX_VALUE && fittedLabelSize == 0f) {
            return;
        }
        if (fittedLabelSize != 0f) {
            target = Math.min(target, fittedLabelSize);
        }
        target = Math.max(target, minSize);
        fittedLabelSize = target;
        for (TextView label : labels) {
            label.setTextSize(TypedValue.COMPLEX_UNIT_PX, target);
        }
    }

    private static void collectLabels(View view, List<TextView> out) {
        if (view instanceof TextView) {
            out.add((TextView) view);
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                collectLabels(group.getChildAt(i), out);
            }
        }
    }

    private int selectedIndex() {
        int count = getMenu().size();
        for (int i = 0; i < count; i++) {
            if (getMenu().getItem(i).isChecked()) {
                return i;
            }
        }
        return 0;
    }

    private void placePill(boolean animate) {
        int count = getMenu().size();
        int width = getWidth();
        if (count == 0 || width == 0) {
            return;
        }
        float segment = (float) width / count;
        // Fixed capsule, not a fraction of the slot: these are the reference frame's own
        // numbers (72 x 51dp inside a 63dp bar, so 6dp of bar shows above and below it).
        int pillWidth = getResources().getDimensionPixelSize(R.dimen.nav_pill_width);
        int pillHeight = getResources().getDimensionPixelSize(R.dimen.nav_pill_height);

        ViewGroup.LayoutParams lp = pill.getLayoutParams();
        if (lp.width != pillWidth || lp.height != pillHeight) {
            lp.width = pillWidth;
            lp.height = pillHeight;
            pill.setLayoutParams(lp);
        }
        float targetX = segment * selectedIndex() + (segment - pillWidth) / 2f;
        float targetY = (getHeight() - pillHeight) / 2f;

        int index = selectedIndex();
        if (animate && lastIndex != index) {
            ObjectAnimator anim = ObjectAnimator.ofFloat(pill, "x", pill.getX(), targetX);
            anim.setDuration(SLIDE_MS);
            anim.setInterpolator(easing);
            anim.start();
        } else {
            pill.setX(targetX);
        }
        pill.setY(targetY);
        lastIndex = index;
    }
}
