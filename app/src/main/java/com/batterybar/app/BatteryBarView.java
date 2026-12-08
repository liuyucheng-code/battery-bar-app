package com.batterybar.app;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * 自定义电量条 View —— 在屏幕顶部画一条彩色横杠，长度代表电量百分比。
 * <p>
 * 颜色规则见 {@link BarPalette}：≥80% 绿，&lt;20% 红，中间沿长路径平滑过渡。
 * 电量变化时颜色会做一个很短的渐变动画，切换时不会「啪」地闪一下。
 */
public class BatteryBarView extends View {

    /** 颜色过渡时长，够短，肉眼感觉是「平滑滑过去」而不是「等一下再变」。 */
    private static final long COLOR_ANIM_MS = 420L;

    private float batteryLevel = 100f;
    private final Paint paint;
    private final ArgbEvaluator argbEvaluator = new ArgbEvaluator();

    /** 当前实际绘制的颜色（动画中间值）。 */
    private int currentColor = BarPalette.colorFor(100f);
    private ValueAnimator colorAnimator;

    /**
     * 在代码中 new BatteryBarView(context) 时调用。
     */
    public BatteryBarView(Context context) {
        super(context);
        paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.FILL);
    }

    /**
     * 从 XML 布局文件中创建 View 时调用（Android 系统自动调用）。
     */
    public BatteryBarView(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.FILL);
    }

    /**
     * 设置当前电量百分比，取值范围 0~100，超出范围会自动修正。
     * 设置后立即触发重绘，并把颜色平滑过渡到新电量对应的颜色。
     */
    public void setBatteryLevel(float level) {
        this.batteryLevel = Math.max(0f, Math.min(100f, level));
        animateTo(BarPalette.colorFor(this.batteryLevel));
        invalidate();
    }

    /** 当前电量对应的目标颜色（给外部做同步展示用）。 */
    public int targetColor() {
        return BarPalette.colorFor(batteryLevel);
    }

    private void animateTo(int target) {
        if (target == currentColor) {
            return;
        }
        if (colorAnimator != null) {
            colorAnimator.cancel();
            colorAnimator = null;
        }
        if (!isAttachedToWindow()) {
            currentColor = target;
            return;
        }
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        final int from = currentColor;
        animator.setDuration(COLOR_ANIM_MS);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            currentColor = (Integer) argbEvaluator.evaluate(f, from, target);
            invalidate();
        });
        animator.start();
        colorAnimator = animator;
    }

    @Override
    protected void onDetachedFromWindow() {
        if (colorAnimator != null) {
            colorAnimator.cancel();
            colorAnimator = null;
        }
        super.onDetachedFromWindow();
    }

    /**
     * 绘制电量条：根据电量百分比计算宽度，颜色按 {@link BarPalette} 规则取。
     * 每次绘制前先清空画布，避免电量下降时旧条残留造成重影。
     */
    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        int width = getWidth();
        int height = getHeight();

        if (width <= 0 || height <= 0) {
            return;
        }

        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);

        if (batteryLevel <= 0f) {
            return;
        }

        paint.setColor(currentColor);

        float barWidth = (batteryLevel / 100f) * width;
        canvas.drawRect(0f, 0f, barWidth, (float) height, paint);
    }
}
