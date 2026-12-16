/*
 * Shared host for every preference screen in the app.
 */
package com.drnoob.datamonitor.core.base;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceFragmentCompat;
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
 * <p>The row divider is not drawn here. It belongs to the row: {@link Preference}
 * .applyOneUiCardBackground puts the card and the divider in one background, which is also how the
 * library draws its own rows. A divider drawn from this fragment could not be aligned with the row
 * text - it sat 6.1dp inside the text on every screen, in builds with no item decoration left to
 * blame.
 */
public abstract class OneUiPreferenceFragment extends PreferenceFragmentCompat {

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        int page = ContextCompat.getColor(view.getContext(), R.color.background);
        view.setBackgroundColor(page);
        if (getListView() != null) {
            getListView().setBackgroundColor(page);
            // The library installs a divider decoration from its PreferenceFragment style. The
            // rows carry their own line now, so that one has to go or the list shows two.
            for (int i = getListView().getItemDecorationCount() - 1; i >= 0; i--) {
                RecyclerView.ItemDecoration decoration = getListView().getItemDecorationAt(i);
                if (decoration.getClass().getName().contains("Divider")) {
                    getListView().removeItemDecorationAt(i);
                }
            }
        }
    }
}
