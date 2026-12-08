package com.batterybar.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * 充电记录列表：本周汇总 + 进行中的会话 + 按天分组的历史记录。
 */
public class ChargingHistoryActivity extends Activity {

    private ChargeStore store;
    private ListView listView;
    private View emptyView;
    private TextView sumCount;
    private TextView sumTime;
    private TextView sumSpeed;

    private final List<Item> items = new ArrayList<>();
    private HistoryAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_history);
        store = ChargeStore.get(this);

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_stats).setOnClickListener(v ->
                startActivity(new Intent(this, ChargingStatsActivity.class)));
        // 汇总条本身就是统计摘要，点它看全量统计
        findViewById(R.id.card_summary).setOnClickListener(v ->
                startActivity(new Intent(this, ChargingStatsActivity.class)));

        sumCount = findViewById(R.id.tv_sum_count);
        sumTime = findViewById(R.id.tv_sum_time);
        sumSpeed = findViewById(R.id.tv_sum_speed);
        listView = findViewById(R.id.list_history);
        emptyView = findViewById(R.id.empty_view);

        adapter = new HistoryAdapter();
        listView.setAdapter(adapter);
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        ChargeSession live = store.activeSession();
        List<ChargeSession> recent = store.recentSessions(ChargeStore.MAX_SESSIONS);

        items.clear();
        if (live != null) {
            items.add(Item.live(live, store.pointsOf(live.id)));
        }

        String currentHeader = null;
        for (ChargeSession s : recent) {
            String header = Format.dayHeader(s.startMs);
            if (!header.equals(currentHeader)) {
                items.add(Item.section(header));
                currentHeader = header;
            }
            items.add(Item.row(s, store.pointsOf(s.id)));
        }

        adapter.notifyDataSetChanged();
        emptyView.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        updateWeekSummary(recent);
    }

    private void updateWeekSummary(List<ChargeSession> recent) {
        long weekStart = weekStart();
        int count = 0;
        long totalMs = 0;
        int totalGain = 0;

        for (ChargeSession s : recent) {
            if (s.startMs < weekStart) {
                continue;
            }
            count++;
            totalMs += s.durationMs();
            totalGain += Math.max(0, s.gain());
        }

        sumCount.setText(String.valueOf(count));
        sumTime.setText(Format.duration(totalMs));
        double hours = totalMs / 3600_000d;
        sumSpeed.setText(hours > 0.05 ? Format.speed(totalGain / hours) : "0%/h");
    }

    private long weekStart() {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        // 周一为一周的开始
        int dayOfWeek = cal.get(Calendar.DAY_OF_WEEK);
        int offset = (dayOfWeek + 5) % 7;
        cal.add(Calendar.DAY_OF_YEAR, -offset);
        return cal.getTimeInMillis();
    }

    private void openDetail(long sessionId) {
        Intent intent = new Intent(this, ChargingDetailActivity.class);
        intent.putExtra(ChargingDetailActivity.EXTRA_SESSION_ID, sessionId);
        startActivity(intent);
    }

    /**
     * 长按一条记录 → 确认后删除。删除之后重新载入列表，统计（本周汇总 / 统计页）
     * 都是现算的，自然也不再包含这条。
     */
    private void confirmDelete(ChargeSession s) {
        String when = Format.dayLabel(s.startMs) + " " + Format.time(s.startMs);
        new AlertDialog.Builder(this)
                .setTitle("删除这条记录？")
                .setMessage(when + " · " + s.startLevel + "% → " + s.endLevel + "%\n"
                        + "删除后这条记录不再参与任何统计。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (dialog, which) -> deleteSession(s))
                .show();
    }

    private void deleteSession(ChargeSession s) {
        store.deleteSession(s.id);
        ChargeRecorder.onSessionDeleted(s.id);
        Toast.makeText(this, "已删除", Toast.LENGTH_SHORT).show();
        load();
    }

    // ------------------------------------------------------------------
    // 列表数据
    // ------------------------------------------------------------------

    private static class Item {
        static final int TYPE_SECTION = 0;
        static final int TYPE_ROW = 1;
        static final int TYPE_LIVE = 2;

        int type;
        String section;
        ChargeSession session;
        List<long[]> points;

        static Item section(String text) {
            Item i = new Item();
            i.type = TYPE_SECTION;
            i.section = text;
            return i;
        }

        static Item row(ChargeSession s, List<long[]> pts) {
            Item i = new Item();
            i.type = TYPE_ROW;
            i.session = s;
            i.points = pts;
            return i;
        }

        static Item live(ChargeSession s, List<long[]> pts) {
            Item i = new Item();
            i.type = TYPE_LIVE;
            i.session = s;
            i.points = pts;
            return i;
        }
    }

    private class HistoryAdapter extends BaseAdapter {

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public Object getItem(int position) {
            return items.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public int getViewTypeCount() {
            return 3;
        }

        @Override
        public int getItemViewType(int position) {
            return items.get(position).type;
        }

        @Override
        public boolean isEnabled(int position) {
            return items.get(position).type != Item.TYPE_SECTION;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            final Item item = items.get(position);
            LayoutInflater inflater = LayoutInflater.from(ChargingHistoryActivity.this);

            if (item.type == Item.TYPE_SECTION) {
                TextView tv = convertView instanceof TextView
                        ? (TextView) convertView
                        : (TextView) inflater.inflate(R.layout.item_history_section, parent, false);
                tv.setText(item.section);
                return tv;
            }

            if (item.type == Item.TYPE_LIVE) {
                LinearLayout root = convertView instanceof LinearLayout
                        ? (LinearLayout) convertView
                        : (LinearLayout) inflater.inflate(R.layout.item_history_live, parent, false);
                bindLive(root, item);
                root.setOnClickListener(v -> openDetail(item.session.id));
                root.setOnLongClickListener(v -> {
                    confirmDelete(item.session);
                    return true;
                });
                return root;
            }

            LinearLayout root = convertView instanceof LinearLayout
                    ? (LinearLayout) convertView
                    : (LinearLayout) inflater.inflate(R.layout.item_history_row, parent, false);
            bindRow(root, item);
            root.setOnClickListener(v -> openDetail(item.session.id));
            root.setOnLongClickListener(v -> {
                confirmDelete(item.session);
                return true;
            });
            return root;
        }

        private void bindRow(LinearLayout root, Item item) {
            ChargeSession s = item.session;
            TextView time = root.findViewById(R.id.row_time);
            TextView sub = root.findViewById(R.id.row_sub);
            TextView gain = root.findViewById(R.id.row_gain);
            TextView speed = root.findViewById(R.id.row_speed);
            SparkView spark = root.findViewById(R.id.row_spark);

            time.setText(Format.time(s.startMs) + " – " + Format.time(s.endMs));
            sub.setText(s.startLevel + "% → " + s.endLevel + "% · " + Format.duration(s.durationMs()));
            int g = s.gain();
            gain.setText((g >= 0 ? "+" : "") + g + "%");
            speed.setText(Format.speed(s.avgSpeed()));
            spark.setPoints(item.points);
        }

        private void bindLive(LinearLayout root, Item item) {
            ChargeSession s = item.session;
            long minutes = Math.max(0, (System.currentTimeMillis() - s.startMs) / 60_000L);

            TextView time = root.findViewById(R.id.live_time);
            TextView badge = root.findViewById(R.id.live_badge);
            TextView range = root.findViewById(R.id.live_range);
            TextView state = root.findViewById(R.id.live_state);
            SparkView spark = root.findViewById(R.id.live_spark);

            time.setText(Format.time(s.startMs) + " – 现在");
            badge.setText("已充 " + minutes + " 分");
            range.setText(s.startLevel + "% → " + s.endLevel + "%");

            double speed = s.avgSpeed();
            String eta = "";
            if (speed > 5 && s.endLevel < 100) {
                long remainMin = Math.round((100 - s.endLevel) / speed * 60);
                long etaTs = System.currentTimeMillis() + remainMin * 60_000L;
                eta = " · 预计 " + Format.time(etaTs) + " 充满";
            }
            state.setText("已充 " + Format.durationCn(minutes * 60_000L) + eta);
            spark.setPoints(item.points);
        }
    }
}
