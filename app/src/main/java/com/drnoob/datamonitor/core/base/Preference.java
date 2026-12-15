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
        OneUiRow.tintIcon(getContext(), holder, getKey());
            // A divider between two rows needs both of them to agree: the row above says it
            // allows one below, the row below says it allows one above. These were false above,
            // which is why no divider could ever be drawn between two Settings rows.
            holder.setDividerAllowedAbove(true);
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
        // The card is drawn here, not by the library. The library's own rounding stopped taking
        // effect on this list (the Appearance card came back square while the same code was round
        // on E129), and this file can prove its own corner instead of depending on that path:
        // one GradientDrawable in the card colour, with radius_card on the corners the row's
        // position in its group asks for. radius_card is 26dp, the One UI card corner.
        android.graphics.drawable.GradientDrawable card = new android.graphics.drawable.GradientDrawable();
        card.setColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.oneui_card));
        float radius = ctx.getResources().getDimension(R.dimen.radius_card);

        // No margin of ours: the preference list already insets its rows by 10dp, and a
        // second 10dp on top of it put the card edge at 20dp and the row text at 37.7dp.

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
        float[] radii = new float[8];
        if ((corners & androidx.appcompat.util.SeslRoundedCorner.ROUNDED_CORNER_TOP_LEFT) != 0) {
            radii[0] = radius;
            radii[1] = radius;
        }
        if ((corners & androidx.appcompat.util.SeslRoundedCorner.ROUNDED_CORNER_TOP_RIGHT) != 0) {
            radii[2] = radius;
            radii[3] = radius;
        }
        if ((corners & androidx.appcompat.util.SeslRoundedCorner.ROUNDED_CORNER_BOTTOM_RIGHT) != 0) {
            radii[4] = radius;
            radii[5] = radius;
        }
        if ((corners & androidx.appcompat.util.SeslRoundedCorner.ROUNDED_CORNER_BOTTOM_LEFT) != 0) {
            radii[6] = radius;
            radii[7] = radius;
        }
        card.setCornerRadii(radii);
        itemView.setBackground(card);
        pref.seslSetRoundedBg(corners);
    }

    public static int dpToPx(Context context, int dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, context.getResources().getDisplayMetrics()));
    }
}
