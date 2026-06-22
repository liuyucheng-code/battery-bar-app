

# Battery Bar App

一款 Android 电池条显示应用，在屏幕顶部实时显示电池电量。

## 功能特性

- **实时电量显示**：在屏幕顶部显示电池电量百分比
- **智能隐藏**：自动检测全屏应用并隐藏电池条
- **颜色提示**：电量低于 20% 时显示红色，高于 20% 显示绿色
- **前台服务**：作为前台服务运行，显示通知栏图标

## 项目结构

```
app/src/main/java/com/batterybar/app/
├── BatteryBarAccessibilityService.java  # 无障碍服务，检测全屏应用
├── BatteryBarService.java                # 前台服务，监控电池并显示悬浮窗
├── BatteryBarView.java                    # 自定义View，绘制电池条
└── MainActivity.java                      # 主界面，管理权限和服务
```

## 权限说明

- **SYSTEM_ALERT_WINDOW**：悬浮窗权限，用于显示电池条
- **FOREGROUND_SERVICE**：前台服务权限
- **BATTERY_STATS**：电池统计权限（需要通过无障碍服务获取）

## 使用说明

1. 首次启动需要授予悬浮窗权限
2. 需要启用无障碍服务以检测全屏应用
3. 点击主界面按钮启动/停止电池条服务
4. 服务启动后会显示通知栏提示

## 技术栈

- Android SDK
- AccessibilityService API
- WindowManager API
- Foreground Service

## 许可证

MIT License