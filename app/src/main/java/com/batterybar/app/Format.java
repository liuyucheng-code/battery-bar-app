package com.batterybar.app;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * 时间、时长、速度的格式化工具。
 */
public final class Format {

    private static final SimpleDateFormat TIME = new SimpleDateFormat("HH:mm", Locale.CHINA);
    private static final SimpleDateFormat MONTH_DAY = new SimpleDateFormat("M 月 d 日", Locale.CHINA);
    private static final SimpleDateFormat STAMP = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA);

    private static final String[] WEEK = {"周日", "周一", "周二", "周三", "周四", "周五", "周六"};

    private Format() {
    }

    /** 07:12 */
    public static String time(long ms) {
        return TIME.format(new Date(ms));
    }

    /** 2026-12-05 07:12 */
    public static String stamp(long ms) {
        return STAMP.format(new Date(ms));
    }

    /** 1h26m / 45m */
    public static String duration(long ms) {
        long totalMin = Math.max(0, ms) / 60_000L;
        long h = totalMin / 60;
        long m = totalMin % 60;
        if (h <= 0) {
            return m + "m";
        }
        return h + "h" + (m < 10 ? "0" + m : String.valueOf(m)) + "m";
    }

    /** 1 小时 26 分 / 45 分钟 */
    public static String durationCn(long ms) {
        long totalMin = Math.max(0, ms) / 60_000L;
        long h = totalMin / 60;
        long m = totalMin % 60;
        if (h <= 0) {
            return m + " 分钟";
        }
        if (m == 0) {
            return h + " 小时";
        }
        return h + " 小时 " + m + " 分";
    }

    /** 61 */
    public static int speedValue(double percentPerHour) {
        return (int) Math.round(percentPerHour);
    }

    /** 61%/h */
    public static String speed(double percentPerHour) {
        return speedValue(percentPerHour) + "%/h";
    }

    /** 温度（入参是 0.1℃ 整数）→ 34.5，用于 CSV */
    public static String tempValue(int tenths) {
        return String.format(Locale.CHINA, "%.1f", tenths / 10f);
    }

    /** 温度（入参是 0.1℃ 整数）→ 34.5℃ */
    public static String temp(int tenths) {
        return tempValue(tenths) + "℃";
    }

    /** 今天 / 昨天 / 12 月 3 日 */
    public static String dayLabel(long ms) {
        Calendar now = Calendar.getInstance();
        Calendar target = Calendar.getInstance();
        target.setTimeInMillis(ms);

        if (sameDay(now, target)) {
            return "今天";
        }
        Calendar yesterday = Calendar.getInstance();
        yesterday.add(Calendar.DAY_OF_YEAR, -1);
        if (sameDay(yesterday, target)) {
            return "昨天";
        }
        return MONTH_DAY.format(new Date(ms));
    }

    /** 周六 */
    public static String weekday(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        return WEEK[c.get(Calendar.DAY_OF_WEEK) - 1];
    }

    /** 今天 · 12 月 5 日 周六 */
    public static String dayHeader(long ms) {
        String label = dayLabel(ms);
        String rest = label.startsWith("今天") || label.startsWith("昨天")
                ? MONTH_DAY.format(new Date(ms))
                : label;
        return label + " · " + rest + " " + weekday(ms);
    }

    public static boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    /** 把时长换成「2.4h」这种短标签，用于柱状图。 */
    public static String hoursLabel(long minutes) {
        if (minutes <= 0) {
            return "-";
        }
        double h = minutes / 60d;
        if (h < 1) {
            return Math.round(minutes) + "m";
        }
        return String.format(Locale.CHINA, "%.1fh", h);
    }
}
