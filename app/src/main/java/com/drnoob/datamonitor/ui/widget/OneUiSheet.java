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
