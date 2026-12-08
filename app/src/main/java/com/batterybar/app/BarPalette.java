package com.batterybar.app;

/**
 * 电量条的颜色规则。
 * <p>
 * 规则（按电量从高到低）：
 * <ul>
 *   <li>≥ 80%：纯绿 #00FF00</li>
 *   <li>&lt; 20%：纯红 #FF0000</li>
 *   <li>20% ~ 80%：沿「绿 → 青 → 蓝 → 蓝紫 → 品红 → 红」这条长路径过渡</li>
 * </ul>
 * 为了让过渡更平滑，做了两件事：
 * <ol>
 *   <li>整段用 smoothstep 缓动，色标接缝处不会出现「折线感」；</li>
 *   <li>在 linear-light（线性光）空间里插值，避免中间色发灰发脏。</li>
 * </ol>
 */
public final class BarPalette {

    /** 低于这个电量用纯红。 */
    public static final float LOW = 20f;
    /** 高于这个电量用纯绿。 */
    public static final float HIGH = 80f;

    /** 色标位置（电量 %），从低到高。六段均分，正好把 20~80 切成 5 段。 */
    private static final float[] STOPS = {20f, 32f, 44f, 56f, 68f, 80f};

    /** 对应的颜色，从低到高：红 → 品红 → 蓝紫 → 蓝 → 青 → 绿。 */
    private static final int[] COLORS = {
            0xFFFF0000, // 红   rgb(255,0,0)
            0xFFFF00FF, // 品红 rgb(255,0,255)
            0xFF8000FF, // 蓝紫 rgb(128,0,255)
            0xFF0000FF, // 蓝   rgb(0,0,255)
            0xFF00FFFF, // 青   rgb(0,255,255)
            0xFF00FF00  // 绿   rgb(0,255,0)
    };

    private BarPalette() {
    }

    /** 取某个电量对应的电量条颜色（不含透明度）。 */
    public static int colorFor(float level) {
        if (level >= HIGH) {
            return COLORS[COLORS.length - 1];
        }
        if (level <= LOW) {
            return COLORS[0];
        }

        int i = 0;
        while (i < STOPS.length - 2 && level > STOPS[i + 1]) {
            i++;
        }
        float t = (level - STOPS[i]) / (STOPS[i + 1] - STOPS[i]);
        return blend(COLORS[i], COLORS[i + 1], smoothstep(t));
    }

    /** 在原色上套一个透明度（0~255）。 */
    public static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    /** smoothstep：两端切线为 0，色标之间过渡没有明显折角。 */
    private static float smoothstep(float t) {
        float x = Math.max(0f, Math.min(1f, t));
        return x * x * (3f - 2f * x);
    }

    /** 在线性光空间里插值两个颜色，视觉上更均匀。 */
    private static int blend(int from, int to, float t) {
        int r = channel(
                toLinear((from >> 16) & 0xFF), toLinear((to >> 16) & 0xFF), t);
        int g = channel(
                toLinear((from >> 8) & 0xFF), toLinear((to >> 8) & 0xFF), t);
        int b = channel(
                toLinear(from & 0xFF), toLinear(to & 0xFF), t);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static int channel(float a, float b, float t) {
        return toSrgb(a + (b - a) * t);
    }

    private static float toLinear(int value) {
        float c = value / 255f;
        return c <= 0.04045f ? c / 12.92f : (float) Math.pow((c + 0.055f) / 1.055f, 2.4f);
    }

    private static int toSrgb(float linear) {
        float c = linear <= 0.0031308f
                ? linear * 12.92f
                : 1.055f * (float) Math.pow(linear, 1 / 2.4f) - 0.055f;
        int v = Math.round(c * 255f);
        return Math.max(0, Math.min(255, v));
    }
}
