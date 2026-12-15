/*
 * Shared row polish so every settings row looks the same: one icon treatment,
 * whatever colour the drawable shipped with.
 */
package com.drnoob.datamonitor.core.base;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.VectorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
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
     * The One UI settings icon: a coloured circle with a white glyph inside it. Measured from the
     * One UI settings screenshot: the circle is 28dp across and the glyph inside it is 13dp.
     */
    private static final int CIRCLE_DP = 28;
    private static final int GLYPH_DP = 13;

    /**
     * One icon treatment for every row: the row keeps the space its icon had, and the glyph it
     * already shipped with is drawn white on a One UI coloured circle. Where a row has no glyph
     * of its own the circle is drawn on its own rather than leaving a hole in the list.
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

        float density = context.getResources().getDisplayMetrics().density;
        int circle = Math.round(CIRCLE_DP * density);
        int glyph = Math.round(GLYPH_DP * density);
        int inset = Math.max(0, (circle - glyph) / 2);

        GradientDrawable disc = new GradientDrawable();
        disc.setShape(GradientDrawable.OVAL);
        disc.setColor(colourFor(context, key));

        Drawable source = icon.getDrawable();
        // Only vector glyphs get the One UI treatment. A row with no glyph, or with a bitmap
        // (the contributor avatars), keeps the old behaviour: hidden, never an empty circle and
        // never a white-washed photo.
        if (!(source instanceof VectorDrawable)) {
            icon.setVisibility(View.GONE);
            return;
        }
        Drawable shape = source.mutate();
        shape.setTint(Color.WHITE);
        LayerDrawable layer = new LayerDrawable(new Drawable[]{disc, shape});
        layer.setLayerSize(0, circle, circle);
        layer.setLayerInset(1, inset, inset, inset, inset);

        icon.setImageDrawable(layer);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setPadding(0, 0, 0, 0);
        ViewGroup.LayoutParams params = icon.getLayoutParams();
        if (params != null && (params.width != circle || params.height != circle)) {
            params.width = circle;
            params.height = circle;
            icon.setLayoutParams(params);
        }
        icon.setVisibility(View.VISIBLE);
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
