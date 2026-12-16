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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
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

        // The divider is part of the row now, not an item decoration. Every decoration was removed
        // and the line still sat 6.1dp inside the text, so it was never a decoration - it is the
        // library's own rounded-background wrapper drawing a line at its own inset. We draw both
        // the card and the line here, and tell the library to wrap nothing.
        boolean hasLine = parent != null && myIndexFor(pref) < lastIndexFor(pref);
        RowBackground background = new RowBackground(card,
                androidx.core.content.ContextCompat.getColor(ctx, R.color.oneui_divider), hasLine);
        itemView.setBackground(background);
        pref.seslSetRoundedBg(androidx.appcompat.util.SeslRoundedCorner.ROUNDED_CORNER_NONE);
        final RowBackground toMeasure = background;
        itemView.post(new Runnable() {
            @Override
            public void run() {
                View title = itemView.findViewById(android.R.id.title);
                if (title != null) {
                    toMeasure.setLineStart(xInRow(itemView, title) + title.getPaddingStart());
                    toMeasure.setLineEnd(itemView.getWidth() - itemView.getPaddingEnd());
                    itemView.invalidate();
                }
            }
        });
    }

    private static int myIndexFor(androidx.preference.Preference pref) {
        PreferenceGroup parent = pref.getParent();
        if (parent == null) {
            return -1;
        }
        int index = -1;
        for (int i = 0; i < parent.getPreferenceCount(); i++) {
            androidx.preference.Preference child = parent.getPreference(i);
            if (child.isVisible() && !(child instanceof androidx.preference.PreferenceCategory)) {
                index++;
                if (child == pref) {
                    return index;
                }
            }
        }
        return -1;
    }

    private static int lastIndexFor(androidx.preference.Preference pref) {
        PreferenceGroup parent = pref.getParent();
        if (parent == null) {
            return -2;
        }
        int index = -1;
        for (int i = 0; i < parent.getPreferenceCount(); i++) {
            androidx.preference.Preference child = parent.getPreference(i);
            if (child.isVisible() && !(child instanceof androidx.preference.PreferenceCategory)) {
                index++;
            }
        }
        return index;
    }

    private static int xInRow(View row, View view) {
        int x = 0;
        View current = view;
        while (current != null && current != row) {
            x += current.getLeft();
            android.view.ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return x;
    }

    /**
     * The row's background: the card, plus the row divider along its bottom edge when this row is
     * followed by another row in the same group. The line starts where the row's text ink starts.
     */
    private static class RowBackground extends android.graphics.drawable.Drawable {

        private final android.graphics.drawable.Drawable card;
        private final android.graphics.Paint paint = new android.graphics.Paint();
        private final boolean line;
        private int lineStart = -1;
        private int lineEnd = -1;
        private final int lineHeight;

        RowBackground(android.graphics.drawable.Drawable card, int lineColor, boolean line) {
            this.card = card;
            this.line = line;
            paint.setColor(lineColor);
            paint.setStyle(android.graphics.Paint.Style.FILL);
            lineHeight = 1;
        }

        void setLineStart(int x) {
            lineStart = x;
        }

        void setLineEnd(int x) {
            lineEnd = x;
        }

        @Override
        public void draw(@NonNull android.graphics.Canvas canvas) {
            card.setBounds(getBounds());
            card.draw(canvas);
            if (line && lineStart >= 0 && lineEnd > lineStart) {
                int bottom = getBounds().bottom;
                canvas.drawRect(lineStart, bottom - lineHeight, lineEnd, bottom, paint);
            }
        }

        @Override
        public void setAlpha(int alpha) {
            card.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(@Nullable android.graphics.ColorFilter colorFilter) {
            card.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    public static int dpToPx(Context context, int dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, context.getResources().getDisplayMetrics()));
    }
}
