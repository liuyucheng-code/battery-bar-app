package com.batterybar.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * 列表里那一小段曲线缩略图：只画折线和渐变填充，没有坐标轴。
 */
public class SparkView extends View {

    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path curve = new Path();
    private final Path area = new Path();

    private List<long[]> points = new ArrayList<>();

    public SparkView(Context context) {
        super(context);
        init();
    }

    public SparkView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(Ui.dp(getContext(), 1.6f));
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        strokePaint.setColor(0xFF4CAF50);
        fillPaint.setStyle(Paint.Style.FILL);
        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(0xFF4CAF50);
    }

    /** 传进来的每条数据是 {时间戳, 电量}。 */
    public void setPoints(List<long[]> pts) {
        points = pts == null ? new ArrayList<>() : pts;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int n = points.size();
        if (n < 2) {
            return;
        }
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        float pad = Ui.dp(getContext(), 4);
        long firstTs = points.get(0)[0];
        long lastTs = points.get(n - 1)[0];
        float span = Math.max(1, lastTs - firstTs);

        float min = 100, max = 0;
        for (long[] p : points) {
            min = Math.min(min, p[1]);
            max = Math.max(max, p[1]);
        }
        float range = Math.max(6, max - min);

        curve.reset();
        for (int i = 0; i < n; i++) {
            long[] p = points.get(i);
            float x = pad + (p[0] - firstTs) / span * (w - pad * 2);
            float y = (h - pad) - (p[1] - min) / range * (h - pad * 2);
            if (i == 0) {
                curve.moveTo(x, y);
            } else {
                curve.lineTo(x, y);
            }
        }

        area.set(curve);
        area.lineTo(w - pad, h - pad);
        area.lineTo(pad, h - pad);
        area.close();

        fillPaint.setShader(new LinearGradient(0, 0, 0, h,
                0x444CAF50, 0x004CAF50, Shader.TileMode.CLAMP));
        canvas.drawPath(area, fillPaint);

        canvas.drawPath(curve, strokePaint);

        float endY = (h - pad) - (points.get(n - 1)[1] - min) / range * (h - pad * 2);
        canvas.drawCircle(w - pad, endY, Ui.dp(getContext(), 2f), dotPaint);
    }
}
