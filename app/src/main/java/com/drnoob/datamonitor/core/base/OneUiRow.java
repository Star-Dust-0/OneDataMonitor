/*
 * Shared row polish so every settings row looks the same: one icon treatment,
 * whatever colour the drawable shipped with.
 */
package com.drnoob.datamonitor.core.base;

import android.content.Context;
import android.view.View;

import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceViewHolder;

import com.drnoob.datamonitor.R;

public final class OneUiRow {

    private OneUiRow() {
    }

    /**
     * One icon treatment for every row: a monochrome glyph on a tinted circle. The coloured
     * drawables the app shipped read as three different styles in the same list.
     */
    public static void tintIcon(Context context, PreferenceViewHolder holder) {
        if (holder == null) {
            return;
        }
        // One UI settings rows are text first: no glyph, no tinted circle, no reserved space.
        View icon = holder.findViewById(android.R.id.icon);
        if (icon != null) {
            icon.setVisibility(View.GONE);
        }
    }
}
