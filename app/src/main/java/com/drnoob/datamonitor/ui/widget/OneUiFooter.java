/*
 * The shared sheet footer, for the case where it has one button instead of two.
 *
 * The divider in bottom_sheet_footer.xml is only drawn between two buttons: the library's own
 * alert dialog keeps its divider views gone until both a positive and a negative button are
 * present (AlertController, sem_divider1), which is why it is a visibility flag there and not a
 * fixed line. A single button also takes the whole row rather than keeping its half.
 */
package com.drnoob.datamonitor.ui.widget;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.constraintlayout.widget.ConstraintLayout;

import com.drnoob.datamonitor.R;

public final class OneUiFooter {

    private OneUiFooter() {
    }

    /**
     * Leaves {@code button} as the footer's only action: the other button and the divider go, and
     * the survivor spans the row.
     */
    public static void showOnly(View footer, TextView button) {
        View cancel = footer.findViewById(R.id.cancel);
        View ok = footer.findViewById(R.id.ok);
        View divider = footer.findViewById(R.id.footer_divider);

        View other = button.getId() == R.id.ok ? cancel : ok;
        if (other != null) {
            other.setVisibility(View.GONE);
        }
        if (divider != null) {
            divider.setVisibility(View.GONE);
        }
        button.setVisibility(View.VISIBLE);

        ViewGroup.LayoutParams params = button.getLayoutParams();
        if (params instanceof ConstraintLayout.LayoutParams) {
            ConstraintLayout.LayoutParams layoutParams = (ConstraintLayout.LayoutParams) params;
            layoutParams.startToStart = ConstraintLayout.LayoutParams.PARENT_ID;
            layoutParams.startToEnd = ConstraintLayout.LayoutParams.UNSET;
            layoutParams.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID;
            layoutParams.endToStart = ConstraintLayout.LayoutParams.UNSET;
            layoutParams.setMarginStart(0);
            layoutParams.setMarginEnd(0);
            button.setLayoutParams(layoutParams);
        }
    }
}
