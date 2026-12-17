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

import java.util.ArrayList;
import java.util.List;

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
    private static final String FULL_CHANNEL_ID = "battery_full_channel";
    private static final int NOTIFICATION_ID = 1;
    private static final int FULL_NOTIFICATION_ID = 2;
    private static final long REFRESH_INTERVAL_MS = 5 * 60 * 1000;
    private static final long SAMPLE_INTERVAL_MS = 60 * 1000;

    private WindowManager windowManager;
    private BatteryBarView batteryBarView;
    private WindowManager.LayoutParams overlayParams;
    private Handler handler;

    /**
     * 已经添加进 WindowManager、但可能还没被移除的电量条。
     * <p>
     * 只要服务被重复启动（系统重启服务、开关被连点、START_STICKY 拉起），
     * 旧代码就会再 addView 一次，于是屏幕上叠出好几条；而 onDestroy 只记得删掉最后一个
     * 引用，前面那些就永远留在屏幕上了 —— 这正是「关掉开关后还有一条绿条」的原因。
     * 这里用一个静态列表把所有添加过的 View 都记下来，关闭时全部清干净。
     */
    private static final Object OVERLAY_LOCK = new Object();
    private static final List<View> ATTACHED_OVERLAYS = new ArrayList<>();
    /** 最近一次创建服务时拿到的 WindowManager，服务已经销毁时也能用来删残留的条。 */
    private static WindowManager sWindowManager;

    private static volatile boolean isFullScreen = false;
    private static volatile BatteryBarService instance;
    private static volatile boolean running = false;

    /** 本次充电是否已经提醒过「充满了」，避免反复弹通知。 */
    private boolean fullNotified = false;

    /** 广播是否已经注册（onStartCommand 可能被调用多次，避免重复注册）。 */
    private boolean monitoring = false;

    /**
     * 服务是否正在运行（主界面开关用）。
     */
    public static boolean isRunning() {
        return running;
    }

    /**
     * 彻底关掉电量条：先把屏幕上所有悬浮条移除，再停掉服务。
     * <p>
     * 不依赖 onDestroy 的时序，所以「关开关」之后不会再有残影。
     */
    public static void stop(Context context) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            clearOverlays(context);
        } else {
            Context app = context.getApplicationContext();
            new Handler(Looper.getMainLooper()).post(() -> clearOverlays(app));
        }
        running = false;
        context.stopService(new Intent(context, BatteryBarService.class));
    }

    /**
     * 每分钟采样一次：即使电量广播没有触发，也能保证充电曲线有一分钟一个点。
     */
    private final Runnable sampleRunnable = new Runnable() {
        @Override
        public void run() {
            sampleBattery();
            handler.postDelayed(this, SAMPLE_INTERVAL_MS);
        }
    };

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
            feedRecorder(intent);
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
        running = true;
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        sWindowManager = windowManager;
        handler = new Handler(Looper.getMainLooper());
        createNotificationChannel();
        ChargeRecorder.onServiceStart(getApplicationContext());
    }

    /**
     * 服务启动时：显示前台通知 → 创建悬浮电量条 → 开始监控电量。
     * 返回 START_STICKY 表示服务被系统杀死后会自动重启。
     * <p>
     * 注意：这个方法可能被调用多次（重复 startService、系统重启服务）。
     * 重复调用时会先清掉旧的悬浮条再重建，保证屏幕上永远只有一条。
     */
    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        running = true;
        startForeground(NOTIFICATION_ID, buildNotification());
        setupOverlay();
        if (!monitoring) {
            startMonitoring();
        }
        return START_STICKY;
    }

    /**
     * 服务销毁时：停止定时刷新、注销广播、移除悬浮窗，释放所有资源。
     */
    @Override
    public void onDestroy() {
        instance = null;
        running = false;
        monitoring = false;
        handler.removeCallbacks(refreshRunnable);
        handler.removeCallbacks(sampleRunnable);
        try {
            unregisterReceiver(batteryReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        clearOverlays(this);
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
        // 先把可能残留的旧条全部移除，避免重复 addView 叠出多条
        clearOverlays(this);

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

        try {
            windowManager.addView(batteryBarView, overlayParams);
        } catch (Exception e) {
            // 没有悬浮窗权限 / 窗口已被移除，安静地放弃这次显示
            batteryBarView = null;
            return;
        }
        synchronized (OVERLAY_LOCK) {
            ATTACHED_OVERLAYS.add(batteryBarView);
        }
        updateBatteryLevelFromSystem();
        updateOverlayVisibility();
    }

    /**
     * 把当前进程里所有添加过的电量条从屏幕上移除。必须在主线程调用。
     *
     * @param context 用来兜底拿 WindowManager（服务已销毁时用得到）
     */
    private static void clearOverlays(Context context) {
        List<View> views;
        synchronized (OVERLAY_LOCK) {
            if (ATTACHED_OVERLAYS.isEmpty()) {
                return;
            }
            views = new ArrayList<>(ATTACHED_OVERLAYS);
            ATTACHED_OVERLAYS.clear();
        }
        WindowManager wm = sWindowManager;
        if (wm == null && context != null) {
            wm = (WindowManager) context.getApplicationContext()
                    .getSystemService(WINDOW_SERVICE);
        }
        if (wm == null) {
            return;
        }
        for (View view : views) {
            try {
                wm.removeViewImmediate(view);
            } catch (Exception ignored) {
                // 已经不在窗口上了，忽略即可
            }
        }
    }

    /**
     * 开始监控电量：注册系统电量变化广播 + 启动每 5 分钟的定时刷新。
     */
    private void startMonitoring() {
        if (monitoring) {
            return;
        }
        monitoring = true;
        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        registerReceiver(batteryReceiver, filter);

        handler.postDelayed(refreshRunnable, REFRESH_INTERVAL_MS);
        handler.postDelayed(sampleRunnable, SAMPLE_INTERVAL_MS);
    }

    // ------------------------------------------------------------------
    // 充电记录：把电量广播喂给 ChargeRecorder
    // ------------------------------------------------------------------

    /** 从广播里取电量/状态，转交给记录器。 */
    private void feedRecorder(Intent intent) {
        if (intent == null) {
            return;
        }
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        int plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        if (level < 0 || scale <= 0) {
            return;
        }
        int pct = Math.round(level * 100f / scale);
        // 广播里的温度单位是 0.1℃；个别机型不带或给出离谱数值，按「没有温度」处理
        int tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, ChargeStore.NO_TEMP);
        if (tempTenths < -500 || tempTenths > 1000) {
            tempTenths = ChargeStore.NO_TEMP;
        }
        ChargeRecorder.onBattery(this, pct, status, plugged != 0, tempTenths, System.currentTimeMillis());

        // 只要电量降下来了，就认为「这一轮充满提醒」还没发过
        if (pct < 100) {
            fullNotified = false;
        }
        // 有些机型满电后状态仍报 CHARGING，所以电量到 100 也算充满
        if (status == BatteryManager.BATTERY_STATUS_FULL || pct >= 100) {
            maybeNotifyFull();
        }
    }

    /** 主动读一次系统电量，给每分钟的定时采样用。 */
    private void sampleBattery() {
        Intent intent = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        feedRecorder(intent);
    }

    private void maybeNotifyFull() {
        if (fullNotified) {
            return;
        }
        boolean enabled = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE)
                .getBoolean(MainActivity.PREF_FULL_REMINDER, true);
        if (!enabled) {
            return;
        }
        fullNotified = true;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                NotificationChannel channel = new NotificationChannel(
                        FULL_CHANNEL_ID, "充满提醒", NotificationManager.IMPORTANCE_DEFAULT);
                manager.createNotificationChannel(channel);
            }
        }

        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pendingIntent = PendingIntent.getActivity(
                this, 0, new Intent(this, MainActivity.class), flags);

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, FULL_CHANNEL_ID)
                : new Notification.Builder(this);

        Notification notification = builder
                .setContentTitle("电池已充满")
                .setContentText("可以拔掉充电器了，本次充电已记录")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build();

        try {
            NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (manager != null) {
                manager.notify(FULL_NOTIFICATION_ID, notification);
            }
        } catch (SecurityException ignored) {
            // 没有通知权限就不打扰用户了
        }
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