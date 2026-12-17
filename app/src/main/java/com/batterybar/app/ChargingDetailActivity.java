package com.batterybar.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.util.List;

/**
 * 充电详情：电量曲线 / 充电速度、四项统计、一句结论。
 */
public class ChargingDetailActivity extends Activity {

    public static final String EXTRA_SESSION_ID = "session_id";

    private ChargeSession session;
    private List<long[]> points;
    private int mode = ChargeChartView.MODE_BATTERY;
    private ChargeStore store;

    private ChargeChartView chart;
    private TextView tabBattery;
    private TextView tabSpeed;
    private TextView captionLeft;
    private TextView captionRight;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_detail);

        long id = getIntent().getLongExtra(EXTRA_SESSION_ID, 0);
        store = ChargeStore.get(this);
        session = id > 0 ? store.sessionById(id) : store.activeSession();
        if (session == null) {
            Toast.makeText(this, "记录不存在", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        points = store.pointsOf(session.id);

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_delete).setOnClickListener(v -> confirmDelete());

        chart = findViewById(R.id.chart);
        tabBattery = findViewById(R.id.tab_battery);
        tabSpeed = findViewById(R.id.tab_speed);
        captionLeft = findViewById(R.id.tv_chart_left);
        captionRight = findViewById(R.id.tv_chart_right);

        tabBattery.setOnClickListener(v -> switchMode(ChargeChartView.MODE_BATTERY));
        tabSpeed.setOnClickListener(v -> switchMode(ChargeChartView.MODE_SPEED));

        findViewById(R.id.btn_export).setOnClickListener(v -> exportCsv());
        findViewById(R.id.btn_share).setOnClickListener(v -> shareScreenshot());

        bindHeader();
        bindStats();

        chart.setData(points, session.startMs, endTs());
        switchMode(ChargeChartView.MODE_BATTERY);
    }

    private long endTs() {
        if (!points.isEmpty()) {
            return Math.max(points.get(points.size() - 1)[0], session.startMs + 60_000L);
        }
        return Math.max(session.endMs, session.startMs + 60_000L);
    }

    /**
     * 删除这条记录：确认后连采样点一起删掉，返回列表。
     * 记录删掉后统计里也就没有它了（统计都是现算的）。
     */
    private void confirmDelete() {
        String when = Format.dayLabel(session.startMs) + " " + Format.time(session.startMs);
        new AlertDialog.Builder(this)
                .setTitle("删除这条记录？")
                .setMessage(when + " · " + session.startLevel + "% → " + session.endLevel + "%\n"
                        + "删除后这条记录不再参与任何统计。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (dialog, which) -> {
                    store.deleteSession(session.id);
                    ChargeRecorder.onSessionDeleted(session.id);
                    Toast.makeText(this, "已删除", Toast.LENGTH_SHORT).show();
                    finish();
                })
                .show();
    }

    // ------------------------------------------------------------------
    // 页面内容
    // ------------------------------------------------------------------

    private void bindHeader() {
        int gain = session.gain();
        TextView gainView = findViewById(R.id.tv_gain);
        gainView.setText((gain >= 0 ? "+" : "") + gain + "%");

        TextView meta = findViewById(R.id.tv_meta);
        String day = Format.dayLabel(session.startMs);
        String end = session.isActive()
                ? "现在"
                : Format.time(session.endMs);
        meta.setText(session.startLevel + "% → " + session.endLevel + "% · "
                + day + " " + Format.time(session.startMs) + " – " + end);

        TextView tag1 = findViewById(R.id.tv_tag1);
        TextView tag2 = findViewById(R.id.tv_tag2);
        TextView tag3 = findViewById(R.id.tv_tag3);

        double avg = session.avgSpeed();
        if (session.durationMs() < 60_000L) {
            tag1.setText("太短了");
        } else if (avg >= 55) {
            tag1.setText("快充");
        } else if (avg >= 30) {
            tag1.setText("常规");
        } else {
            tag1.setText("慢充");
        }
        tag2.setText(Format.durationCn(session.durationMs()));
        tag3.setText(session.reasonText());

        TextView insight = findViewById(R.id.tv_insight);
        insight.setText(buildInsight());
    }

    private void bindStats() {
        setText(R.id.stat_duration, Format.duration(session.durationMs()));
        setText(R.id.stat_gain, Math.max(0, session.gain()) + "%");
        setText(R.id.stat_avg, Format.speed(session.avgSpeed()));
        double peak = peakSpeed();
        setText(R.id.stat_peak, peak > 0 ? Format.speed(peak) : "--");
    }

    private void setText(int id, String text) {
        TextView tv = findViewById(id);
        tv.setText(text);
    }

    private String buildInsight() {
        long duration = session.durationMs();
        int gain = session.gain();
        String base;

        if (gain <= 0) {
            base = "这次电量没有增加，可能是插上后很快就拔掉了。";
        } else {
            long t80 = 0;
            for (long[] p : points) {
                if (p[1] >= 80) {
                    t80 = p[0];
                    break;
                }
            }

            if (t80 > 0) {
                long to80 = Math.max(0, (t80 - session.startMs) / 60_000L);
                long rest = Math.max(0, duration / 60_000L - to80);
                if (session.endLevel >= 100) {
                    base = "前 " + to80 + " 分钟就充到 80%，最后 " + rest + " 分钟补了剩下 "
                            + (session.endLevel - 80) + "%。80% 之后是电池的保护性慢充，"
                            + "赶时间的话充到 80% 就够用了。";
                } else {
                    base = "前 " + to80 + " 分钟充到 80%，整次用时 " + Format.durationCn(duration)
                            + "，最后停在 " + session.endLevel + "%。";
                }
            } else {
                base = "这次从 " + session.startLevel + "% 充到 " + session.endLevel + "%，用了 "
                        + Format.durationCn(duration) + "。";
            }
        }
        return base + tempInsight();
    }

    /** 电池温度的一句话结论；这次记录没有温度数据时返回空串。 */
    private String tempInsight() {
        int maxT = ChargeStore.NO_TEMP;
        int maxLevel = 0;
        int lastT = ChargeStore.NO_TEMP;
        for (long[] p : points) {
            if (p.length < 3 || p[2] == ChargeStore.NO_TEMP) {
                continue;
            }
            int t = (int) p[2];
            if (maxT == ChargeStore.NO_TEMP || t > maxT) {
                maxT = t;
                maxLevel = (int) p[1];
            }
            lastT = t;
        }
        if (maxT == ChargeStore.NO_TEMP) {
            return "";
        }
        StringBuilder sb = new StringBuilder("电池温度最高 ").append(Format.temp(maxT))
                .append("（充到 ").append(maxLevel).append("% 时）");
        if (lastT < maxT) {
            sb.append(session.isActive() ? "，目前 " : "，结束时 ").append(Format.temp(lastT));
        }
        return sb.append("。").toString();
    }

    /** 这次记录里是否有任何温度数据（老版本记录的会话没有）。 */
    private boolean hasTemp() {
        for (long[] p : points) {
            if (p.length > 2 && p[2] != ChargeStore.NO_TEMP) {
                return true;
            }
        }
        return false;
    }

    /** 峰值速度：取 10 分钟以上窗口里最快的平均速度，避免单点抖动。 */
    private double peakSpeed() {
        if (points.size() < 2) {
            return 0;
        }
        long start = points.get(0)[0];
        long end = points.get(points.size() - 1)[0];
        long total = end - start;
        if (total <= 0) {
            return 0;
        }
        long window = Math.min(Math.max(10 * 60_000L, total / 8), total);

        double peak = 0;
        for (int i = 0; i < points.size(); i++) {
            long t = points.get(i)[0];
            for (int j = i + 1; j < points.size(); j++) {
                long dt = points.get(j)[0] - t;
                if (dt >= window) {
                    peak = Math.max(peak, (points.get(j)[1] - points.get(i)[1]) * 3600_000d / dt);
                    break;
                }
            }
        }
        if (peak <= 0) {
            peak = (points.get(points.size() - 1)[1] - points.get(0)[1]) * 3600_000d / total;
        }
        return peak;
    }

    private void switchMode(int newMode) {
        mode = newMode;
        chart.setMode(newMode);

        boolean battery = newMode == ChargeChartView.MODE_BATTERY;
        tabBattery.setBackgroundResource(battery ? R.drawable.bg_tab_on : 0);
        tabBattery.setTextColor(battery ? 0xFF111827 : 0xFF6B7280);
        tabSpeed.setBackgroundResource(battery ? 0 : R.drawable.bg_tab_on);
        tabSpeed.setTextColor(battery ? 0xFF6B7280 : 0xFF111827);

        if (battery) {
            captionLeft.setText(hasTemp() ? "插上充电器 · 橙线为电池温度" : "插上充电器");
            captionRight.setText(session.isActive() ? "记录中" : session.reasonText());
        } else {
            long span = endTs() - session.startMs;
            long bucketMin = Math.max(1, span / 60_000L / 12);
            captionLeft.setText("单位：%/小时 · 每 " + bucketMin + " 分钟一段");
            double peak = peakSpeed();
            captionRight.setText(peak > 0 ? "峰值 " + Format.speed(peak) : "");
        }
    }

    // ------------------------------------------------------------------
    // 导出 / 分享
    // ------------------------------------------------------------------

    private void exportCsv() {
        StringBuilder sb = new StringBuilder();
        sb.append("时间,电量(%),温度(℃)\n");
        for (long[] p : points) {
            sb.append(Format.stamp(p[0])).append(',').append(p[1]).append(',');
            if (p.length > 2 && p[2] != ChargeStore.NO_TEMP) {
                sb.append(Format.tempValue((int) p[2]));
            }
            sb.append('\n');
        }

        File dir = getExternalFilesDir(null);
        if (dir == null) {
            dir = getCacheDir();
        }
        File file = new File(dir, "charge_" + session.id + ".csv");
        try (OutputStreamWriter writer = new OutputStreamWriter(
                new FileOutputStream(file), "UTF-8")) {
            writer.write('\uFEFF');
            writer.write(sb.toString());
        } catch (IOException e) {
            Toast.makeText(this, "导出失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, "已保存到\n" + file.getAbsolutePath(), Toast.LENGTH_LONG).show();
    }

    private void shareScreenshot() {
        View content = findViewById(R.id.detail_content);
        int w = content.getWidth();
        int h = content.getHeight();
        if (w <= 0 || h <= 0) {
            Toast.makeText(this, "截图失败，请稍后重试", Toast.LENGTH_SHORT).show();
            return;
        }

        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        content.draw(new Canvas(bitmap));

        File file = new File(getCacheDir(), "charge_" + session.id + ".png");
        try (FileOutputStream out = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (IOException e) {
            Toast.makeText(this, "生成截图失败", Toast.LENGTH_LONG).show();
            return;
        } finally {
            bitmap.recycle();
        }

        Uri uri = new Uri.Builder()
                .scheme("content")
                .authority(getPackageName() + ".share")
                .appendPath(file.getName())
                .build();
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("image/png");
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(send, "分享充电曲线"));
    }
}
