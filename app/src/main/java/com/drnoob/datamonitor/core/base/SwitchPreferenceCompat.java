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
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;

import androidx.preference.PreferenceManager;
import androidx.preference.PreferenceViewHolder;

import com.drnoob.datamonitor.R;
import com.drnoob.datamonitor.utils.VibrationUtils;

public class SwitchPreferenceCompat extends androidx.preference.SwitchPreferenceCompat {
    private static final String TAG = SwitchPreferenceCompat.class.getSimpleName();

    public SwitchPreferenceCompat(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public SwitchPreferenceCompat(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public SwitchPreferenceCompat(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public SwitchPreferenceCompat(Context context) {
        super(context);
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        OneUiRow.tintIcon(getContext(), holder, getKey());
        if (holder != null) {
            // Same pair rule as Preference: allow a divider above and below, and let the
            // category rows (which set both false) stop it at a card edge.
            holder.setDividerAllowedAbove(true);
            holder.setDividerAllowedBelow(true);

            TextView title = (TextView) holder.findViewById(android.R.id.title);
            TextView summary = (TextView) holder.findViewById(android.R.id.summary);
            if (title != null) {
                title.setSingleLine(false);
                title.setTextColor(getContext().getResources().getColor(R.color.text_primary, getContext().getTheme()));
                title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            }
            if (summary != null) {
                summary.setTextColor(getContext().getResources().getColor(R.color.text_secondary, getContext().getTheme()));
                summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            }

            Preference.applyOneUiCardBackground(this, holder.itemView);

            holder.itemView.setOnTouchListener(new View.OnTouchListener() {
                @Override
                public boolean onTouch(View view, MotionEvent motionEvent) {
                    if (motionEvent.getAction() == MotionEvent.ACTION_UP) {
                        if (!PreferenceManager.getDefaultSharedPreferences(getContext())
                                .getBoolean("disable_haptics", false)) {
                            VibrationUtils.hapticMinor(getContext());
                        }
                    }
                    return false;
                }
            });
        }
    }
}
