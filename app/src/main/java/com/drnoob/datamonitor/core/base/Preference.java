/*
 * Copyright (C) 2021 Dr.NooB
 *
 * This file is a part of Data Monitor <https://github.com/itsdrnoob/DataMonitor>
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.drnoob.datamonitor.core.base;

import android.content.Context;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceViewHolder;

import com.drnoob.datamonitor.R;

public class Preference extends androidx.preference.Preference {

    private static final String TAG = Preference.class.getSimpleName();

    public Preference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public Preference(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public Preference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public Preference(Context context) {
        super(context);
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        if (holder != null) {
        OneUiRow.tintIcon(getContext(), holder);
            holder.setDividerAllowedAbove(false);
            holder.setDividerAllowedBelow(true);

            TextView title = (TextView) holder.findViewById(android.R.id.title);
            TextView summary = (TextView) holder.findViewById(android.R.id.summary);
            // typography (sizes, colours, weights) belongs to the SESL list text appearances
            if (summary != null) {
                summary.setMaxLines(2);
                summary.setEllipsize(TextUtils.TruncateAt.END);
            }

            applyOneUiCardBackground(this, holder.itemView);
        }
    }

    /**
     * The card a row sits in is the SESL list's own: the row carries the card colour and asks
     * the fragment's SeslRoundedCorner for the corners its position in the group needs
     * (Preference.seslSetRoundedBg + PreferenceFragmentCompat draws them). Drawing our own
     * card drawables on top of that produced two cards per group and the overlaps.
     */
    public static void applyOneUiCardBackground(androidx.preference.Preference pref, View itemView) {
        Context ctx = pref.getContext();
        itemView.setBackgroundColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.oneui_card));

        // the card keeps its 10dp inset from the screen edge; the corners are the library's
        int hMargin = dpToPx(ctx, 10);
        ViewGroup.LayoutParams lp = itemView.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
            mlp.setMarginStart(hMargin);
            mlp.setMarginEnd(hMargin);
            itemView.setLayoutParams(mlp);
        }

        int corners = androidx.appcompat.util.SeslRoundedCorner.ROUNDED_CORNER_ALL;
        PreferenceGroup parent = pref.getParent();
        if (parent != null) {
            int visibleCount = 0;
            int myIndex = -1;
            for (int i = 0; i < parent.getPreferenceCount(); i++) {
                androidx.preference.Preference child = parent.getPreference(i);
                if (child.isVisible() && !(child instanceof androidx.preference.PreferenceCategory)) {
                    if (child == pref) {
                        myIndex = visibleCount;
                    }
                    visibleCount++;
                }
            }
            if (visibleCount > 1) {
                if (myIndex == 0) {
                    corners = androidx.appcompat.util.SeslRoundedCorner.ROUNDED_CORNER_TOP_LEFT
                            | androidx.appcompat.util.SeslRoundedCorner.ROUNDED_CORNER_TOP_RIGHT;
                } else if (myIndex == visibleCount - 1) {
                    corners = androidx.appcompat.util.SeslRoundedCorner.ROUNDED_CORNER_BOTTOM_LEFT
                            | androidx.appcompat.util.SeslRoundedCorner.ROUNDED_CORNER_BOTTOM_RIGHT;
                } else {
                    corners = androidx.appcompat.util.SeslRoundedCorner.ROUNDED_CORNER_NONE;
                }
            }
        }
        pref.seslSetRoundedBg(corners);
    }

    public static int dpToPx(Context context, int dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, context.getResources().getDisplayMetrics()));
    }
}
