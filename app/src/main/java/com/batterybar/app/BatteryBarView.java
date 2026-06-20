package com.batterybar.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.util.AttributeSet;
import android.view.View;

/**
 * 自定义电量条 View —— 在屏幕顶部画一条彩色横杠，长度代表电量百分比。
 * <p>
 * 电量 >= 20% 时显示绿色，低于 20% 时显示红色。
 */
public class BatteryBarView extends View {

    private float batteryLevel = 100f;
    private final Paint paint;

    private static final int COLOR_GREEN = Color.parseColor("#4CAF50");
    private static final int COLOR_RED = Color.parseColor("#F44336");
    private static final float LOW_BATTERY_THRESHOLD = 20f;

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
     * 设置后立即触发重绘。
     */
    public void setBatteryLevel(float level) {
        this.batteryLevel = Math.max(0f, Math.min(100f, level));
        invalidate();
    }

    /**
     * 绘制电量条：根据电量百分比计算宽度，低于 20% 用红色，否则用绿色。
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

        paint.setColor(batteryLevel < LOW_BATTERY_THRESHOLD ? COLOR_RED : COLOR_GREEN);

        float barWidth = (batteryLevel / 100f) * width;
        canvas.drawRect(0f, 0f, barWidth, (float) height, paint);
    }
}