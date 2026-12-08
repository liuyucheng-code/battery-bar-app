package com.batterybar.app;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;

/**
 * 一些小的 UI 工具：dp 换算、圆角背景。
 */
public final class Ui {

    private Ui() {
    }

    public static int dp(Context c, float value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable round(Context c, int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(color);
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    public static GradientDrawable roundStroke(Context c, int color, float radiusDp,
                                               int strokeWidthDp, int strokeColor) {
        GradientDrawable d = round(c, color, radiusDp);
        d.setStroke(dp(c, strokeWidthDp), strokeColor);
        return d;
    }

    public static float sp(Context c, float value) {
        return value * c.getResources().getDisplayMetrics().scaledDensity;
    }
}
