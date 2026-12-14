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
            if (title != null) {
                title.setSingleLine(false);
                title.setTextColor(getContext().getResources().getColor(R.color.text_primary, getContext().getTheme()));
                title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
                title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
            }
            if (summary != null) {
                summary.setMaxLines(2);
                summary.setEllipsize(TextUtils.TruncateAt.END);
                summary.setTextColor(getContext().getResources().getColor(R.color.text_secondary, getContext().getTheme()));
                summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            }

            applyOneUiCardBackground(this, holder.itemView);
        }
    }

    public static void applyOneUiCardBackground(androidx.preference.Preference pref, View itemView) {
        Context ctx = pref.getContext();
        int hMargin = dpToPx(ctx, 10);
        int hPad = dpToPx(ctx, 18);
        int vPad = dpToPx(ctx, 12);

        itemView.setMinimumHeight(dpToPx(ctx, 56));
        itemView.setPadding(hPad, vPad, hPad, vPad);
        ViewGroup.LayoutParams lp = itemView.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
            mlp.setMarginStart(hMargin);
            mlp.setMarginEnd(hMargin);
            itemView.setLayoutParams(mlp);
        }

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
            if (visibleCount <= 1) {
                itemView.setBackgroundResource(R.drawable.oneui_card_single);
            } else if (myIndex == 0) {
                itemView.setBackgroundResource(R.drawable.oneui_card_top);
            } else if (myIndex == visibleCount - 1) {
                itemView.setBackgroundResource(R.drawable.oneui_card_bottom);
            } else {
                itemView.setBackgroundResource(R.drawable.oneui_card_middle);
            }
        } else {
            itemView.setBackgroundResource(R.drawable.oneui_card_single);
        }
    }

    public static int dpToPx(Context context, int dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, context.getResources().getDisplayMetrics()));
    }
}
