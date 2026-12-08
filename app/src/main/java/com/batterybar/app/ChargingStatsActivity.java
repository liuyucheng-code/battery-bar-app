package com.batterybar.app;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;
import java.util.List;

/**
 * 充电统计：周 / 月 / 全部的充电次数、时长、平均速度，以及每日时长和时段分布。
 */
public class ChargingStatsActivity extends Activity {

    private static final int PERIOD_WEEK = 0;
    private static final int PERIOD_MONTH = 1;
    private static final int PERIOD_ALL = 2;

    private static final int SEG_DAWN = 0;
    private static final int SEG_MORNING = 1;
    private static final int SEG_AFTERNOON = 2;
    private static final int SEG_EVENING = 3;

    private static final int[] SEG_COLORS = {
            0xFF2E7D32, 0xFF66BB6A, 0xFFA5D6A7, 0xFFC8E6C9
    };

    private int period = PERIOD_WEEK;

    private ChargeStore store;
    private TextView segWeek;
    private TextView segMonth;
    private TextView segAll;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_stats);
        store = ChargeStore.get(this);

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());

        segWeek = findViewById(R.id.seg_week);
        segMonth = findViewById(R.id.seg_month);
        segAll = findViewById(R.id.seg_all);
        segWeek.setOnClickListener(v -> setPeriod(PERIOD_WEEK));
        segMonth.setOnClickListener(v -> setPeriod(PERIOD_MONTH));
        segAll.setOnClickListener(v -> setPeriod(PERIOD_ALL));
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private void setPeriod(int newPeriod) {
        period = newPeriod;
        load();
    }

    // ------------------------------------------------------------------
    // 数据
    // ------------------------------------------------------------------

    private void load() {
        long from = period == PERIOD_WEEK ? weekStart()
                : (period == PERIOD_MONTH ? System.currentTimeMillis() - 30L * 24 * 3600_000L : 0);
        List<ChargeSession> sessions = store.sessionsSince(from);

        int count = 0;
        long totalMs = 0;
        int totalGain = 0;
        for (ChargeSession s : sessions) {
            if (s.isActive()) {
                continue;
            }
            count++;
            totalMs += s.durationMs();
            totalGain += Math.max(0, s.gain());
        }

        double hours = totalMs / 3600_000d;
        double speed = hours > 0.02 ? totalGain / hours : 0;

        setText(R.id.kpi_count, count + " 次");
        setText(R.id.kpi_time, Format.duration(totalMs));
        setText(R.id.kpi_gain, totalGain + "%");
        setText(R.id.kpi_speed, speed > 0 ? Format.speed(speed) : "0%/h");

        applySegmentStyle();
        loadBars(sessions);
        loadDistribution(sessions);
        loadInsight(sessions, count, totalMs);
    }

    private void loadBars(List<ChargeSession> sessions) {
        String[] labels = new String[7];
        long[] minutes = new long[7];

        Calendar day = Calendar.getInstance();
        day.set(Calendar.HOUR_OF_DAY, 0);
        day.set(Calendar.MINUTE, 0);
        day.set(Calendar.SECOND, 0);
        day.set(Calendar.MILLISECOND, 0);
        day.add(Calendar.DAY_OF_YEAR, -6);

        long[] dayStarts = new long[7];
        for (int i = 0; i < 7; i++) {
            dayStarts[i] = day.getTimeInMillis();
            int dow = day.get(Calendar.DAY_OF_WEEK);
            labels[i] = "周" + "日一二三四五六".charAt(dow - 1);
            day.add(Calendar.DAY_OF_YEAR, 1);
        }

        for (ChargeSession s : sessions) {
            if (s.isActive()) {
                continue;
            }
            for (int i = 0; i < 7; i++) {
                long dayEnd = (i == 6) ? Long.MAX_VALUE : dayStarts[i + 1];
                if (s.startMs >= dayStarts[i] && s.startMs < dayEnd) {
                    minutes[i] += s.durationMs() / 60_000L;
                    break;
                }
            }
        }

        StatsBarsView bars = findViewById(R.id.bars);
        bars.setData(labels, minutes, 6);

        long activeDays = 0;
        for (long m : minutes) {
            if (m > 0) {
                activeDays++;
            }
        }
        setText(R.id.tv_bars_sub, "近 7 天 · " + activeDays + " 天有充电");
        setText(R.id.tv_bars_title, "每日充电时长");
    }

    private void loadDistribution(List<ChargeSession> sessions) {
        long[] minutes = new long[4];
        for (ChargeSession s : sessions) {
            if (s.isActive()) {
                continue;
            }
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(s.startMs);
            minutes[segmentOf(c.get(Calendar.HOUR_OF_DAY))] += s.durationMs() / 60_000L;
        }

        LinearLayout bar = findViewById(R.id.dist_bar);
        bar.removeAllViews();
        bar.setClipToOutline(true);

        long total = 0;
        for (long m : minutes) {
            total += m;
        }

        for (int i = 0; i < 4; i++) {
            View seg = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT);
            lp.weight = total == 0 ? 0.0001f : Math.max(0.0001f, minutes[i]);
            seg.setLayoutParams(lp);
            seg.setBackgroundColor(SEG_COLORS[i]);
            bar.addView(seg);
        }

        String[] names = {"凌晨", "上午", "下午", "夜间"};
        int[] dots = {R.id.dot_1, R.id.dot_2, R.id.dot_3, R.id.dot_4};
        int[] texts = {R.id.lg_1, R.id.lg_2, R.id.lg_3, R.id.lg_4};
        for (int i = 0; i < 4; i++) {
            View dot = findViewById(dots[i]);
            dot.setBackground(Ui.round(this, SEG_COLORS[i], 2));
            TextView label = findViewById(texts[i]);
            label.setText(names[i] + " " + (minutes[i] > 0 ? Format.duration(minutes[i] * 60_000L) : "-"));
        }
    }

    private void loadInsight(List<ChargeSession> sessions, int count, long totalMs) {
        if (count == 0) {
            setText(R.id.tv_stats_insight, "还没有足够的记录。插上充电器充几次，这里就会总结你的充电习惯。");
            return;
        }

        ChargeSession fastest = null;
        ChargeSession longest = null;
        for (ChargeSession s : sessions) {
            if (s.isActive() || s.durationMs() < 5 * 60_000L) {
                continue;
            }
            if (fastest == null || s.avgSpeed() > fastest.avgSpeed()) {
                fastest = s;
            }
            if (longest == null || s.durationMs() > longest.durationMs()) {
                longest = s;
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append("这段时间充了 ").append(count).append(" 次，平均每次 ")
                .append(Format.durationCn(totalMs / Math.max(1, count))).append("。");
        if (fastest != null) {
            sb.append("最快的一次是 ").append(Format.dayLabel(fastest.startMs)).append(" ")
                    .append(Format.time(fastest.startMs)).append("，平均 ")
                    .append(Format.speed(fastest.avgSpeed())).append("。");
        }
        if (longest != null && (fastest == null || longest.id != fastest.id)) {
            sb.append("最久的一次用了 ").append(Format.durationCn(longest.durationMs())).append("。");
        }
        setText(R.id.tv_stats_insight, sb.toString());
    }

    private int segmentOf(int hour) {
        if (hour < 6) {
            return SEG_DAWN;
        }
        if (hour < 12) {
            return SEG_MORNING;
        }
        if (hour < 18) {
            return SEG_AFTERNOON;
        }
        return SEG_EVENING;
    }

    private long weekStart() {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        int dayOfWeek = cal.get(Calendar.DAY_OF_WEEK);
        cal.add(Calendar.DAY_OF_YEAR, -((dayOfWeek + 5) % 7));
        return cal.getTimeInMillis();
    }

    private void applySegmentStyle() {
        TextView[] all = {segWeek, segMonth, segAll};
        for (int i = 0; i < all.length; i++) {
            boolean active = i == period;
            all[i].setBackgroundResource(active ? R.drawable.bg_tab_on : 0);
            all[i].setTextColor(active ? 0xFF111827 : 0xFF6B7280);
        }
    }

    private void setText(int id, String text) {
        TextView tv = findViewById(id);
        tv.setText(text);
    }
}
