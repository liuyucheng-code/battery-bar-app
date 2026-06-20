package com.batterybar.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.Toast;

/**
 * 主界面 —— 提供三个按钮：启动电量条、停止电量条、开启无障碍服务（可选）。
 * <p>
 * 首次启动电量条时需要用户授予「悬浮窗权限」，否则电量条无法显示在屏幕顶部。
 */
public class MainActivity extends Activity {

    private static final int REQUEST_OVERLAY_PERMISSION = 100;

    /**
     * 界面创建时：加载布局，给三个按钮绑定点击事件。
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Button startButton = findViewById(R.id.btn_start);
        Button stopButton = findViewById(R.id.btn_stop);
        Button accessibilityButton = findViewById(R.id.btn_accessibility);

        startButton.setOnClickListener(v -> {
            if (checkOverlayPermission()) {
                startBatteryBarService();
            } else {
                requestOverlayPermission();
            }
        });

        stopButton.setOnClickListener(v -> stopBatteryBarService());

        accessibilityButton.setOnClickListener(v -> openAccessibilitySettings());
    }

    /**
     * 检查用户是否已授予「悬浮窗权限」。
     * Android 6.0 及以上需要手动授权，更低版本默认拥有。
     */
    private boolean checkOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return Settings.canDrawOverlays(this);
        }
        return true;
    }

    /**
     * 跳转到系统设置页面，引导用户手动开启悬浮窗权限。
     */
    private void requestOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Intent intent = new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())
            );
            startActivityForResult(intent, REQUEST_OVERLAY_PERMISSION);
        }
    }

    /**
     * 权限申请页面返回后的回调：权限已授予则自动启动服务，未授予则提示用户。
     */
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_OVERLAY_PERMISSION) {
            if (checkOverlayPermission()) {
                startBatteryBarService();
            } else {
                Toast.makeText(this, "需要悬浮窗权限才能显示电量条", Toast.LENGTH_SHORT).show();
            }
        }
    }

    /**
     * 启动电量条前台服务。Android 8.0+ 必须用 startForegroundService。
     */
    private void startBatteryBarService() {
        Intent intent = new Intent(this, BatteryBarService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
        Toast.makeText(this, "电量条已启动", Toast.LENGTH_SHORT).show();
    }

    /**
     * 停止电量条服务，电量条会从屏幕顶部消失。
     */
    private void stopBatteryBarService() {
        Intent intent = new Intent(this, BatteryBarService.class);
        stopService(intent);
        Toast.makeText(this, "电量条已停止", Toast.LENGTH_SHORT).show();
    }

    /**
     * 打开系统无障碍设置页面，用户可在其中找到 BatteryBar 并开启，
     * 开启后电量条会自动在全屏应用（如视频、游戏）中隐藏。
     */
    private void openAccessibilitySettings() {
        Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
        startActivity(intent);
        Toast.makeText(this, "请开启 BatteryBar 无障碍服务，以检测全屏应用并自动隐藏电量条", Toast.LENGTH_LONG).show();
    }
}