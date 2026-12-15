/*
 * Shared host for every preference screen in the app.
 */
package com.drnoob.datamonitor.core.base;

import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceViewHolder;
import androidx.recyclerview.widget.RecyclerView;

import com.drnoob.datamonitor.R;

/**
 * A preference screen paints the app's own page colour instead of the library's list background.
 *
 * <p>The SESL preference list draws its own background (Samsung's #F1F1F3 in the light theme).
 * That is invisible while the list fills the screen, but it left a hard-edged band wherever a
 * preference list sits inside a page of another colour - the Crash Report screen, where the
 * "Send report via" section read as a lighter rectangle from y 1334 to y 1820. Pointing the list
 * at @color/background gives every preference screen the same background as the page in both
 * themes, and leaves screens that are not preference lists alone.
 *
 * <p>The same host draws the divider between preference rows. The SESL list only draws dividers
 * when the theme hands it an {@code android:divider}, and neither the app theme nor the One UI
 * design library sets one, so the Settings screens had no dividers at all. {@link RowDivider}
 * below reads the library's own list divider (so the colour stays the library's, not ours) and
 * places it where the rule says: at the row's text start, between rows only.
 */
public abstract class OneUiPreferenceFragment extends PreferenceFragmentCompat {

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        int page = ContextCompat.getColor(view.getContext(), R.color.background);
        view.setBackgroundColor(page);
        if (getListView() != null) {
            getListView().setBackgroundColor(page);
            // The SESL list installs its own divider decoration (its PreferenceFragment style
            // supplies ?android:attr/listDivider), and that one draws the line at its own inset -
            // 25.9dp on the Setup tab, about 2dp inside the row text. Drop it and use RowDivider,
            // which places the line at the row's text start instead. Keeping both would draw two.
            // Every decoration the fragment installed goes, not only the ones whose class name
            // says "Divider": after E138 the measured line still sat at the old inset, so whatever
            // draws it is not the class this filter can name. The card corner no longer depends on
            // a library decoration - Preference.applyOneUiCardBackground draws it - so the list can
            // be cleared here without squaring the cards.
            while (getListView().getItemDecorationCount() > 0) {
                getListView().removeItemDecorationAt(0);
            }
            getListView().addItemDecoration(new RowDivider(getListView()));
        }
    }

    /**
     * Draws the row divider under every row that is followed by another row.
     *
     * <p>The inset is read from the row itself rather than from a number: the row's own start
     * padding, plus the icon frame when that row shows an icon. A row without an icon therefore
     * starts its divider at the card padding, and a row with an icon starts it after the icon,
     * which is where its text starts in both cases. Change an icon size or a row padding and the
     * divider follows without touching this class.
     */
    private static class RowDivider extends RecyclerView.ItemDecoration {

        private final Drawable divider;

        RowDivider(View listView) {
            TypedArray a = listView.getContext()
                    .obtainStyledAttributes(new int[]{android.R.attr.listDivider});
            divider = a.getDrawable(0);
            a.recycle();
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

        @Override
        public void onDrawOver(@NonNull Canvas canvas, @NonNull RecyclerView parent,
                               @NonNull RecyclerView.State state) {
            if (divider == null) {
                return;
            }
            int itemCount = state.getItemCount();
            int childCount = parent.getChildCount();
            int height = Math.max(1, divider.getIntrinsicHeight());
            for (int i = 0; i < childCount; i++) {
                View row = parent.getChildAt(i);
                int position = parent.getChildAdapterPosition(row);
                if (position == RecyclerView.NO_POSITION || position >= itemCount - 1) {
                    // Never after the last row of the list.
                    continue;
                }
                RecyclerView.ViewHolder holder = parent.getChildViewHolder(row);
                if (!(holder instanceof PreferenceViewHolder)) {
                    continue;
                }
                if (!((PreferenceViewHolder) holder).isDividerAllowedBelow()) {
                    // A category header turns this off; the app's preference XML sets it.
                    continue;
                }
                if (i + 1 < childCount) {
                    RecyclerView.ViewHolder nextHolder =
                            parent.getChildViewHolder(parent.getChildAt(i + 1));
                    if (nextHolder instanceof PreferenceViewHolder
                            && !((PreferenceViewHolder) nextHolder).isDividerAllowedAbove()) {
                        continue;
                    }
                }
                // The divider starts where the row's text starts, measured from the title view
                // itself rather than rebuilt from padding + icon frame: that sum came out 6.1dp
                // to the right of the text on every screen, so one of its terms is not what the
                // text actually starts at.
                int start = row.getPaddingStart();
                View title = row.findViewById(android.R.id.title);
                if (title != null) {
                    // The title's box left plus the title's own start padding: that is where the
                    // glyphs begin, which is what "the row text start" means. The box alone sits
                    // one padding to the left of the first letter.
                    start = xInRow(row, title) + title.getPaddingStart();
                }
                int end = row.getWidth() - row.getPaddingEnd();
                int bottom = row.getBottom();
                divider.setBounds(start, bottom, end, bottom + height);
                divider.draw(canvas);
            }
        }
    }
}
