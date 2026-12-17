package com.drnoob.datamonitor.ui.widget;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.IdRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.animation.SeslAnimationUtils;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;

import com.drnoob.datamonitor.R;

import java.util.ArrayList;
import java.util.List;

/**
 * One UI 8 floating pill navigation bar built directly on tribalfs/oneui-design's floating bar
 * surface, pill selection indicator, pill touch ripple, and SESL SINE_IN_OUT_90 easing.
 *
 * Unlike subclassing BottomNavigationView, this never triggers SESL's docked-bar square item
 * ripple behind the oval selection pill.
 */
public class OneUiFloatingNavBar extends FrameLayout {

    public interface OnItemSelectedListener {
        boolean onItemSelected(@IdRes int itemId);
    }

    private static final long SLIDE_DURATION_MS = 280L;

    private static final class TabSpec {
        final int id;
        final LinearLayout container;
        final ImageView icon;
        final TextView label;

        TabSpec(int id, LinearLayout container, ImageView icon, TextView label) {
            this.id = id;
            this.container = container;
            this.icon = icon;
            this.label = label;
        }
    }

    private final View activePill;
    private final LinearLayout itemsRow;
    private final List<TabSpec> tabs = new ArrayList<>();
    private int selectedIndex = 0;
    private int lastAnimatedIndex = -1;
    private OnItemSelectedListener listener;

    public OneUiFloatingNavBar(@NonNull Context context) {
        this(context, null);
    }

    public OneUiFloatingNavBar(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public OneUiFloatingNavBar(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);

        setBackgroundResource(dev.oneuiproject.oneui.design.R.drawable.oui_des_floating_action_bar_layout_bg);
        setElevation(getResources().getDimension(
                dev.oneuiproject.oneui.design.R.dimen.oui_des_floating_action_bar_elevation));
        setClipToOutline(true);
        setClipChildren(true);

        int barHeight = dp(64);
        setMinimumHeight(barHeight);

        activePill = new View(context);
        activePill.setBackgroundResource(
                dev.oneuiproject.oneui.design.R.drawable.oui_des_floating_action_bar_selected_btn_bg);
        addView(activePill, new LayoutParams(0, LayoutParams.MATCH_PARENT));

        itemsRow = new LinearLayout(context);
        itemsRow.setOrientation(LinearLayout.HORIZONTAL);
        itemsRow.setGravity(Gravity.CENTER_VERTICAL);
        addView(itemsRow, new LayoutParams(LayoutParams.MATCH_PARENT, barHeight));

        addTab(R.id.bottom_menu_home, R.drawable.ic_home, R.string.home);
        addTab(R.id.bottom_menu_setup, R.drawable.ic_setup, R.string.setup);
        addTab(R.id.bottom_menu_app_data_usage, R.drawable.ic_app_data_usage, R.string.app_data_usage);
        addTab(R.id.bottom_menu_network_diagnostics, R.drawable.ic_diagnostics, R.string.network_diagnostics);

        updateTabStyles();
    }

    private void addTab(@IdRes int id, @DrawableRes int iconRes, @StringRes int labelRes) {
        Context context = getContext();
        final int index = tabs.size();

        LinearLayout item = new LinearLayout(context);
        item.setId(id);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setClickable(true);
        item.setFocusable(true);
        item.setPadding(dp(4), dp(6), dp(4), dp(6));
        item.setBackgroundResource(
                dev.oneuiproject.oneui.design.R.drawable.oui_des_floating_action_bar_unselected_ripple);

        ImageView icon = new ImageView(context);
        icon.setImageResource(iconRes);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(22), dp(22));
        item.addView(icon, iconLp);

        TextView label = new TextView(context);
        label.setText(labelRes);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelLp.topMargin = dp(2);
        item.addView(label, labelLp);

        LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        itemsRow.addView(item, itemLp);

        TabSpec spec = new TabSpec(id, item, icon, label);
        tabs.add(spec);

        item.setOnClickListener(v -> {
            if (listener != null) {
                if (listener.onItemSelected(id)) {
                    setSelectedIndex(index, true);
                }
            } else {
                setSelectedIndex(index, true);
            }
        });
    }

    public void setOnItemSelectedListener(@Nullable OnItemSelectedListener listener) {
        this.listener = listener;
    }

    @IdRes
    public int getSelectedItemId() {
        if (selectedIndex >= 0 && selectedIndex < tabs.size()) {
            return tabs.get(selectedIndex).id;
        }
        return R.id.bottom_menu_home;
    }

    public void setSelectedItemId(@IdRes int itemId) {
        int idx = indexOf(itemId);
        if (idx < 0) {
            return;
        }
        if (listener != null) {
            if (listener.onItemSelected(itemId)) {
                setSelectedIndex(idx, true);
            }
        } else {
            setSelectedIndex(idx, true);
        }
    }

    /** Syncs the visual selection pill without re-invoking the selection listener. */
    public void selectSilently(@IdRes int itemId) {
        int idx = indexOf(itemId);
        if (idx >= 0) {
            setSelectedIndex(idx, true);
        }
    }

    private int indexOf(@IdRes int itemId) {
        for (int i = 0; i < tabs.size(); i++) {
            if (tabs.get(i).id == itemId) {
                return i;
            }
        }
        return -1;
    }

    private void setSelectedIndex(int index, boolean animate) {
        if (index < 0 || index >= tabs.size()) {
            return;
        }
        selectedIndex = index;
        updateTabStyles();
        placePill(animate);
    }

    private void updateTabStyles() {
        int activeColor = ContextCompat.getColor(getContext(), R.color.text_primary);
        int inactiveColor = ContextCompat.getColor(getContext(), R.color.text_secondary);
        for (int i = 0; i < tabs.size(); i++) {
            TabSpec tab = tabs.get(i);
            boolean selected = (i == selectedIndex);
            int color = selected ? activeColor : inactiveColor;
            ImageViewCompat.setImageTintList(tab.icon, ColorStateList.valueOf(color));
            tab.label.setTextColor(color);
            tab.label.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
            tab.container.setSelected(selected);
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        placePill(false);
    }

    private void placePill(boolean animate) {
        int count = tabs.size();
        int width = getWidth();
        int height = getHeight();
        if (count == 0 || width == 0 || height == 0) {
            return;
        }
        int slotWidth = width / count;
        ViewGroup.LayoutParams lp = activePill.getLayoutParams();
        if (lp.width != slotWidth || lp.height != height) {
            lp.width = slotWidth;
            lp.height = height;
            activePill.setLayoutParams(lp);
        }

        boolean isRtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int visualIndex = isRtl ? (count - 1 - selectedIndex) : selectedIndex;
        float targetX = visualIndex * slotWidth;

        if (animate && lastAnimatedIndex != -1 && lastAnimatedIndex != selectedIndex) {
            ObjectAnimator anim = ObjectAnimator.ofFloat(activePill, "x", activePill.getX(), targetX);
            anim.setDuration(SLIDE_DURATION_MS);
            anim.setInterpolator(SeslAnimationUtils.SINE_IN_OUT_90);
            anim.start();
        } else {
            activePill.setX(targetX);
        }
        lastAnimatedIndex = selectedIndex;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
