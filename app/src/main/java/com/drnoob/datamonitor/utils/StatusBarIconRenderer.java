package com.drnoob.datamonitor.utils;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.LruCache;

import androidx.core.graphics.drawable.IconCompat;

/**
 * Dynamically renders monochrome status-bar speed and percentage icons onto a density-scaled
 * Bitmap using Canvas + IconCompat.createWithBitmap, replacing 1,383 static drawable XMLs
 * and eliminating Resources.getIdentifier() reflection lookups.
 */
public final class StatusBarIconRenderer {
    private static final int ICON_SIZE_DP = 24;
    private static final LruCache<String, IconCompat> CACHE = new LruCache<>(64);

    private StatusBarIconRenderer() {
    }

    public static IconCompat createSpeedIcon(Context context, String formattedSpeed) {
        String key = "spd:" + (formattedSpeed != null ? formattedSpeed : "0 KB/s");
        IconCompat cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }

        String value = "0";
        String unit = "KB/s";
        if (formattedSpeed != null && !formattedSpeed.isEmpty()) {
            String[] parts = formattedSpeed.trim().split("\\s+");
            if (parts.length >= 2) {
                value = parts[0];
                unit = parts[1];
            } else if (parts.length == 1) {
                value = parts[0];
            }
        }

        float density = context.getResources().getDisplayMetrics().density;
        int sizePx = Math.max(24, Math.round(ICON_SIZE_DP * density));
        Bitmap bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);

        Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        valuePaint.setColor(Color.WHITE);
        valuePaint.setTextAlign(Paint.Align.CENTER);
        valuePaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));

        float maxTextWidth = sizePx * 0.94f;
        float valueTextSize = sizePx * 0.54f;
        valuePaint.setTextSize(valueTextSize);
        float measuredValue = valuePaint.measureText(value);
        if (measuredValue > maxTextWidth && measuredValue > 0f) {
            valuePaint.setTextSize(valueTextSize * (maxTextWidth / measuredValue));
        }

        Paint unitPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        unitPaint.setColor(Color.WHITE);
        unitPaint.setTextAlign(Paint.Align.CENTER);
        unitPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        float unitTextSize = sizePx * 0.34f;
        unitPaint.setTextSize(unitTextSize);
        float measuredUnit = unitPaint.measureText(unit);
        if (measuredUnit > maxTextWidth && measuredUnit > 0f) {
            unitPaint.setTextSize(unitTextSize * (maxTextWidth / measuredUnit));
        }

        float centerX = sizePx / 2f;
        Paint.FontMetrics valueFm = valuePaint.getFontMetrics();
        float valueBaseline = (sizePx * 0.54f) - (valueFm.descent * 0.45f);
        canvas.drawText(value, centerX, valueBaseline, valuePaint);

        Paint.FontMetrics unitFm = unitPaint.getFontMetrics();
        float unitBaseline = (sizePx * 0.94f) - (unitFm.descent * 0.35f);
        canvas.drawText(unit, centerX, unitBaseline, unitPaint);

        IconCompat icon = IconCompat.createWithBitmap(bitmap);
        CACHE.put(key, icon);
        return icon;
    }

    public static IconCompat createPercentIcon(Context context, int percent) {
        int clamped = Math.max(0, Math.min(100, percent));
        String key = "pct:" + clamped;
        IconCompat cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }

        float density = context.getResources().getDisplayMetrics().density;
        int sizePx = Math.max(24, Math.round(ICON_SIZE_DP * density));
        Bitmap bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));

        String value = String.valueOf(clamped);
        float maxTextWidth = sizePx * 0.92f;
        float textSize = clamped >= 100 ? sizePx * 0.48f : sizePx * 0.56f;
        paint.setTextSize(textSize);
        float measured = paint.measureText(value);
        if (measured > maxTextWidth && measured > 0f) {
            paint.setTextSize(textSize * (maxTextWidth / measured));
        }

        float centerX = sizePx / 2f;
        canvas.drawText(value, centerX, sizePx * 0.56f, paint);

        paint.setTextSize(sizePx * 0.34f);
        canvas.drawText("%", centerX, sizePx * 0.92f, paint);

        IconCompat icon = IconCompat.createWithBitmap(bitmap);
        CACHE.put(key, icon);
        return icon;
    }
}
