/*
 * The One UI settings icon: a coloured circle with a white glyph inside it.
 */
package com.drnoob.datamonitor.core.base;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/**
 * Draws the circle and the glyph itself instead of handing a bitmap to an ImageView.
 *
 * <p>An ImageView scales its drawable to whatever box the row gives it, and the box is not square:
 * a 28dp bitmap stretched into a 32 x 74 px slot came out as a 12.2 x 28.2dp capsule with a
 * squashed glyph. This drawable takes the smaller side of its bounds, draws the circle at that
 * size and the glyph at half of it, so the result is always a circle and the glyph is always
 * centred and inside it, whatever box it lands in.
 */
public class OneUiIconDrawable extends Drawable {

    private final int colour;
    private final Drawable glyph;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int intrinsic;

    public OneUiIconDrawable(int colour, Drawable glyph, int intrinsicPx) {
        this.colour = colour;
        this.glyph = glyph;
        this.intrinsic = intrinsicPx;
        glyph.setTint(android.graphics.Color.WHITE);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        int size = Math.min(bounds.width(), bounds.height());
        if (size <= 0) {
            return;
        }
        float left = bounds.left + (bounds.width() - size) / 2f;
        float top = bounds.top + (bounds.height() - size) / 2f;
        float radius = size / 2f;

        paint.setColor(colour);
        canvas.drawCircle(left + radius, top + radius, radius, paint);

        int inset = Math.round(size * GLYPH_RATIO);
        glyph.setBounds(Math.round(left) + inset, Math.round(top) + inset,
                Math.round(left) + size - inset, Math.round(top) + size - inset);
        glyph.draw(canvas);
    }

    // The reference's glyph is 14dp inside a 28dp circle: half the diameter, 7dp of ring.
    private static final float GLYPH_RATIO = 0.25f;

    @Override
    public int getIntrinsicWidth() {
        return intrinsic;
    }

    @Override
    public int getIntrinsicHeight() {
        return intrinsic;
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
        glyph.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        paint.setColorFilter(colorFilter);
        glyph.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
