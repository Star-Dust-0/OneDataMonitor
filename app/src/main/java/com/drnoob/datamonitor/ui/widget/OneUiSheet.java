package com.drnoob.datamonitor.ui.widget;

import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;

/**
 * One UI dialog host backed directly by SESL {@link AlertDialog} (which inherits
 * {@code @style/OneUI.ThemeOverlay.AlertDialog(.Light)} from {@code OneUITheme}).
 *
 * This gives every custom-view dialog in the app genuine Samsung One UI bottom-anchored card
 * geometry, corner radius, margins, dim scrim, system inset clearance, and open/close animations.
 */
public class OneUiSheet extends AlertDialog {

    public OneUiSheet(@NonNull Context context) {
        super(context);
    }

    public OneUiSheet(@NonNull Context context, int themeResId) {
        super(context, themeResId);
    }

    @Override
    public void setContentView(@NonNull View view) {
        normalizeLegacySheetContent(view);
        setView(view);
    }

    /**
     * Legacy layouts originally built for BottomSheetDialog wrap their content in an inner card
     * with 12dp side margins, bottom_sheet_background, and zero top padding. Inside a native SESL
     * AlertDialog (which already draws the One UI rounded card and side margins), strip that
     * redundant inner card and ensure proper One UI top padding (24dp) so titles never hug the top
     * border.
     */
    private void normalizeLegacySheetContent(@NonNull View root) {
        float density = getContext().getResources().getDisplayMetrics().density;
        int topPad = Math.round(24f * density);
        int extraSidePad = 0;

        View target = root;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            if (group.getChildCount() == 1 && group.getChildAt(0) instanceof ViewGroup) {
                View inner = group.getChildAt(0);
                inner.setBackgroundColor(Color.TRANSPARENT);
                ViewGroup.LayoutParams lp = inner.getLayoutParams();
                if (lp instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) lp;
                    if (margins.getMarginStart() > 0 || margins.leftMargin > 0) {
                        extraSidePad = Math.round(12f * density);
                    }
                    margins.setMarginStart(0);
                    margins.setMarginEnd(0);
                    margins.leftMargin = 0;
                    margins.rightMargin = 0;
                    margins.topMargin = 0;
                    margins.bottomMargin = 0;
                    inner.setLayoutParams(margins);
                }
                target = inner;
            }
        }
        target.setBackgroundColor(Color.TRANSPARENT);
        int newTop = Math.max(target.getPaddingTop(), topPad);
        target.setPaddingRelative(
                target.getPaddingStart() + extraSidePad,
                newTop,
                target.getPaddingEnd() + extraSidePad,
                target.getPaddingBottom());
    }
}
