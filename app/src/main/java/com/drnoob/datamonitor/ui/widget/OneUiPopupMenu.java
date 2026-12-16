package com.drnoob.datamonitor.ui.widget;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.drnoob.datamonitor.R;

import java.util.ArrayList;
import java.util.List;

/**
 * The One UI overflow menu: a floating card of single-line rows, no leading icons, groups split
 * by a dotted hairline. Replaces both the Material popup and the library's GridMenuDialog for
 * toolbar menus.
 *
 * Every number here is measured off the reference menu at density 2.625: surface 681px wide
 * (259.4dp), right edge 29px (11dp) off the screen edge, item pitch 126px (48dp), label starts
 * 54px (20.6dp) inside the card.
 */
public class OneUiPopupMenu {

    public interface OnItemClickListener {
        void onItemClick(int itemId);
    }

    private static final float WIDTH_DP = 259.4f;
    private static final float ROW_HEIGHT_DP = 48f;
    private static final float TEXT_START_DP = 20.6f;
    private static final float EDGE_DP = 11f;
    private static final float TEXT_SIZE_SP = 16f;
    private static final float ELEVATION_DP = 8f;

    private final Context context;
    private final float density;
    private final LinearLayout column;
    private final PopupWindow window;
    private final List<Integer> ids = new ArrayList<>();
    private OnItemClickListener listener;

    public OneUiPopupMenu(Context context) {
        this.context = context;
        this.density = context.getResources().getDisplayMetrics().density;
        column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setBackgroundResource(R.drawable.oneui_popup_menu_bg);
        window = new PopupWindow(context);
        window.setContentView(column);
        window.setWidth(Math.round(WIDTH_DP * density));
        window.setHeight(ViewGroup.LayoutParams.WRAP_CONTENT);
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setOutsideTouchable(true);
        window.setFocusable(true);
        window.setElevation(ELEVATION_DP * density);
    }

    public OneUiPopupMenu add(int itemId, String title) {
        ids.add(itemId);
        TextView row = new TextView(context);
        row.setText(title);
        row.setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_SIZE_SP);
        row.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setSingleLine(true);
        row.setPadding(Math.round(TEXT_START_DP * density), 0, Math.round(16 * density), 0);
        row.setBackgroundResource(selectableBackground());
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(ROW_HEIGHT_DP * density)));
        final int id = itemId;
        row.setOnClickListener(v -> {
            window.dismiss();
            if (listener != null) {
                listener.onItemClick(id);
            }
        });
        column.addView(row);
        return this;
    }

    /** Splits the rows above from the rows below with the One UI dotted hairline. */
    public OneUiPopupMenu addGroupBreak() {
        View divider = new View(context);
        divider.setBackgroundResource(R.drawable.oneui_menu_divider);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(density));
        int inset = Math.round(TEXT_START_DP * density);
        params.setMarginStart(inset);
        params.setMarginEnd(inset);
        divider.setLayoutParams(params);
        column.addView(divider);
        return this;
    }

    public void setOnItemClickListener(OnItemClickListener listener) {
        this.listener = listener;
    }

    public void show(View anchor) {
        if (anchor == null) {
            return;
        }
        int[] location = new int[2];
        anchor.getLocationOnScreen(location);
        window.showAtLocation(anchor, Gravity.TOP | Gravity.END, Math.round(EDGE_DP * density),
                location[1] + anchor.getHeight());
    }

    private int selectableBackground() {
        TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true);
        return value.resourceId;
    }
}
