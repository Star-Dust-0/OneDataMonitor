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
import android.widget.TextView;

import androidx.preference.PreferenceViewHolder;

import com.drnoob.datamonitor.R;

public class PreferenceCategory extends androidx.preference.PreferenceCategory {

    public PreferenceCategory(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public PreferenceCategory(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public PreferenceCategory(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public PreferenceCategory(Context context) {
        super(context);
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        if (holder != null) {
            holder.setDividerAllowedAbove(false);
            holder.setDividerAllowedBelow(false);
            // The section title's colour and size are the SESL category layout's
            // (?android:attr/listSeparatorTextViewStyle); its start inset is the one the SESL
            // rows use, so the title sits on the same x as the row text (24dp from the edge).
            int startInset = getContext().getResources().getDimensionPixelSize(
                    androidx.appcompat.R.dimen.sesl_list_item_padding_horizontal);
            holder.itemView.setPaddingRelative(startInset, holder.itemView.getPaddingTop(),
                    holder.itemView.getPaddingEnd(), holder.itemView.getPaddingBottom());
        }
    }
}
