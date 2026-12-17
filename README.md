
# Battery Bar App

一款 Android 电池条显示应用：在屏幕顶部实时显示电量，同时记录每一次充电的电量曲线。

## 功能特性

### 电量条
- **实时电量显示**：在屏幕顶部显示电池电量百分比
- **智能隐藏**：自动检测全屏应用并隐藏电池条
- **颜色提示**：≥80% 纯绿、<20% 纯红，20%~80% 之间沿「绿 → 青 → 蓝 → 蓝紫 → 品红 → 红」这条长路径平滑过渡（线性光插值 + 缓动，切换时带颜色渐变动画）
- **前台服务**：作为前台服务运行，显示通知栏图标

### 充电记录
- **自动记录**：插上充电器自动开始，**电量到达 100% 就算结束**（不等拔电源），充电时长与速度都按到 100% 的实际用时计算
- **充电曲线**：每分钟一个采样点，可回看整次充电过程，手指拖动读数
- **电池温度**：记录充电过程中的电池温度（0.1℃），详情页用橙色温度线叠加在电量曲线上（左轴电量、右轴温度），拖动读数同时显示时间 / 电量 / 温度；老记录没有温度数据时不显示温度线
- **充电速度**：按时间段统计 %/小时，一眼看出快充段和涓流段；详情页按整段平均速度打标签——**≥55 %/h 快充、30~55 常规、<30 慢充**
- **列表与统计**：按天分组的记录列表、周/月/全部维度的次数、时长与平均速度
- **可删除**：列表长按或详情页右上角「删除」，删掉的记录不再参与任何统计
- **纯本地**：SQLite 存储，不联网；只保留最近 90 天、最多 100 次记录

> 注意：充电记录由电量条的前台服务采集，**顶部电量条未开启时不会记录**。

## 项目结构

```
app/src/main/java/com/batterybar/app/
├── BatteryBarAccessibilityService.java  # 无障碍服务，检测全屏应用
├── BatteryBarService.java               # 前台服务：电量条 + 充电采样
├── BatteryBarView.java                  # 自定义 View，绘制顶部电量条
├── BarPalette.java                      # 电量条配色规则（80% 绿 / 20% 红 / 中间长路径渐变）
├── MainActivity.java                    # 主界面：电量概览 / 开关 / 充电记录入口
├── ChargingHistoryActivity.java         # 充电记录列表
├── ChargingDetailActivity.java          # 充电详情（曲线 + 统计 + 导出）
├── ChargingStatsActivity.java           # 充电统计（周 / 月 / 全部）
├── ChargeChartView.java                 # 自定义 View，绘制电量曲线 / 速度柱状图
├── SparkView.java                       # 列表里的曲线缩略图
├── StatsBarsView.java                   # 统计页每日时长柱状图
├── SettingRow.java                      # 主界面设置行（标题 + 说明 + 开关）
├── ChargeStore.java                     # SQLite 存储（session / point）
├── ChargeRecorder.java                  # 充电会话判定与采样
├── ChargeSession.java                   # 会话模型
├── Format.java                          # 时间 / 时长 / 速度格式化
├── Ui.java                              # dp、圆角背景等小工具
└── ShareProvider.java                   # 分享截图用的只读 ContentProvider
```

## 权限说明

- **SYSTEM_ALERT_WINDOW**：悬浮窗权限，用于显示电池条（首次使用需手动授权）
- **FOREGROUND_SERVICE / FOREGROUND_SERVICE_SPECIAL_USE**：前台服务权限，保证电量条与充电采样不被系统回收
- **POST_NOTIFICATIONS**：充满提醒通知（Android 13+ 需用户授权）
- **无障碍服务（BIND_ACCESSIBILITY_SERVICE）**：可选，只有开启后才会检测全屏应用并自动隐藏电量条

## 数据结构

```sql
session(id, started_at, ended_at, start_level, end_level, end_reason)
point(id, session_id, ts, level, temp)
```

`ended_at` 为空表示正在进行中的会话；采样规则是「每分钟一个点 + 电量每变化 1% 补一个点」。
`temp` 是电池温度（0.1℃ 整数，如 `325` 表示 32.5℃），取不到温度时为 `NULL`；读取时曲线遇到 NULL 断开。
会话在电量首次到达 100% 时收尾（`end_reason = 2`），只有没充满就拔电源的会话才以 `end_reason = 1` 结束。

## 构建

```bash
# 需要 JDK 17 与 Android SDK 34
./gradlew assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

### 签名

项目根目录放了 `keystore/debug.keystore`（标准 Android debug keystore：alias `androiddebugkey`，口令 `android`）时，
debug / release 构建都会自动用它签名，换电脑打包也能覆盖安装；文件不存在时退回各自电脑默认的 debug 签名。

## 技术栈

- Android SDK（minSdk 26 / targetSdk 34）
- 零第三方依赖：曲线与图表全部用 Canvas 自绘，未引入任何图表库
- SQLite / Foreground Service / WindowManager

## 版本记录

| 版本 | 内容 |
|---|---|
| 1.0 | 顶部电量条：悬浮窗 + 前台服务 + 全屏自动隐藏，低于 20% 变红 |
| 1.1 | 充电记录：session/point 两表、1 分钟 + 1% 采样、曲线与速度柱状图、周/月/全部统计、CSV 导出与分享截图 |
| 1.2 | 充电记录可删除；充电时长改为「到 100% 即结束」并按实际用时重算速度（DB v2 同步裁剪历史）；电量条新配色（80% 绿 / 20% 红 / 中间长路径渐变）；修复关闭开关后顶部残留绿条 |
| 1.3 | 充电时同步记录电池温度（DB v3，point 表加 temp 列）；详情页橙色温度曲线叠加电量曲线（双 Y 轴、拖动读数含温度、最高温度结论、CSV 增加温度列） |

## 许可证

MIT License
