package com.batterybar.app;

import android.content.Context;
import android.os.BatteryManager;

/**
 * 充电会话的记录器：根据系统电量广播判断「开始充电 / 继续充电 / 结束充电」，
 * 并按每分钟一个点 + 电量每变化 1% 补一个点的规则采样。
 * <p>
 * <b>充电时间的口径：充到 100% 就算结束，不等拔电源。</b>
 * 也就是说「充电时长」= 插上充电器 → 电量到 100% 的这段时间，
 * 「平均速度」= 这段时间里充进去的电量 / 这段时间，拔掉电源之后的静置时间不计入。
 * <p>
 * 只由 {@link BatteryBarService} 调用，全部在主线程执行，数据库操作都很小。
 */
public final class ChargeRecorder {

    /** 两次采样之间的最小间隔。 */
    private static final long MIN_POINT_INTERVAL_MS = 60_000L;
    /** 超过这么久没有新数据，认为上次的会话已经断了（服务被杀 / 关机）。 */
    private static final long STALE_MS = 30 * 60_000L;

    private static Long activeId;
    private static long lastTs;
    private static int lastLevel = -1;

    private ChargeRecorder() {
    }

    /**
     * 服务启动时调用：接续上次没写完的会话，或把过期的会话标记成中断。
     */
    public static void onServiceStart(Context context) {
        ChargeStore store = ChargeStore.get(context);
        activeId = null;
        resumeIfPossible(store, System.currentTimeMillis());
        store.prune();
    }

    /**
     * 收到电量变化 / 定时采样时调用。
     *
     * @param level       当前电量 0~100
     * @param status      BatteryManager.BATTERY_STATUS_*
     * @param plugged     是否插着充电器
     * @param tempTenths  电池温度（0.1℃），广播没带温度时传 {@link ChargeStore#NO_TEMP}
     */
    public static void onBattery(Context context, int level, int status, boolean plugged,
                                 int tempTenths, long now) {
        ChargeStore store = ChargeStore.get(context);
        int pct = Math.max(0, Math.min(100, level));

        boolean full = status == BatteryManager.BATTERY_STATUS_FULL || pct >= 100;
        boolean charging = plugged
                && (status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL);

        // 1) 充满：会话在「电量到达 100%」这一刻收尾，之后的静置时间不算充电时长
        if (full) {
            if (activeId == null) {
                resumeIfPossible(store, now);
            }
            if (activeId != null) {
                closeActive(store, 100, now, ChargeSession.REASON_FULL);
            }
            // 已经满了，不再开新会话
            return;
        }

        // 2) 没在充电：结束会话（没到 100% 就拔了电源）
        if (!charging) {
            closeActive(store, pct, now, ChargeSession.REASON_UNPLUGGED);
            return;
        }

        // 3) 正常充电：接续 / 新建会话，并采样
        if (activeId == null) {
            resumeIfPossible(store, now);
        }
        if (activeId == null) {
            long id = store.startSession(now, pct, tempTenths);
            if (id > 0) {
                activeId = id;
                lastTs = now;
                lastLevel = pct;
            }
            return;
        }

        if (now - lastTs >= MIN_POINT_INTERVAL_MS || pct != lastLevel) {
            store.addPoint(activeId, now, pct, tempTenths);
            lastTs = now;
            lastLevel = pct;
        }
    }

    /** 当前是否有正在记录的会话。 */
    public static boolean hasActive() {
        return activeId != null;
    }

    /**
     * 用户在列表里删掉了某条记录时调用：如果删的正好是正在记录的那条，
     * 就把内存里的状态一起清掉，避免之后往一条已经不存在的会话里写采样点。
     */
    public static void onSessionDeleted(long sessionId) {
        if (activeId != null && activeId == sessionId) {
            activeId = null;
            lastTs = 0;
            lastLevel = -1;
        }
    }

    /**
     * 从数据库里找未结束的会话，判断是接续还是判定为中断。
     */
    private static void resumeIfPossible(ChargeStore store, long now) {
        ChargeSession active = store.activeSession();
        if (active == null) {
            return;
        }
        long[] last = store.lastPoint(active.id);
        long lastSeen = last == null ? active.startMs : last[0];
        int level = last == null ? active.endLevel : (int) last[1];

        // 已经到 100% 但没写结束的（旧版本留下的），就地补成「已充满」
        if (level >= 100) {
            store.endSession(active.id, lastSeen, 100, ChargeSession.REASON_FULL);
            activeId = null;
            return;
        }

        if (now - lastSeen > STALE_MS) {
            // 中间这段时间没有记录，按「服务中断」收尾，避免画出一段假的平线
            store.endSession(active.id, lastSeen, level, ChargeSession.REASON_INTERRUPTED);
            activeId = null;
            return;
        }
        activeId = active.id;
        lastTs = lastSeen;
        lastLevel = level;
    }

    private static void closeActive(ChargeStore store, int level, long now, int reason) {
        if (activeId == null) {
            // 服务刚启动就被拔掉的情况：补一次判断
            ChargeSession active = store.activeSession();
            if (active == null) {
                return;
            }
            long[] last = store.lastPoint(active.id);
            long endTs = last == null ? active.startMs : last[0];
            int endLevel = last == null ? active.endLevel : (int) last[1];
            if (reason == ChargeSession.REASON_FULL) {
                endLevel = Math.max(endLevel, level);
            }
            store.endSession(active.id, endTs, endLevel, reason);
            return;
        }
        store.endSession(activeId, now, level, reason);
        activeId = null;
        lastLevel = -1;
        lastTs = 0;
    }
}
