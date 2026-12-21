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
    private static final Typeface BOLD_SANS = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
    private static final LruCache<String, IconCompat> CACHE = new LruCache<>(32);

    private static final ThreadLocal<Paint> TEXT_PAINT = new ThreadLocal<Paint>() {
        @Override
        protected Paint initialValue() {
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(Color.WHITE);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(BOLD_SANS);
            return paint;
        }
    };

    private StatusBarIconRenderer() {
    }

    private static Paint obtainPaint() {
        Paint paint = TEXT_PAINT.get();
        if (paint == null) {
            paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(Color.WHITE);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(BOLD_SANS);
            TEXT_PAINT.set(paint);
        }
        return paint;
    }

    public static IconCompat createSpeedIcon(Context context, String formattedSpeed) {
        String safeSpeed = formattedSpeed != null ? formattedSpeed : "0 KB/s";
        String key = "spd:" + safeSpeed;
        IconCompat cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }

        String value = "0";
        String unit = "KB/s";
        String trimmed = safeSpeed.trim();
        if (!trimmed.isEmpty()) {
            int spaceIdx = trimmed.indexOf(' ');
            if (spaceIdx > 0) {
                value = trimmed.substring(0, spaceIdx);
                int unitStart = spaceIdx + 1;
                while (unitStart < trimmed.length() && trimmed.charAt(unitStart) == ' ') {
                    unitStart++;
                }
                if (unitStart < trimmed.length()) {
                    unit = trimmed.substring(unitStart);
                }
            } else {
                value = trimmed;
            }
        }

        float density = context.getResources().getDisplayMetrics().density;
        int sizePx = Math.max(24, Math.round(ICON_SIZE_DP * density));
        Bitmap bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);

        Paint paint = obtainPaint();
        float maxTextWidth = sizePx * 0.94f;
        float centerX = sizePx / 2f;

        float valueTextSize = sizePx * 0.54f;
        paint.setTextSize(valueTextSize);
        float measuredValue = paint.measureText(value);
        if (measuredValue > maxTextWidth && measuredValue > 0f) {
            paint.setTextSize(valueTextSize * (maxTextWidth / measuredValue));
        }
        Paint.FontMetrics valueFm = paint.getFontMetrics();
        float valueBaseline = (sizePx * 0.54f) - (valueFm.descent * 0.45f);
        canvas.drawText(value, centerX, valueBaseline, paint);

        float unitTextSize = sizePx * 0.34f;
        paint.setTextSize(unitTextSize);
        float measuredUnit = paint.measureText(unit);
        if (measuredUnit > maxTextWidth && measuredUnit > 0f) {
            paint.setTextSize(unitTextSize * (maxTextWidth / measuredUnit));
        }
        Paint.FontMetrics unitFm = paint.getFontMetrics();
        float unitBaseline = (sizePx * 0.94f) - (unitFm.descent * 0.35f);
        canvas.drawText(unit, centerX, unitBaseline, paint);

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

        Paint paint = obtainPaint();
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
