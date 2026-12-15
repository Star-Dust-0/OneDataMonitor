/*
 * Shared row polish so every settings row looks the same: one icon treatment,
 * whatever colour the drawable shipped with.
 */
package com.drnoob.datamonitor.core.base;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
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
        int glyph = Math.round(GLYPH_DP * density);
        int inset = (circle - glyph) / 2;

        // The circle and the glyph go into one bitmap, so the glyph is clipped to the circle by
        // construction. A layer list let the glyph keep its own intrinsic size and spill over the
        // edge of the circle.
        Bitmap disc = Bitmap.createBitmap(circle, circle, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(disc);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(colourFor(context, key));
        canvas.drawCircle(circle / 2f, circle / 2f, circle / 2f, paint);

        Drawable shape = source.mutate();
        shape.setTint(Color.WHITE);
        shape.setBounds(inset, inset, circle - inset, circle - inset);
        shape.draw(canvas);

        icon.setImageBitmap(disc);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setPadding(0, 0, 0, 0);
        // The row reserves its own square for the icon, and it was not 28dp: the circle came out at
        // 18.3dp on a plain row and 24dp on a switch row. Both the view and the slot it sits in take
        // the reference size.
        sizeTo(icon, circle);
        if (icon.getParent() instanceof View) {
            sizeTo((View) icon.getParent(), circle);
        }
        icon.setVisibility(View.VISIBLE);
    }

    private static void sizeTo(View view, int size) {
        ViewGroup.LayoutParams params = view.getLayoutParams();
        if (params != null && (params.width != size || params.height != size)) {
            params.width = size;
            params.height = size;
            view.setLayoutParams(params);
        }
        view.setMinimumWidth(size);
        view.setMinimumHeight(size);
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
