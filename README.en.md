# Battery Bar App

An Android battery bar display app that shows battery level in real time at the top of the screen.

## Features

- **Real-time Battery Display**: Shows battery percentage at the top of the screen
- **Smart Hide**: Automatically hides the battery bar when detecting full-screen apps
- **Color Indicators**: Displays red when battery is below 20%, green when above 20%
- **Foreground Service**: Runs as a foreground service and displays an icon in the notification bar

## Project Structure

```
app/src/main/java/com/batterybar/app/
├── BatteryBarAccessibilityService.java  # Accessibility service to detect full-screen apps
├── BatteryBarService.java                # Foreground service to monitor battery and display overlay
├── BatteryBarView.java                    # Custom View to render the battery bar
└── MainActivity.java                      # Main activity to manage permissions and services
```

## Permissions Required

- **SYSTEM_ALERT_WINDOW**: Overlay permission required to display the battery bar
- **FOREGROUND_SERVICE**: Foreground service permission
- **BATTERY_STATS**: Battery statistics permission (accessed via AccessibilityService)

## Usage Instructions

1. On first launch, grant overlay (floating window) permission
2. Enable accessibility service to detect full-screen applications
3. Tap the button in the main interface to start/stop the battery bar service
4. Once started, a notification will appear in the notification bar

## Technology Stack

- Android SDK
- AccessibilityService API
- WindowManager API
- Foreground Service

## License

MIT License