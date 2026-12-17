package com.batterybar.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * 充电曲线图。
 * <p>
 * 两种模式：电量曲线（渐变面积 + 80% 涓流分界 + 手指拖动读数）和充电速度（分段柱状图）。
 * 全部用 Canvas 自己画，不依赖第三方图表库。
 */
public class ChargeChartView extends View {

    public static final int MODE_BATTERY = 0;
    public static final int MODE_SPEED = 1;

    private static final int SPEED_BUCKETS = 12;

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bandPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bandTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tipLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tipBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tipTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint emptyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint avgLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tempPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tempDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tempLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path curvePath = new Path();
    private final Path areaPath = new Path();
    private final Path tempPath = new Path();
    private final RectF rect = new RectF();

    private float padL;
    private float padR;
    private float padT;
    private float padB;
    private float density;

    private List<long[]> points = new ArrayList<>();
    private long startMs;
    private long endMs;
    private int mode = MODE_BATTERY;
    private int tipIndex = -1;
    /** 本次会话是否有温度数据；老记录没有温度就不画右轴。 */
    private boolean hasTemp;
    private float tempLo;
    private float tempHi;

    public ChargeChartView(Context context) {
        super(context);
        init();
    }

    public ChargeChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        density = getResources().getDisplayMetrics().density;
        padL = Ui.dp(getContext(), 34);
        padR = Ui.dp(getContext(), 14);
        padT = Ui.dp(getContext(), 12);
        padB = Ui.dp(getContext(), 28);

        gridPaint.setColor(0xFFEDF0F4);
        gridPaint.setStrokeWidth(density);

        labelPaint.setColor(0xFFA3ADB9);
        labelPaint.setTextSize(Ui.sp(getContext(), 9.5f));
        labelPaint.setTextAlign(Paint.Align.RIGHT);

        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(Ui.dp(getContext(), 2.4f));
        linePaint.setColor(0xFF43A047);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setStrokeJoin(Paint.Join.ROUND);

        fillPaint.setStyle(Paint.Style.FILL);

        dotFillPaint.setStyle(Paint.Style.FILL);
        dotFillPaint.setColor(Color.WHITE);
        dotStrokePaint.setStyle(Paint.Style.STROKE);
        dotStrokePaint.setStrokeWidth(Ui.dp(getContext(), 2.2f));
        dotStrokePaint.setColor(0xFF2E7D32);
        haloPaint.setStyle(Paint.Style.FILL);
        haloPaint.setColor(0x2A4CAF50);

        bandPaint.setColor(0x0D2E7D32);
        bandTextPaint.setColor(0xFF9BB8A0);
        bandTextPaint.setTextSize(Ui.sp(getContext(), 9f));

        tipLinePaint.setStyle(Paint.Style.STROKE);
        tipLinePaint.setStrokeWidth(density);
        tipLinePaint.setColor(0x8C4CAF50);
        tipLinePaint.setPathEffect(new DashPathEffect(new float[]{density * 3, density * 3}, 0));

        tipBgPaint.setColor(0xE61B2A20);
        tipTextPaint.setColor(Color.WHITE);
        tipTextPaint.setTextSize(Ui.sp(getContext(), 10.5f));
        tipTextPaint.setTextAlign(Paint.Align.CENTER);

        emptyPaint.setColor(0xFF9AA3AF);
        emptyPaint.setTextSize(Ui.sp(getContext(), 13f));
        emptyPaint.setTextAlign(Paint.Align.CENTER);

        avgLinePaint.setStyle(Paint.Style.STROKE);
        avgLinePaint.setStrokeWidth(density * 1.2f);
        avgLinePaint.setColor(0xFFF0A24B);
        avgLinePaint.setPathEffect(new DashPathEffect(new float[]{density * 3, density * 3}, 0));

        tempPaint.setStyle(Paint.Style.STROKE);
        tempPaint.setStrokeWidth(Ui.dp(getContext(), 1.9f));
        tempPaint.setColor(0xFFF08A24);
        tempPaint.setStrokeCap(Paint.Cap.ROUND);
        tempPaint.setStrokeJoin(Paint.Join.ROUND);

        tempDotPaint.setStyle(Paint.Style.FILL);
        tempDotPaint.setColor(0xFFF08A24);

        tempLabelPaint.setColor(0xFFD9822B);
        tempLabelPaint.setTextSize(Ui.sp(getContext(), 9.5f));
        tempLabelPaint.setTextAlign(Paint.Align.LEFT);
    }

    /**
     * 设置数据；points 每条是 {时间戳, 电量, 温度}，按时间升序。
     * 温度是 0.1℃ 整数，没有温度的点为 {@link ChargeStore#NO_TEMP}。
     */
    public void setData(List<long[]> pts, long start, long end) {
        points = pts == null ? new ArrayList<>() : pts;
        startMs = start;
        endMs = end;
        tipIndex = -1;
        computeTempRange();
        invalidate();
    }

    /** 按本次数据算温度轴的上下界：上下各留 2℃，取 5℃ 整数刻度，区间至少 10℃、且为 10 的倍数。 */
    private void computeTempRange() {
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        for (long[] p : points) {
            if (p.length < 3 || p[2] == ChargeStore.NO_TEMP) {
                continue;
            }
            int t = (int) p[2];
            if (t < min) {
                min = t;
            }
            if (t > max) {
                max = t;
            }
        }
        hasTemp = min != Integer.MAX_VALUE;
        if (!hasTemp) {
            return;
        }
        float lo = (float) (Math.floor((min / 10f - 2f) / 5f) * 5f);
        float hi = (float) (Math.ceil((max / 10f + 2f) / 5f) * 5f);
        if (hi - lo < 10f) {
            hi = lo + 10f;
        }
        hi = lo + (float) (Math.ceil((hi - lo) / 10f) * 10f);
        tempLo = lo;
        tempHi = hi;
    }

    public void setMode(int newMode) {
        mode = newMode;
        tipIndex = -1;
        invalidate();
    }

    public int getMode() {
        return mode;
    }

    // ------------------------------------------------------------------
    // 绘制
    // ------------------------------------------------------------------

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        float left = padL;
        float right = (mode == MODE_BATTERY && hasTemp)
                ? w - Ui.dp(getContext(), 36) : w - padR;
        float top = padT;
        float bottom = h - padB;

        if (points.size() < 2 || endMs <= startMs) {
            canvas.drawText("这次充电没有足够的采样点", w / 2f, h / 2f, emptyPaint);
            return;
        }

        if (mode == MODE_SPEED) {
            drawSpeed(canvas, left, right, top, bottom);
        } else {
            drawBattery(canvas, left, right, top, bottom);
        }
    }

    private void drawBattery(Canvas canvas, float left, float right, float top, float bottom) {
        // 80% 以上是涓流区
        canvas.drawRect(left, top, right, yOf(80, top, bottom), bandPaint);
        canvas.drawText("涓流区 80% ↑", left + Ui.dp(getContext(), 6),
                top + Ui.sp(getContext(), 9), bandTextPaint);

        for (int v = 0; v <= 100; v += 25) {
            float y = yOf(v, top, bottom);
            canvas.drawLine(left, y, right, y, gridPaint);
            canvas.drawText(String.valueOf(v), left - Ui.dp(getContext(), 6),
                    y + Ui.dp(getContext(), 3.4f), labelPaint);
        }

        curvePath.reset();
        for (int i = 0; i < points.size(); i++) {
            long[] p = points.get(i);
            float x = xOf(p[0], left, right);
            float y = yOf(p[1], top, bottom);
            if (i == 0) {
                curvePath.moveTo(x, y);
            } else {
                curvePath.lineTo(x, y);
            }
        }

        areaPath.set(curvePath);
        areaPath.lineTo(xOf(endMs, left, right), bottom);
        areaPath.lineTo(xOf(startMs, left, right), bottom);
        areaPath.close();

        fillPaint.setShader(new LinearGradient(0, top, 0, bottom,
                0x4D4CAF50, 0x004CAF50, Shader.TileMode.CLAMP));
        canvas.drawPath(areaPath, fillPaint);
        canvas.drawPath(curvePath, linePaint);

        // 起点
        long[] first = points.get(0);
        float sx = xOf(first[0], left, right);
        float sy = yOf(first[1], top, bottom);
        canvas.drawCircle(sx, sy, Ui.dp(getContext(), 3.4f), dotFillPaint);
        dotStrokePaint.setStrokeWidth(Ui.dp(getContext(), 2f));
        dotStrokePaint.setColor(0xFF4CAF50);
        canvas.drawCircle(sx, sy, Ui.dp(getContext(), 3.4f), dotStrokePaint);

        // 终点
        long[] last = points.get(points.size() - 1);
        float ex = xOf(last[0], left, right);
        float ey = yOf(last[1], top, bottom);
        canvas.drawCircle(ex, ey, Ui.dp(getContext(), 8f), haloPaint);
        canvas.drawCircle(ex, ey, Ui.dp(getContext(), 4.2f), dotFillPaint);
        dotStrokePaint.setStrokeWidth(Ui.dp(getContext(), 2.4f));
        dotStrokePaint.setColor(0xFF2E7D32);
        canvas.drawCircle(ex, ey, Ui.dp(getContext(), 4.2f), dotStrokePaint);

        if (hasTemp) {
            drawTempAxis(canvas, right, top, bottom);
            drawTempCurve(canvas, left, right, top, bottom);
        }

        drawXLabels(canvas, left, right, bottom, 5);
        drawTip(canvas, left, right, top, bottom);
    }

    /** 右侧温度刻度：上/中/下三档。 */
    private void drawTempAxis(Canvas canvas, float right, float top, float bottom) {
        float x = right + Ui.dp(getContext(), 5);
        float mid = (tempLo + tempHi) / 2f;
        drawTempTick(canvas, x, tempHi, top, bottom);
        drawTempTick(canvas, x, mid, top, bottom);
        drawTempTick(canvas, x, tempLo, top, bottom);
    }

    private void drawTempTick(Canvas canvas, float x, float tempC, float top, float bottom) {
        float y = yOfTemp(tempC, top, bottom);
        canvas.drawText(Math.round(tempC) + "℃", x, y + Ui.dp(getContext(), 3.4f), tempLabelPaint);
    }

    /** 橙色温度线：叠加在电量曲线上；中间缺温度的点直接断开，不连假线。 */
    private void drawTempCurve(Canvas canvas, float left, float right, float top, float bottom) {
        tempPath.reset();
        boolean down = false;
        boolean any = false;
        float lastX = 0;
        float lastY = 0;
        for (int i = 0; i < points.size(); i++) {
            long[] p = points.get(i);
            if (p.length < 3 || p[2] == ChargeStore.NO_TEMP) {
                down = false;
                continue;
            }
            float x = xOf(p[0], left, right);
            float y = yOfTemp(p[2] / 10f, top, bottom);
            if (!down) {
                tempPath.moveTo(x, y);
                down = true;
            } else {
                tempPath.lineTo(x, y);
            }
            lastX = x;
            lastY = y;
            any = true;
        }
        if (!any) {
            return;
        }
        canvas.drawPath(tempPath, tempPaint);
        canvas.drawCircle(lastX, lastY, Ui.dp(getContext(), 2.4f), tempDotPaint);
    }

    private void drawSpeed(Canvas canvas, float left, float right, float top, float bottom) {
        int n = SPEED_BUCKETS;
        long span = endMs - startMs;
        long step = span / n;

        float[] rates = new float[n];
        float maxRate = 0;
        float avgGain = 0;
        float avgHours = 0;

        for (int i = 0; i < n; i++) {
            long t1 = startMs + i * step;
            long t2 = Math.min(endMs, startMs + (i + 1) * step);
            if (t2 <= t1) {
                rates[i] = 0;
                continue;
            }
            float v1 = levelAt(t1);
            float v2 = levelAt(t2);
            float hours = (t2 - t1) / 3600_000f;
            rates[i] = hours > 0 ? (v2 - v1) / hours : 0;
            maxRate = Math.max(maxRate, rates[i]);
            avgGain += v2 - v1;
            avgHours += hours;
        }
        float avg = avgHours > 0 ? avgGain / avgHours : 0;
        float scale = Math.max(40, (float) Math.ceil(maxRate / 20f) * 20f);

        // 坐标轴
        canvas.drawLine(left, bottom, right, bottom, gridPaint);
        canvas.drawText("0", left - Ui.dp(getContext(), 6), bottom + Ui.dp(getContext(), 3.4f), labelPaint);
        canvas.drawText(String.valueOf((int) scale), left - Ui.dp(getContext(), 6),
                top + Ui.dp(getContext(), 4f), labelPaint);

        float slot = (right - left) / n;
        float barW = Math.min(Ui.dp(getContext(), 14), slot * 0.55f);
        for (int i = 0; i < n; i++) {
            if (rates[i] <= 0) {
                continue;
            }
            float barH = Math.max(Ui.dp(getContext(), 2), rates[i] / scale * (bottom - top - Ui.dp(getContext(), 8)));
            float x = left + i * slot + (slot - barW) / 2f;
            int color = i >= n - 3 ? 0xFFA5D6A7 : 0xFF4CAF50;
            fillPaint.setShader(null);
            fillPaint.setColor(color);
            fillPaint.setStyle(Paint.Style.FILL);
            rect.set(x, bottom - barH, x + barW, bottom);
            canvas.drawRoundRect(rect, Ui.dp(getContext(), 3), Ui.dp(getContext(), 3), fillPaint);
        }

        if (avg > 0) {
            float avgY = bottom - Math.min(1f, avg / scale) * (bottom - top - Ui.dp(getContext(), 8));
            canvas.drawLine(left, avgY, right, avgY, avgLinePaint);
            Paint text = new Paint(labelPaint);
            text.setColor(0xFFD08A38);
            text.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText("均值 " + Math.round(avg), right, avgY - Ui.dp(getContext(), 4), text);
        }

        drawXLabels(canvas, left, right, bottom, 3);
    }

    private void drawXLabels(Canvas canvas, float left, float right, float bottom, int count) {
        long span = endMs - startMs;
        for (int i = 0; i < count; i++) {
            float f = count == 1 ? 0 : i / (float) (count - 1);
            long ts = startMs + (long) (span * f);
            float x = left + f * (right - left);
            labelPaint.setTextAlign(i == 0 ? Paint.Align.LEFT
                    : (i == count - 1 ? Paint.Align.RIGHT : Paint.Align.CENTER));
            canvas.drawText(Format.time(ts), x, bottom + Ui.sp(getContext(), 16), labelPaint);
        }
        labelPaint.setTextAlign(Paint.Align.RIGHT);
    }

    private void drawTip(Canvas canvas, float left, float right, float top, float bottom) {
        if (tipIndex < 0 || tipIndex >= points.size()) {
            return;
        }
        long[] p = points.get(tipIndex);
        float x = xOf(p[0], left, right);
        float y = yOf(p[1], top, bottom);

        canvas.drawLine(x, top, x, bottom, tipLinePaint);

        canvas.drawCircle(x, y, Ui.dp(getContext(), 4.4f), dotFillPaint);
        dotStrokePaint.setStrokeWidth(Ui.dp(getContext(), 2.2f));
        dotStrokePaint.setColor(0xFF2E7D32);
        canvas.drawCircle(x, y, Ui.dp(getContext(), 4.4f), dotStrokePaint);

        boolean tipHasTemp = p.length > 2 && p[2] != ChargeStore.NO_TEMP;
        if (tipHasTemp) {
            float ty = yOfTemp(p[2] / 10f, top, bottom);
            canvas.drawCircle(x, ty, Ui.dp(getContext(), 3.8f), dotFillPaint);
            dotStrokePaint.setColor(0xFFF08A24);
            canvas.drawCircle(x, ty, Ui.dp(getContext(), 3.8f), dotStrokePaint);
        }

        String text = Format.time(p[0]) + " · " + p[1] + "%";
        if (tipHasTemp) {
            text += " · " + Format.temp((int) p[2]);
        }
        float tw = tipTextPaint.measureText(text);
        float bw = tw + Ui.dp(getContext(), 18);
        float bh = Ui.dp(getContext(), 24);
        float bx = Math.max(left, Math.min(x - bw / 2f, right - bw));
        float by = Math.max(top + Ui.dp(getContext(), 2), y - Ui.dp(getContext(), 36));

        rect.set(bx, by, bx + bw, by + bh);
        canvas.drawRoundRect(rect, Ui.dp(getContext(), 7), Ui.dp(getContext(), 7), tipBgPaint);
        float baseline = by + bh / 2f - (tipTextPaint.ascent() + tipTextPaint.descent()) / 2f;
        canvas.drawText(text, bx + bw / 2f, baseline, tipTextPaint);
    }

    // ------------------------------------------------------------------
    // 坐标换算 / 交互
    // ------------------------------------------------------------------

    private float xOf(long ts, float left, float right) {
        float ratio = (ts - startMs) / (float) (endMs - startMs);
        return left + Math.max(0, Math.min(1, ratio)) * (right - left);
    }

    private float yOf(float level, float top, float bottom) {
        return top + (1 - Math.max(0, Math.min(100, level)) / 100f) * (bottom - top);
    }

    /** 温度 → 纵坐标（右轴）。 */
    private float yOfTemp(float tempC, float top, float bottom) {
        float ratio = (tempC - tempLo) / (tempHi - tempLo);
        ratio = Math.max(0, Math.min(1, ratio));
        return top + (1 - ratio) * (bottom - top);
    }

    /** 某一时刻的电量，用相邻采样点线性插值。 */
    private float levelAt(long ts) {
        if (points.isEmpty()) {
            return 0;
        }
        if (ts <= points.get(0)[0]) {
            return points.get(0)[1];
        }
        for (int i = 1; i < points.size(); i++) {
            long[] p = points.get(i);
            if (p[0] >= ts) {
                long[] prev = points.get(i - 1);
                long dt = p[0] - prev[0];
                if (dt <= 0) {
                    return p[1];
                }
                float r = (ts - prev[0]) / (float) dt;
                return prev[1] + (p[1] - prev[1]) * r;
            }
        }
        return points.get(points.size() - 1)[1];
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (mode != MODE_BATTERY || points.size() < 2) {
            return super.onTouchEvent(event);
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE:
                updateTip(event.getX());
                return true;
            default:
                return true;
        }
    }

    private void updateTip(float x) {
        float left = padL;
        float right = hasTemp ? getWidth() - Ui.dp(getContext(), 36) : getWidth() - padR;
        if (right <= left) {
            return;
        }
        x = Math.max(left, Math.min(right, x));
        float ratio = (x - left) / (right - left);
        long ts = startMs + (long) ((endMs - startMs) * ratio);

        int best = 0;
        long bestDiff = Long.MAX_VALUE;
        for (int i = 0; i < points.size(); i++) {
            long diff = Math.abs(points.get(i)[0] - ts);
            if (diff < bestDiff) {
                bestDiff = diff;
                best = i;
            }
        }
        tipIndex = best;
        invalidate();
    }
}
