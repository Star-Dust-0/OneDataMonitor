/*
 * Shared row polish so every settings row looks the same: one icon treatment,
 * whatever colour the drawable shipped with.
 */
package com.drnoob.datamonitor.core.base;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.VectorDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceViewHolder;

import com.drnoob.datamonitor.R;

public final class OneUiRow {

    private OneUiRow() {
    }

    /**
     * The One UI settings icon: a coloured circle with a white glyph inside it, measured from the
     * One UI settings screenshot. The circle is 28dp across and the white glyph inside it is
     * 13-15dp, so 14dp, centred with about 7dp of circle around it.
     */
    private static final int CIRCLE_DP = 28;
    private static final int GLYPH_DP = 14;

    /**
     * One icon treatment for every row: the glyph the row already shipped with is drawn white,
     * clipped inside a One UI coloured circle. A row with no glyph, or with a bitmap (the
     * contributor avatars), keeps the old behaviour and shows no icon at all.
     */
    public static void tintIcon(Context context, PreferenceViewHolder holder, String key) {
        if (holder == null) {
            return;
        }
        View view = holder.findViewById(android.R.id.icon);
        if (!(view instanceof ImageView)) {
            return;
        }
        ImageView icon = (ImageView) view;

        Drawable source = icon.getDrawable();
        // Only vector glyphs get the One UI treatment. A row with no glyph, or with a bitmap
        // (the contributor avatars), keeps the old behaviour: hidden, never an empty circle and
        // never a white-washed photo.
        if (!(source instanceof VectorDrawable)) {
            icon.setVisibility(View.GONE);
            return;
        }

        float density = context.getResources().getDisplayMetrics().density;
        int circle = Math.round(CIRCLE_DP * density);

        // The icon is drawn by a drawable that centres a circle in whatever box it gets, so a box
        // that is not square can no longer turn the circle into a capsule.
        icon.setImageDrawable(new OneUiIconDrawable(colourFor(context, key), source.mutate(), circle));
        icon.setScaleType(ImageView.ScaleType.FIT_XY);
        icon.setPadding(0, 0, 0, 0);

        // The row gave the icon a narrow box with an end margin: a 28dp bitmap in it came out
        // 12.2dp wide and 28.2dp tall. The icon takes 28dp of its own and gives up its margins, so
        // the box is the icon. The box's own parent is left alone - resizing it moved the icon
        // column 6dp to the left.
        ViewGroup.LayoutParams params = icon.getLayoutParams();
        if (params instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
            margins.leftMargin = 0;
            margins.rightMargin = 0;
            margins.topMargin = 0;
            margins.bottomMargin = 0;
            margins.width = circle;
            margins.height = circle;
            icon.setLayoutParams(margins);
        }
        else if (params != null) {
            params.width = circle;
            params.height = circle;
            icon.setLayoutParams(params);
        }
        icon.setMinimumWidth(circle);
        icon.setMinimumHeight(circle);
        icon.setVisibility(View.VISIBLE);

        // Some rows put the icon in a box of its own size. If that box is narrower than 28dp the
        // icon comes out smaller, so once it is laid out the box is widened by exactly the
        // difference. It runs once per bind and does nothing when the box already fits.
        final View slot = icon.getParent() instanceof View ? (View) icon.getParent() : null;
        if (slot != null && slot != holder.itemView) {
            final int target = circle;
            icon.post(new Runnable() {
                @Override
                public void run() {
                    int width = icon.getWidth();
                    int height = icon.getHeight();
                    if (width <= 0 || height <= 0 || (width == target && height == target)) {
                        return;
                    }
                    ViewGroup.LayoutParams slotParams = slot.getLayoutParams();
                    if (slotParams == null) {
                        return;
                    }
                    if (width != target) {
                        int base = slotParams.width > 0 ? slotParams.width : slot.getWidth();
                        slotParams.width = base + (target - width);
                    }
                    if (height != target) {
                        int base = slotParams.height > 0 ? slotParams.height : slot.getHeight();
                        slotParams.height = base + (target - height);
                    }
                    slot.setLayoutParams(slotParams);
                }
            });
        }
    }

    /**
     * Circle colour by the job the row does, so the list reads as groups instead of a rainbow:
     * appearance and app-wide rows are blue, behaviour toggles green, diagnostics and licences
     * purple, and anything about people or support orange.
     */
    private static int colourFor(Context context, String key) {
        int colour = R.color.oneui_icon_blue;
        if (key == null) {
            return ContextCompat.getColor(context, colour);
        }
        switch (key) {
            case "language_picker":
            case "save_results":
            case "disable_haptics":
                colour = R.color.oneui_settings_icon_green;
                break;
            case "network_diagnostics":
            case "download_server":
            case "upload_server":
            case "app_license":
            case "oss_license":
            case "license":
                colour = R.color.oneui_settings_icon_purple;
                break;
            case "app_contributors":
            case "wall_of_thanks":
            case "report_telegram":
            case "report_github":
            case "report_mail":
            case "report":
            case "paypal":
            case "buymeacoffee":
            case "bhim":
            case "bitcoin":
            case "ethereum":
            case "litecoin":
            case "monero":
                colour = R.color.oneui_settings_icon_orange;
                break;
            default:
                colour = R.color.oneui_icon_blue;
                break;
        }
        return ContextCompat.getColor(context, colour);
    }
}
