package com.batterybar.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * 充电记录的本地存储：一次充电 = 一个 session，采样点存在 point 表里。
 * <p>
 * 全部数据只在本机，不联网；只保留最近 90 天、最多 100 次会话。
 */
public class ChargeStore {

    private static final String DB_NAME = "charge_history.db";
    /**
     * v2：历史会话改成「充到 100% 就算结束」。
     * v3：point 表增加 temp 列（0.1℃ 整数，NULL 表示该点没有温度数据）。
     */
    private static final int DB_VERSION = 3;

    /** 采样点没有温度数据时的占位值（个别机型广播不带温度）。 */
    public static final int NO_TEMP = Integer.MIN_VALUE;

    public static final int MAX_DAYS = 90;
    public static final int MAX_SESSIONS = 100;

    private static ChargeStore instance;

    private final DbHelper helper;

    private ChargeStore(Context context) {
        helper = new DbHelper(context.getApplicationContext());
    }

    public static synchronized ChargeStore get(Context context) {
        if (instance == null) {
            instance = new ChargeStore(context);
        }
        return instance;
    }

    // ------------------------------------------------------------------
    // 写入
    // ------------------------------------------------------------------

    /**
     * 新建一次会话，并写入第一个采样点。返回会话 id。
     *
     * @param tempTenths 电池温度（0.1℃），没有则传 {@link #NO_TEMP}
     */
    public long startSession(long ts, int level, int tempTenths) {
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("started_at", ts);
        v.put("start_level", level);
        v.put("end_level", level);
        v.put("end_reason", ChargeSession.REASON_ACTIVE);
        long id = db.insert("session", null, v);
        if (id > 0) {
            addPoint(id, ts, level, tempTenths);
        }
        return id;
    }

    /** 追加采样点，同时把会话的 end_level 更新成最新电量。 */
    public void addPoint(long sessionId, long ts, int level, int tempTenths) {
        SQLiteDatabase db = helper.getWritableDatabase();
        ContentValues p = new ContentValues();
        p.put("session_id", sessionId);
        p.put("ts", ts);
        p.put("level", level);
        if (tempTenths != NO_TEMP) {
            p.put("temp", tempTenths);
        }
        db.insert("point", null, p);

        ContentValues v = new ContentValues();
        v.put("end_level", level);
        db.update("session", v, "id = ?", new String[]{String.valueOf(sessionId)});
    }

    /** 结束会话。endReason 见 {@link ChargeSession} 里的常量。 */
    public void endSession(long sessionId, long ts, int level, int endReason) {
        SQLiteDatabase db = helper.getWritableDatabase();

        // 收尾点沿用最近一次已知温度，让温度线也能画到结束那一刻
        int lastTemp = lastTemp(sessionId);

        // 补一个收尾采样点，让曲线正好停在结束时的那一刻（比如停在 100%）
        long[] last = lastPoint(sessionId);
        if (last == null || last[0] < ts) {
            ContentValues p = new ContentValues();
            p.put("session_id", sessionId);
            p.put("ts", ts);
            p.put("level", level);
            if (lastTemp != NO_TEMP) {
                p.put("temp", lastTemp);
            }
            db.insert("point", null, p);
        } else if (last[0] == ts && (last[1] != level || lastTemp != NO_TEMP)) {
            ContentValues p = new ContentValues();
            p.put("level", level);
            if (lastTemp != NO_TEMP) {
                p.put("temp", lastTemp);
            }
            db.update("point", p, "session_id = ? AND ts = ?",
                    new String[]{String.valueOf(sessionId), String.valueOf(ts)});
        }

        ContentValues v = new ContentValues();
        v.put("ended_at", ts);
        v.put("end_level", level);
        v.put("end_reason", endReason);
        db.update("session", v, "id = ?", new String[]{String.valueOf(sessionId)});
    }

    /**
     * 删掉一条记录（连同它的采样点）。
     * 删完这条记录就不参与任何统计了，因为统计都是从这张表现算的。
     */
    public void deleteSession(long sessionId) {
        SQLiteDatabase db = helper.getWritableDatabase();
        db.delete("point", "session_id = ?", new String[]{String.valueOf(sessionId)});
        db.delete("session", "id = ?", new String[]{String.valueOf(sessionId)});
    }

    // ------------------------------------------------------------------
    // 读取
    // ------------------------------------------------------------------

    /** 正在进行中的会话，没有则返回 null。 */
    public ChargeSession activeSession() {
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery(
                "SELECT id, started_at, ended_at, start_level, end_level, end_reason "
                        + "FROM session WHERE ended_at IS NULL ORDER BY started_at DESC LIMIT 1", null);
        try {
            return c.moveToFirst() ? read(c) : null;
        } finally {
            c.close();
        }
    }

    /** 最近若干条已结束的会话，按开始时间倒序。 */
    public List<ChargeSession> recentSessions(int limit) {
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery(
                "SELECT id, started_at, ended_at, start_level, end_level, end_reason "
                        + "FROM session WHERE ended_at IS NOT NULL ORDER BY started_at DESC LIMIT " + limit, null);
        List<ChargeSession> list = new ArrayList<>();
        try {
            while (c.moveToNext()) {
                list.add(read(c));
            }
        } finally {
            c.close();
        }
        return list;
    }

    /** 某个时间点之后结束的会话（包含仍进行中的），用于统计。 */
    public List<ChargeSession> sessionsSince(long fromMs) {
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery(
                "SELECT id, started_at, ended_at, start_level, end_level, end_reason "
                        + "FROM session WHERE started_at >= ? ORDER BY started_at DESC",
                new String[]{String.valueOf(fromMs)});
        List<ChargeSession> list = new ArrayList<>();
        try {
            while (c.moveToNext()) {
                list.add(read(c));
            }
        } finally {
            c.close();
        }
        return list;
    }

    /**
     * 会话的全部采样点，每条是 {时间戳, 电量, 温度}。
     * 温度是 0.1℃ 整数，该点没有温度数据时为 {@link #NO_TEMP}。
     */
    public List<long[]> pointsOf(long sessionId) {
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery(
                "SELECT ts, level, temp FROM point WHERE session_id = ? ORDER BY ts ASC",
                new String[]{String.valueOf(sessionId)});
        List<long[]> list = new ArrayList<>();
        try {
            while (c.moveToNext()) {
                list.add(new long[]{c.getLong(0), c.getLong(1),
                        c.isNull(2) ? NO_TEMP : c.getInt(2)});
            }
        } finally {
            c.close();
        }
        return list;
    }

    /** 会话最近一次已知温度（0.1℃），没有则返回 {@link #NO_TEMP}。 */
    private int lastTemp(long sessionId) {
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery(
                "SELECT temp FROM point WHERE session_id = ? AND temp IS NOT NULL ORDER BY ts DESC LIMIT 1",
                new String[]{String.valueOf(sessionId)});
        try {
            return c.moveToFirst() ? c.getInt(0) : NO_TEMP;
        } finally {
            c.close();
        }
    }

    /** 会话最后一个采样点，没有则返回 null。 */
    public long[] lastPoint(long sessionId) {
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery(
                "SELECT ts, level FROM point WHERE session_id = ? ORDER BY ts DESC LIMIT 1",
                new String[]{String.valueOf(sessionId)});
        try {
            return c.moveToFirst() ? new long[]{c.getLong(0), c.getLong(1)} : null;
        } finally {
            c.close();
        }
    }

    public int countSessions() {
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT COUNT(*) FROM session", null);
        try {
            return c.moveToFirst() ? c.getInt(0) : 0;
        } finally {
            c.close();
        }
    }

    public ChargeSession sessionById(long id) {
        SQLiteDatabase db = helper.getReadableDatabase();
        Cursor c = db.rawQuery(
                "SELECT id, started_at, ended_at, start_level, end_level, end_reason "
                        + "FROM session WHERE id = ?", new String[]{String.valueOf(id)});
        try {
            return c.moveToFirst() ? read(c) : null;
        } finally {
            c.close();
        }
    }

    // ------------------------------------------------------------------
    // 清理
    // ------------------------------------------------------------------

    /** 删除超过保留期的会话；正在进行中的会话永远保留。 */
    public void prune() {
        SQLiteDatabase db = helper.getWritableDatabase();
        long cutoff = System.currentTimeMillis() - MAX_DAYS * 24L * 3600_000L;
        db.delete("session", "ended_at IS NOT NULL AND started_at < ?",
                new String[]{String.valueOf(cutoff)});

        Cursor c = db.rawQuery(
                "SELECT id FROM session WHERE ended_at IS NOT NULL ORDER BY started_at DESC LIMIT -1 OFFSET "
                        + MAX_SESSIONS, null);
        List<String> ids = new ArrayList<>();
        try {
            while (c.moveToNext()) {
                ids.add(String.valueOf(c.getLong(0)));
            }
        } finally {
            c.close();
        }
        for (String id : ids) {
            db.delete("session", "id = ?", new String[]{id});
        }

        db.execSQL("DELETE FROM point WHERE session_id NOT IN (SELECT id FROM session)");
    }

    private ChargeSession read(Cursor c) {
        ChargeSession s = new ChargeSession();
        s.id = c.getLong(0);
        s.startMs = c.getLong(1);
        s.endMs = c.isNull(2) ? 0 : c.getLong(2);
        s.startLevel = c.getInt(3);
        s.endLevel = c.getInt(4);
        s.endReason = c.getInt(5);
        return s;
    }

    private static class DbHelper extends SQLiteOpenHelper {

        DbHelper(Context context) {
            super(context, DB_NAME, null, DB_VERSION);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE session ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "started_at INTEGER NOT NULL,"
                    + "ended_at INTEGER,"
                    + "start_level INTEGER NOT NULL,"
                    + "end_level INTEGER NOT NULL,"
                    + "end_reason INTEGER NOT NULL DEFAULT 0)");
            db.execSQL("CREATE TABLE point ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "session_id INTEGER NOT NULL,"
                    + "ts INTEGER NOT NULL,"
                    + "level INTEGER NOT NULL,"
                    + "temp INTEGER)");
            db.execSQL("CREATE INDEX idx_point_session ON point(session_id, ts)");
            db.execSQL("CREATE INDEX idx_session_start ON session(started_at)");
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            if (oldVersion < 2) {
                // 老版本把「拔电源」当成结束时刻，时长和速度都被拉长了。
                // 这里把已经充到 100% 的会话裁剪到第一次到达 100% 的那一刻。
                db.execSQL("UPDATE session SET"
                        + " ended_at = (SELECT MIN(ts) FROM point"
                        + "   WHERE point.session_id = session.id AND point.level >= 100),"
                        + " end_level = 100,"
                        + " end_reason = 2"
                        + " WHERE ended_at IS NOT NULL"
                        + "   AND EXISTS (SELECT 1 FROM point"
                        + "     WHERE point.session_id = session.id AND point.level >= 100)"
                        + "   AND ended_at > (SELECT MIN(ts) FROM point"
                        + "     WHERE point.session_id = session.id AND point.level >= 100)");
            }
            if (oldVersion < 3) {
                // 老采样点没有温度，temp 留 NULL，曲线遇到 NULL 自动断开
                db.execSQL("ALTER TABLE point ADD COLUMN temp INTEGER");
            }
        }
    }
}
