package com.batterybar.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * 统计页的「每日充电时长」柱状图。
 */
public class StatsBarsView extends View {

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private String[] labels = new String[0];
    private long[] values = new long[0];
    private int highlightIndex = -1;

    public StatsBarsView(Context context) {
        super(context);
        init();
    }

    public StatsBarsView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        barPaint.setStyle(Paint.Style.FILL);
        valuePaint.setTextSize(Ui.sp(getContext(), 9.5f));
        valuePaint.setTextAlign(Paint.Align.CENTER);
        valuePaint.setColor(0xFF8B95A3);
        labelPaint.setTextSize(Ui.sp(getContext(), 10f));
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setColor(0xFF9AA3AF);
    }

    public void setData(String[] dayLabels, long[] minutes, int highlight) {
        labels = dayLabels == null ? new String[0] : dayLabels;
        values = minutes == null ? new long[0] : minutes;
        highlightIndex = highlight;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int n = labels.length;
        if (n == 0 || values.length != n) {
            return;
        }
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        float baseline = h - Ui.dp(getContext(), 18);
        float chartTop = Ui.dp(getContext(), 20);
        long max = 1;
        for (long v : values) {
            max = Math.max(max, v);
        }

        float slot = w / (float) n;
        float barW = Math.min(Ui.dp(getContext(), 20), slot * 0.52f);

        for (int i = 0; i < n; i++) {
            float cx = slot * i + slot / 2f;
            float barH = values[i] <= 0 ? Ui.dp(getContext(), 2.5f)
                    : Math.max(Ui.dp(getContext(), 3),
                    values[i] / (float) max * (baseline - chartTop));

            int color = values[i] <= 0 ? 0xFFEDF0F4
                    : (i == highlightIndex ? 0xFF2E7D32 : 0xFF4CAF50);
            barPaint.setColor(color);

            rect.set(cx - barW / 2f, baseline - barH, cx + barW / 2f, baseline);
            canvas.drawRoundRect(rect, Ui.dp(getContext(), 3), Ui.dp(getContext(), 3), barPaint);

            valuePaint.setColor(values[i] <= 0 ? 0xFFC3CCD6 : 0xFF8B95A3);
            canvas.drawText(Format.hoursLabel(values[i]), cx, baseline - barH - Ui.dp(getContext(), 5),
                    valuePaint);

            labelPaint.setColor(i == highlightIndex ? 0xFF2E7D32 : 0xFF9AA3AF);
            canvas.drawText(labels[i], cx, h - Ui.dp(getContext(), 3), labelPaint);
        }
    }
}
