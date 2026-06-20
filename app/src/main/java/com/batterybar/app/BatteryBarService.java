package com.batterybar.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

/**
 * 电量条前台服务 —— 在屏幕顶部显示一个悬浮的电量条，并持续监控电量变化。
 * <p>
 * 核心逻辑：
 * <ol>
 *   <li>通过 WindowManager 在屏幕顶部添加一个 2dp 高的悬浮条</li>
 *   <li>每 5 分钟查询一次系统电量，更新悬浮条的长度和颜色</li>
 *   <li>同时监听系统电量变化广播，电量变化时立即更新</li>
 *   <li>收到无障碍服务的全屏通知时，自动隐藏电量条</li>
 * </ol>
 */
public class BatteryBarService extends Service {

    private static final String CHANNEL_ID = "battery_bar_channel";
    private static final int NOTIFICATION_ID = 1;
    private static final long REFRESH_INTERVAL_MS = 5 * 60 * 1000;

    private WindowManager windowManager;
    private BatteryBarView batteryBarView;
    private WindowManager.LayoutParams overlayParams;
    private Handler handler;

    private static volatile boolean isFullScreen = false;
    private static volatile BatteryBarService instance;

    /**
     * 每 5 分钟执行一次：获取最新电量 → 更新电量条 → 预约下一次执行。
     */
    private final Runnable refreshRunnable = new Runnable() {
        @Override
        public void run() {
            updateBatteryLevelFromSystem();
            handler.postDelayed(this, REFRESH_INTERVAL_MS);
        }
    };

    /**
     * 系统电量变化广播接收器：电量变化时，直接用广播携带的 Intent 数据更新电量条，
     * 避免在回调中再次调用 registerReceiver 导致数据获取失败。
     */
    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateBatteryLevelFromIntent(intent);
        }
    };

    /**
     * 由无障碍服务调用，通知当前是否处于全屏状态。
     * 全屏时隐藏电量条，退出全屏时重新显示。
     */
    public static void setFullScreen(boolean fullScreen) {
        isFullScreen = fullScreen;
        BatteryBarService service = instance;
        if (service != null) {
            service.handler.post(service::updateOverlayVisibility);
        }
    }

    /**
     * 服务创建时初始化：获取 WindowManager、创建主线程 Handler、创建通知渠道。
     */
    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        handler = new Handler(Looper.getMainLooper());
        createNotificationChannel();
    }

    /**
     * 服务启动时：显示前台通知 → 创建悬浮电量条 → 开始监控电量。
     * 返回 START_STICKY 表示服务被系统杀死后会自动重启。
     */
    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(NOTIFICATION_ID, buildNotification());
        setupOverlay();
        startMonitoring();
        return START_STICKY;
    }

    /**
     * 服务销毁时：停止定时刷新、注销广播、移除悬浮窗，释放所有资源。
     */
    @Override
    public void onDestroy() {
        instance = null;
        handler.removeCallbacks(refreshRunnable);
        try {
            unregisterReceiver(batteryReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        if (batteryBarView != null && windowManager != null) {
            try {
                windowManager.removeView(batteryBarView);
            } catch (IllegalArgumentException ignored) {
            }
        }
        batteryBarView = null;
        super.onDestroy();
    }

    /**
     * 本服务不需要绑定，直接返回 null。
     */
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    /**
     * 创建悬浮窗：生成一个 2dp 高的 BatteryBarView，配置为不可点击、不可获取焦点，
     * 放置在屏幕最顶部，然后通过 WindowManager 添加到屏幕上。
     */
    private void setupOverlay() {
        batteryBarView = new BatteryBarView(this);

        int barHeight = dpToPx(2);

        int overlayType;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            overlayType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        } else {
            overlayType = WindowManager.LayoutParams.TYPE_PHONE;
        }

        overlayParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                barHeight,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
        );
        overlayParams.gravity = Gravity.TOP;
        overlayParams.x = 0;
        overlayParams.y = 0;

        windowManager.addView(batteryBarView, overlayParams);
        updateBatteryLevelFromSystem();
        updateOverlayVisibility();
    }

    /**
     * 开始监控电量：注册系统电量变化广播 + 启动每 5 分钟的定时刷新。
     */
    private void startMonitoring() {
        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        registerReceiver(batteryReceiver, filter);

        handler.postDelayed(refreshRunnable, REFRESH_INTERVAL_MS);
    }

    /**
     * 通过 BatteryManager 获取当前电量百分比（推荐方式，API 21+），并更新电量条。
     * 用于定时刷新和初始化时调用。
     */
    private void updateBatteryLevelFromSystem() {
        if (batteryBarView == null) {
            return;
        }
        BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE);
        if (bm != null) {
            int batteryPct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
            batteryBarView.setBatteryLevel(batteryPct);
        }
    }

    /**
     * 从广播 Intent 中直接提取电量数据并更新电量条。
     * 用于电池变化广播回调，避免在回调中再次注册接收器。
     */
    private void updateBatteryLevelFromIntent(Intent intent) {
        if (batteryBarView == null || intent == null) {
            return;
        }
        int level = intent.getIntExtra("level", -1);
        int scale = intent.getIntExtra("scale", -1);
        if (level >= 0 && scale > 0) {
            float batteryPct = (level / (float) scale) * 100f;
            batteryBarView.setBatteryLevel(batteryPct);
        }
    }

    /**
     * 根据全屏状态切换电量条的可见性：全屏时隐藏，非全屏时显示。
     */
    private void updateOverlayVisibility() {
        if (batteryBarView != null) {
            batteryBarView.setVisibility(isFullScreen ? View.GONE : View.VISIBLE);
        }
    }

    /**
     * 创建通知渠道（Android 8.0 及以上必须）。
     * 前台服务需要一个通知来告知用户服务正在运行，这里设置重要性为 LOW 以减少打扰。
     */
    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "电量条服务",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setShowBadge(false);
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    /**
     * 构建前台服务通知，点击通知可回到主界面。
     * 通知标题为 "BatteryBar"，内容为 "电量条正在运行"，设置为常驻通知（不可滑动删除）。
     */
    private Notification buildNotification() {
        Intent intent = new Intent(this, MainActivity.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pendingIntent = PendingIntent.getActivity(this, 0, intent, flags);

        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(this);
        }

        return builder
                .setContentTitle("BatteryBar")
                .setContentText("电量条正在运行")
                .setSmallIcon(android.R.drawable.ic_menu_info_details)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build();
    }

    /**
     * 将 dp 单位转换为 px（像素），适配不同屏幕密度。
     */
    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }
}