package com.batterybar.app;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 主界面：顶部当前电量 + 三个开关 + 充电记录入口。
 * <p>
 * 「顶部电量条」和原来一样：悬浮窗权限 + 前台服务，开关打开就显示屏幕顶部那条 2dp 的电量线。
 */
public class MainActivity extends Activity {

    private static final int REQUEST_OVERLAY_PERMISSION = 100;

    public static final String PREFS = "battery_bar_prefs";
    public static final String PREF_FULL_REMINDER = "full_reminder";

    private TextView tvLevel;
    private TextView tvStatus;
    private TextView tvMeta;
    private TextView tvHistorySub;
    private TextView tvHistoryMeta;
    private TextView tvHistoryCount;
    private View barFill;
    private View barRest;
    private SparkView sparkHistory;

    private SettingRow rowOverlay;
    private SettingRow rowAccessibility;
    private SettingRow rowReminder;

    private ChargeStore store;
    private SharedPreferences prefs;
    private boolean bindingSwitches;

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateBatteryUi(intent);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        store = ChargeStore.get(this);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        tvLevel = findViewById(R.id.tv_level);
        tvStatus = findViewById(R.id.tv_hero_status);
        tvMeta = findViewById(R.id.tv_hero_meta);
        tvHistorySub = findViewById(R.id.tv_history_sub);
        tvHistoryMeta = findViewById(R.id.tv_history_meta);
        tvHistoryCount = findViewById(R.id.tv_history_count);
        barFill = findViewById(R.id.bar_fill);
        barRest = findViewById(R.id.bar_rest);
        sparkHistory = findViewById(R.id.spark_history);

        rowOverlay = findViewById(R.id.row_overlay);
        rowAccessibility = findViewById(R.id.row_accessibility);
        rowReminder = findViewById(R.id.row_reminder);

        setupRows();

        View cardHistory = findViewById(R.id.card_history);
        cardHistory.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, ChargingHistoryActivity.class)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        Intent sticky = registerReceiver(batteryReceiver, filter);
        if (sticky != null) {
            updateBatteryUi(sticky);
        }
        refreshSwitches();
        refreshHistoryCard();
    }

    @Override
    protected void onPause() {
        super.onPause();
        try {
            unregisterReceiver(batteryReceiver);
        } catch (IllegalArgumentException ignored) {
        }
    }

    // ------------------------------------------------------------------
    // 三个开关
    // ------------------------------------------------------------------

    private void setupRows() {
        rowOverlay.setTitle("顶部电量条");
        rowOverlay.setSubtitle("≥80% 绿 · <20% 红 · 中间青蓝紫渐变");
        rowOverlay.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (bindingSwitches) {
                return;
            }
            if (isChecked) {
                if (checkOverlayPermission()) {
                    startBatteryBarService();
                } else {
                    setSwitchSilently(rowOverlay, false);
                    requestOverlayPermission();
                }
            } else {
                stopBatteryBarService();
            }
        });

        rowAccessibility.setTitle("无障碍服务");
        rowAccessibility.setSubtitle("全屏应用时自动隐藏电量条");
        rowAccessibility.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (bindingSwitches) {
                return;
            }
            // 无障碍服务只能由用户在系统设置里开关，这里跳转过去
            setSwitchSilently(rowAccessibility, isAccessibilityEnabled());
            openAccessibilitySettings();
        });

        rowReminder.setTitle("充满提醒");
        rowReminder.setSubtitle("充到 100% 时提示一次");
        rowReminder.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (bindingSwitches) {
                return;
            }
            prefs.edit().putBoolean(PREF_FULL_REMINDER, isChecked).apply();
        });
    }

    private void refreshSwitches() {
        bindingSwitches = true;
        rowOverlay.setChecked(BatteryBarService.isRunning());
        rowAccessibility.setChecked(isAccessibilityEnabled());
        rowReminder.setChecked(prefs.getBoolean(PREF_FULL_REMINDER, true));
        bindingSwitches = false;
    }

    private void setSwitchSilently(SettingRow row, boolean checked) {
        bindingSwitches = true;
        row.setChecked(checked);
        bindingSwitches = false;
    }

    private boolean isAccessibilityEnabled() {
        String enabled = Settings.Secure.getString(
                getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) {
            return false;
        }
        String target = getPackageName() + "/" + BatteryBarAccessibilityService.class.getName();
        return enabled.contains(target);
    }

    // ------------------------------------------------------------------
    // 电量展示
    // ------------------------------------------------------------------

    private void updateBatteryUi(Intent intent) {
        if (intent == null) {
            return;
        }
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        boolean plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        if (level < 0 || scale <= 0) {
            return;
        }

        int pct = Math.round(level * 100f / scale);
        tvLevel.setText(String.valueOf(pct));

        LinearLayout.LayoutParams fillParams = (LinearLayout.LayoutParams) barFill.getLayoutParams();
        fillParams.weight = Math.max(0.6f, pct);
        barFill.setLayoutParams(fillParams);
        // 和顶部电量条用同一套配色：≥80% 绿，<20% 红，中间走长路径渐变
        barFill.setBackground(Ui.round(this, BarPalette.colorFor(pct), 99));
        LinearLayout.LayoutParams restParams = (LinearLayout.LayoutParams) barRest.getLayoutParams();
        restParams.weight = Math.max(0.001f, 100 - pct);
        barRest.setLayoutParams(restParams);

        boolean charging = plugged
                && (status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL);
        if (status == BatteryManager.BATTERY_STATUS_FULL) {
            tvStatus.setText("已充满");
        } else {
            tvStatus.setText(charging ? "正在充电" : "未充电");
        }

        if (charging) {
            ChargeSession live = store.activeSession();
            if (live != null) {
                long minutes = Math.max(0, (System.currentTimeMillis() - live.startMs) / 60_000L);
                tvMeta.setText("已充 " + minutes + " 分钟 · 本次从 " + live.startLevel + "% 开始");
            } else {
                tvMeta.setText("已连接电源，正在记录本次充电");
            }
        } else {
            tvMeta.setText("拔掉电源后，回到这里看每一次的充电曲线");
        }
    }

    private void refreshHistoryCard() {
        int count = store.countSessions();
        tvHistoryCount.setText(String.valueOf(count));

        ChargeSession live = store.activeSession();
        if (live != null) {
            long minutes = Math.max(0, (System.currentTimeMillis() - live.startMs) / 60_000L);
            tvHistorySub.setText("正在充电 · 从 " + live.startLevel + "% 开始，已充 " + minutes + " 分钟");
            tvHistoryMeta.setText("点进去看这次充电的实时曲线");
            sparkHistory.setPoints(store.pointsOf(live.id));
            return;
        }

        java.util.List<ChargeSession> recent = store.recentSessions(1);
        if (recent.isEmpty()) {
            tvHistorySub.setText("还没有记录");
            tvHistoryMeta.setText("插上充电器后自动开始记录");
            sparkHistory.setPoints(null);
            return;
        }

        ChargeSession s = recent.get(0);
        tvHistorySub.setText("上次 " + Format.dayLabel(s.startMs) + " " + Format.time(s.startMs)
                + " · " + s.startLevel + "% → " + s.endLevel + "%");
        tvHistoryMeta.setText(Format.duration(s.durationMs()) + " · 平均 " + Format.speed(s.avgSpeed()));
        sparkHistory.setPoints(store.pointsOf(s.id));
    }

    // ------------------------------------------------------------------
    // 电量条服务（保持原有逻辑）
    // ------------------------------------------------------------------

    private boolean checkOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return Settings.canDrawOverlays(this);
        }
        return true;
    }

    private void requestOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivityForResult(intent, REQUEST_OVERLAY_PERMISSION);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_OVERLAY_PERMISSION) {
            if (checkOverlayPermission()) {
                startBatteryBarService();
                setSwitchSilently(rowOverlay, true);
            } else {
                Toast.makeText(this, "需要悬浮窗权限才能显示电量条", Toast.LENGTH_SHORT).show();
                setSwitchSilently(rowOverlay, false);
            }
        }
    }

    private void startBatteryBarService() {
        Intent intent = new Intent(this, BatteryBarService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
        Toast.makeText(this, "电量条已启动", Toast.LENGTH_SHORT).show();
    }

    private void stopBatteryBarService() {
        BatteryBarService.stop(this);
        Toast.makeText(this, "电量条已停止", Toast.LENGTH_SHORT).show();
    }

    private void openAccessibilitySettings() {
        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        Toast.makeText(this, "在列表里开启 BatteryBar，全屏时会自动隐藏电量条",
                Toast.LENGTH_LONG).show();
    }
}
