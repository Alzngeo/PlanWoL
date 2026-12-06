package com.planwol.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** iOS / Miuix style switch used by the settings rows. */
public final class Toggle extends View {
    public interface OnCheckedChangeListener {
        void onCheckedChanged(Toggle toggle, boolean checked);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF track = new RectF();
    private final RectF knob = new RectF();
    private boolean checked;
    private float position;
    private int onColor = 0xFF3C7DF2;
    private int offColor = 0xFFD1D1D6;
    private int knobColor = 0xFFFFFFFF;
    private OnCheckedChangeListener listener;
    private ValueAnimator animator;
    private final int size;

    public Toggle(Context context) {
        super(context);
        setClickable(true);
        setFocusable(true);
        size = Math.round(32 * getResources().getDisplayMetrics().density);
        setPadding(0, 0, 0, 0);
    }

    public void setColors(int on, int off, int knob) {
        onColor = on;
        offColor = off;
        knobColor = knob;
        invalidate();
    }

    public boolean isChecked() {
        return checked;
    }

    public void setChecked(boolean value) {
        setChecked(value, false);
    }

    public void setChecked(boolean value, boolean animate) {
        if (checked == value) {
            position = value ? 1f : 0f;
            invalidate();
            return;
        }
        checked = value;
        if (animate) {
            if (animator != null) animator.cancel();
            animator = ValueAnimator.ofFloat(position, value ? 1f : 0f);
            animator.setDuration(160);
            animator.setInterpolator(new DecelerateInterpolator());
            animator.addUpdateListener(animation -> {
                position = (float) animation.getAnimatedValue();
                invalidate();
            });
            animator.start();
        } else {
            position = value ? 1f : 0f;
            invalidate();
        }
    }

    public void setOnCheckedChangeListener(OnCheckedChangeListener value) {
        listener = value;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = Math.round(size * 52f / 32f);
        setMeasuredDimension(width, size);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float height = getHeight();
        float width = getWidth();
        float radius = height / 2f;
        track.set(0, 0, width, height);
        int color = blend(offColor, onColor, position);
        paint.setColor(color);
        canvas.drawRoundRect(track, radius, radius, paint);

        float knobRadius = radius - dp(2);
        float left = dp(2) + position * (width - height);
        knob.set(left, dp(2), left + knobRadius * 2, height - dp(2));
        paint.setColor(knobColor);
        paint.setShadowLayer(dp(1.5f), 0, dp(1), 0x33000000);
        canvas.drawOval(knob, paint);
        paint.clearShadowLayer();
    }

    private int blend(int from, int to, float ratio) {
        int alpha = (int) (((from >>> 24) & 0xFF) * (1 - ratio) + ((to >>> 24) & 0xFF) * ratio);
        int red = (int) (((from >> 16) & 0xFF) * (1 - ratio) + ((to >> 16) & 0xFF) * ratio);
        int green = (int) (((from >> 8) & 0xFF) * (1 - ratio) + ((to >> 8) & 0xFF) * ratio);
        int blue = (int) ((from & 0xFF) * (1 - ratio) + (to & 0xFF) * ratio);
        return (alpha << 24) | (red << 16) | (green << 8) | blue;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    public boolean performClick() {
        setChecked(!checked, true);
        if (listener != null) listener.onCheckedChanged(this, checked);
        return true;
    }
}
