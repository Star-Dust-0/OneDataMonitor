package com.drnoob.datamonitor.ui.widget;

import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;

import com.drnoob.datamonitor.R;
import com.google.android.material.bottomsheet.BottomSheetDialog;

/**
 * A One UI dialog card. The library's sheet theme is a full-width tray; One UI floats the same
 * surface as a card, 10.7dp off each side and 21dp off the bottom, with the 26dp corner on all
 * four corners and no Material drag handle. Both numbers are measured off the reference dialog.
 *
 * Every sheet in the app is built through this class so the geometry lives in one place.
 */
public class OneUiSheet extends BottomSheetDialog {

    private static final float SIDE_MARGIN_DP = 10.7f;
    private static final float BOTTOM_MARGIN_DP = 21f;

    public OneUiSheet(Context context) {
        super(context, R.style.BottomSheet);
    }

    public OneUiSheet(Context context, int theme) {
        super(context, theme);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        floatOrSkip();
    }

    @Override
    protected void onStart() {
        super.onStart();
        floatOrSkip();
        hideDragHandle();
        expandAndClearInsets();
    }

    /**
     * Sizes the sheet to its content and keeps the footer clear of the system bars.
     *
     * <p>The sheet used to come up 83dp tall with its footer on the screen's last row, because the
     * bottom sheet behaviour was left at its default peek height instead of fitting its content.
     * The footer's bottom padding is the system gesture inset when gesture navigation is on and the
     * navigation bar inset when it is not, read from the window insets rather than a fixed number,
     * so the Cancel/Delete line never sits under the gesture area.
     */
    private void expandAndClearInsets() {
        ViewGroup sheet = findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) {
            return;
        }
        com.google.android.material.bottomsheet.BottomSheetBehavior<View> behavior =
                com.google.android.material.bottomsheet.BottomSheetBehavior.from(sheet);
        behavior.setFitToContents(true);
        behavior.setSkipCollapsed(true);
        behavior.setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);

        final View content = sheet.getChildCount() > 0 ? sheet.getChildAt(0) : null;
        if (content == null) {
            return;
        }
        final int startPad = content.getPaddingStart();
        final int topPad = content.getPaddingTop();
        final int endPad = content.getPaddingEnd();
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(sheet,
                new androidx.core.view.OnApplyWindowInsetsListener() {
                    @Override
                    public androidx.core.view.WindowInsetsCompat onApplyWindowInsets(
                            View view, androidx.core.view.WindowInsetsCompat insets) {
                        int gestures = insets.getInsets(
                                androidx.core.view.WindowInsetsCompat.Type.systemGestures()).bottom;
                        int navigation = insets.getInsets(
                                androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
                        content.setPaddingRelative(startPad, topPad, endPad,
                                Math.max(gestures, navigation));
                        return insets;
                    }
                });
        androidx.core.view.ViewCompat.requestApplyInsets(sheet);
    }

    /**
     * Removes the drag handle from the sheet's own view tree.
     *
     * <p>The theme route is not reliable here: the sheet dialog's theme, the bottom sheet style
     * and the library's dialog theme each carry a bottomSheetDragHandleStyle, and whichever one
     * Material resolves still produced a grey bar across the footer. This walk cannot be defeated
     * by theme inheritance: any view whose class is the drag handle gets GONE and zero height.
     */
    private void hideDragHandle() {
        if (getWindow() == null) {
            return;
        }
        hideDragHandles(getWindow().getDecorView());
    }

    private void hideDragHandles(View view) {
        if (view.getClass().getName().contains("DragHandle")) {
            view.setVisibility(View.GONE);
            ViewGroup.LayoutParams params = view.getLayoutParams();
            if (params != null) {
                params.height = 0;
                view.setLayoutParams(params);
            }
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                hideDragHandles(group.getChildAt(i));
            }
        }
    }

    private void floatOrSkip() {
        View sheet = findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) {
            return;
        }
        float density = getContext().getResources().getDisplayMetrics().density;
        ViewGroup.LayoutParams params = sheet.getLayoutParams();
        if (!(params instanceof ViewGroup.MarginLayoutParams)) {
            return;
        }
        ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
        margins.leftMargin = Math.round(SIDE_MARGIN_DP * density);
        margins.rightMargin = Math.round(SIDE_MARGIN_DP * density);
        margins.bottomMargin = Math.round(BOTTOM_MARGIN_DP * density);
        sheet.setLayoutParams(margins);
    }
}
