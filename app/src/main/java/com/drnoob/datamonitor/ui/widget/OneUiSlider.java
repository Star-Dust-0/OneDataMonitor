/*
 * One UI 9 slider: a 14 dp track with a ringed 22 dp thumb that collapses
 * while dragged, the track thickening to 22 dp so the fill reads as a level bar.
 * Timings and metrics mirror Samsung's own seek bar.
 */
package com.drnoob.datamonitor.ui.widget;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.PathInterpolator;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.drnoob.datamonitor.R;

public class OneUiSlider extends View {

    public interface OnChangeListener {
        void onValueChanged(float value);
        void onChangeFinished(float value);
    }

    private static final long MORPH_MS = 200L;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path track = new Path();
    private final RectF trackRect = new RectF();
    private final PathInterpolator easing = new PathInterpolator(0.22f, 0.25f, 0f, 1f);

    private float min = 0f, max = 100f, value = 0f;
    private float morph = 0f;
    private ValueAnimator morphAnimator;
    private OnChangeListener listener;

    private final float idleTrack, heldTrack, thumbSize, ringWidth, touchHeight;
    private int trackColor, fillColor, thumbFill, thumbRing;

    public OneUiSlider(Context c) { this(c, null); }

    public OneUiSlider(Context c, @Nullable AttributeSet a) {
        super(c, a);
        float d = getResources().getDisplayMetrics().density;
        idleTrack = 14f * d;
        heldTrack = 22f * d;
        thumbSize = 22f * d;
        ringWidth = 2f * d;
        touchHeight = 40f * d;
        trackColor = ContextCompat.getColor(c, R.color.oneui_slider_track);
        fillColor = ContextCompat.getColor(c, R.color.primary);
        thumbRing = ContextCompat.getColor(c, R.color.primary);
        thumbFill = ContextCompat.getColor(c, R.color.background);
        setFocusable(true);
    }

    public void setRange(float min, float max) {
        this.min = min;
        this.max = Math.max(max, min + 0.0001f);
        setValue(value);
    }

    public void setValue(float v) {
        value = Math.max(min, Math.min(max, v));
        invalidate();
    }

    public float getValue() { return value; }

    public void setOnChangeListener(OnChangeListener l) { this.listener = l; }

    public void setTrackColor(int color) {
        trackColor = color;
        invalidate();
    }

    public void setFillColor(int color) {
        fillColor = color;
        invalidate();
    }

    public void setThumbFill(int color) {
        thumbFill = color;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = resolveSize((int) (200 * getResources().getDisplayMetrics().density), widthMeasureSpec);
        setMeasuredDimension(w, (int) touchHeight);
    }

    private float fraction() {
        return (value - min) / (max - min);
    }

    private void animateMorph(float to) {
        if (morphAnimator != null) morphAnimator.cancel();
        morphAnimator = ValueAnimator.ofFloat(morph, to);
        morphAnimator.setDuration(MORPH_MS);
        morphAnimator.setInterpolator(easing);
        morphAnimator.addUpdateListener(a -> {
            morph = (float) a.getAnimatedValue();
            invalidate();
        });
        morphAnimator.start();
    }

    private float valueAt(float x) {
        float half = thumbSize / 2f;
        float span = getWidth() - thumbSize;
        if (span <= 0) return min;
        float f = (x - half) / span;
        f = Math.max(0f, Math.min(1f, f));
        return min + f * (max - min);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                animateMorph(1f);
                setPressed(true);
                value = valueAt(e.getX());
                if (listener != null) listener.onValueChanged(value);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                value = valueAt(e.getX());
                if (listener != null) listener.onValueChanged(value);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                animateMorph(0f);
                setPressed(false);
                if (listener != null) listener.onChangeFinished(value);
                invalidate();
                return true;
        }
        return super.onTouchEvent(e);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float h = idleTrack + (heldTrack - idleTrack) * morph;
        float top = (getHeight() - h) / 2f;
        trackRect.set(0f, top, getWidth(), top + h);
        float r = h / 2f;

        track.reset();
        track.addRoundRect(trackRect, r, r, Path.Direction.CW);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(trackColor);
        canvas.drawPath(track, paint);

        float half = thumbSize / 2f;
        float cx = (half + (getWidth() - thumbSize) * fraction()) * (1f - morph)
                + (getWidth() * fraction()) * morph;

        canvas.save();
        canvas.clipPath(track);
        paint.setColor(fillColor);
        canvas.drawRect(0f, top, cx, top + h, paint);
        canvas.restore();

        float thumbScale = 1f - morph;
        if (thumbScale > 0.01f) {
            float tr = (thumbSize / 2f) * thumbScale;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(thumbFill);
            canvas.drawCircle(cx, getHeight() / 2f, tr, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(ringWidth * thumbScale);
            paint.setColor(thumbRing);
            canvas.drawCircle(cx, getHeight() / 2f, tr - ringWidth * thumbScale / 2f, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    public static int alpha(int color, float a) {
        return Color.argb((int) (255 * a), Color.red(color), Color.green(color), Color.blue(color));
    }
}
