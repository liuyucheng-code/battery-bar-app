package com.batterybar.app;

/**
 * 一次充电会话（从插上充电器到拔掉 / 充满）。
 * <p>
 * 会话没有结束时 endMs 为 0，表示「正在进行中」。
 */
public class ChargeSession {

    /** 会话结束原因：仍在进行 */
    public static final int REASON_ACTIVE = 0;
    /** 会话结束原因：拔掉了充电器 */
    public static final int REASON_UNPLUGGED = 1;
    /** 会话结束原因：充到 100% */
    public static final int REASON_FULL = 2;
    /** 会话结束原因：服务未运行导致记录中断 */
    public static final int REASON_INTERRUPTED = 3;

    public long id;
    public long startMs;
    public long endMs;
    public int startLevel;
    public int endLevel;
    public int endReason;

    public boolean isActive() {
        return endMs <= 0;
    }

    /** 充电时长（毫秒）。进行中的会话算到当前时刻。 */
    public long durationMs() {
        long end = isActive() ? System.currentTimeMillis() : endMs;
        return Math.max(0, end - startMs);
    }

    /** 充入的电量百分比，可能为负（拔掉前电量下降）。 */
    public int gain() {
        return endLevel - startLevel;
    }

    /** 平均充电速度：% / 小时。时长太短时返回 0。 */
    public double avgSpeed() {
        long ms = durationMs();
        if (ms < 60_000L) {
            return 0;
        }
        return gain() * 3600_000d / ms;
    }

    /** 结束原因的中文说明，用于详情页标记。 */
    public String reasonText() {
        switch (endReason) {
            case REASON_UNPLUGGED:
                return "拔掉电源";
            case REASON_FULL:
                return "已充满";
            case REASON_INTERRUPTED:
                return "服务中断";
            default:
                return "充电中";
        }
    }
}
