package com.batterybar.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.graphics.Rect;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.List;

/**
 * 无障碍服务 —— 监听窗口变化，检测当前前台应用是否处于全屏模式。
 * <p>
 * 当检测到全屏应用时（如视频播放、游戏中），通知 BatteryBarService 隐藏电量条；
 * 退出全屏时恢复显示。
 * <p>
 * 注意：此服务为可选功能，需要用户在系统设置中手动开启。
 */
public class BatteryBarAccessibilityService extends AccessibilityService {

    /**
     * 无障碍服务连接成功时调用。
     * 配置本服务只监听「窗口状态变化」事件，反馈类型为通用，超时 100ms。
     */
    @Override
    public void onServiceConnected() {
        super.onServiceConnected();

        AccessibilityServiceInfo info = new AccessibilityServiceInfo();
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC;
        info.notificationTimeout = 100;
        info.flags = AccessibilityServiceInfo.DEFAULT;
        setServiceInfo(info);
    }

    /**
     * 收到无障碍事件时调用。
     * 只处理窗口状态变化事件，每次窗口切换时检查是否进入全屏。
     */
    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            checkFullScreen();
        }
    }

    /**
     * 遍历当前所有应用窗口，判断是否有窗口覆盖了整个屏幕（即全屏）。
     * 判断标准：窗口的顶部边界 <= 0，且窗口高度 >= 屏幕高度的 95%。
     * 检测结果通过 BatteryBarService.setFullScreen() 通知给电量条服务。
     */
    private void checkFullScreen() {
        List<AccessibilityWindowInfo> windows = getWindows();
        if (windows == null || windows.isEmpty()) {
            return;
        }

        boolean fullScreen = false;
        int screenHeight = getScreenHeight();

        for (AccessibilityWindowInfo window : windows) {
            if (window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION) {
                Rect bounds = new Rect();
                window.getBoundsInScreen(bounds);

                if (bounds.top <= 0 && bounds.height() >= screenHeight * 0.95) {
                    fullScreen = true;
                    break;
                }
            }
        }

        BatteryBarService.setFullScreen(fullScreen);
    }

    /**
     * 获取屏幕的真实物理高度（包含状态栏），单位是像素。
     */
    private int getScreenHeight() {
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        DisplayMetrics metrics = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(metrics);
        return metrics.heightPixels;
    }

    /**
     * 无障碍服务被中断时调用（系统回收资源等场景），本服务无需处理。
     */
    @Override
    public void onInterrupt() {
    }
}