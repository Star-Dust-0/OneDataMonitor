/*
 * One UI 9 bottom navigation: the selection pill wraps the icon and its label as one
 * block, and it glides between slots. Everything else stays a plain
 * BottomNavigationView, so the navigation wiring in MainActivity is untouched.
 */
package com.drnoob.datamonitor.ui.widget;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.drnoob.datamonitor.R;
import com.google.android.material.bottomnavigation.BottomNavigationView;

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
