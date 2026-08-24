# ColorOS 流体云提醒与桌面卡片接入调研

> 调研日期：2026-08-24。适用于「北化课表（com.buct.schedule）」当前 v0.1.2 工程。
> 结论先行：
> - **桌面卡片**：走 Android 官方 AppWidget + Jetpack Glance，ColorOS 桌面原生兼容，随时可做，风险低。**已在 v0.1.3 落地。**
> - **流体云**：ColorOS 16 已开放生态，应用**遵循 Android 16 Live Updates（推广式进行中通知）规范即可直接以流体云形态呈现**，无需 OPPO 专有 SDK；需要 compileSdk 36 + ColorOS 16 真机验证。
> - **OPPO 负一屏卡片 / OPPO Push 流体云推送**：按需求决定**不做**（只走原生安卓接口）。

---

## 1. 桌面卡片（主方案：Glance AppWidget）

### 1.1 结论

ColorOS 桌面使用标准 Android AppWidget 协议。用 Jetpack Glance（Compose 语法）实现即可，不需要任何 OPPO 专有 SDK。这是成本最低、覆盖面最大的路径。

### 1.2 计划实现（v0.1.3）

| 卡片 | 尺寸 | 内容 | 刷新策略 |
|---|---|---|---|
| 今日课程 | 2×2 / 4×1 | 当前/下一节课、时间、教室、倒计时 | 数据变更 + 课表边界闹钟 + WorkManager 15min 兜底 |
| 本周课表 | 4×3 | 周一~周日迷你网格，高亮今天与当前课 | 同上 |

技术要点：
- 新增 `feature:widget` 模块，复用 `core:schedule.ScheduleEngine` 与 `core:data.ScheduleRepository`，UI 零耦合；
- `GlanceAppWidget` + `GlanceAppWidgetReceiver` + `GlanceAppWidgetManager.update()`；
- 点击卡片/课程通过 `PendingIntent` 深链回 `MainActivity`（课程详情、今日视图）；
- 用 `AlarmManager` 在“每节课开始/结束”精确刷新倒计时；`WorkManager` 周期刷新兜底（AppWidget 系统最小 30 分钟，WorkManager 15 分钟）；
- ColorOS 专项适配：`targetCellWidth/Height` 多档尺寸、文本 `maxLines` 防溢出、深色模式跟随 `isNightMode`、自启动/省电白名单引导入口放在现有「设置」页。

### 1.3 OPPO 负一屏卡片（已明确不做）

按 2026-08-24 需求决定：**不接入负一屏/快应用卡片**，桌面卡片只走原生 AppWidget。
（如需重启该方向：注册 [OPPO 开放平台](https://open.oppomobile.com) 开发者账号，使用快应用卡片 IDE 开发并提交审核；数据同步需另做。）

---

## 2. 流体云上课提醒（ColorOS 16：Android 16 Live Updates）

### 2.1 结论（官方口径）

ColorOS 16 流体云采用开放生态设计：**应用遵循 Google 实时活动（Live Updates）API 规范，即可直接适配流体云**，无需 OPPO 专有 SDK。
来源：[IT之家报道](https://www.ithome.com/0/890/345.htm)、[新浪财经转载](https://finance.sina.com.cn/tech/digi/2025-10-17/doc-infufcyi6091190.shtml)。

Android 16 的 Live Updates 本质 = **推广式（promoted）的进行中通知**：

- 需要 manifest 权限 `android.permission.POST_PROMOTED_NOTIFICATIONS`（非运行时权限）；
- 通知必须：
  - 请求推广：`EXTRA_REQUEST_PROMOTED_ONGOING` 或 `NotificationCompat.Builder#setRequestPromotedOngoing`（androidx core 1.17+）；
  - `FLAG_ONGOING_EVENT`（ongoing）；
  - 设置 `contentTitle`；
  - 不能使用自定义 `RemoteViews`（`customContentView`）；
  - 通知渠道 `IMPORTANCE` 不能是 `IMPORTANCE_MIN`；
  - 样式限于 Standard / BigText / CallStyle / ProgressStyle / MetricStyle。
- 呈现位置：通知栏顶部、锁屏、状态栏 chip（ColorOS 16 上即流体云形态）；
- 状态检测 API：
  - `Notification.FLAG_PROMOTED_ONGOING`
  - `Notification.hasPromotableCharacteristics()`
  - `NotificationManager.canPostPromotedNotifications()`
  - `Settings.ACTION_MANAGE_APP_PROMOTED_NOTIFICATIONS`（引导用户去系统设置开启）
- 官方文档：[Create live update notifications](https://developer.android.google.cn/develop/ui/views/notifications/live-update?hl=en)、[Progress-centric notifications（Notification.ProgressStyle）](https://developer.android.google.cn/about/versions/16/features/progress-centric-notifications?hl=en)、[Live Updates Codelab](https://developer.android.com/devsite/codelabs/notifications-rich-experience-live-updates)。

### 2.2 关键约束（决定我们的使用方式）

官方明确：Live Updates 用于**进行中、用户主动、时间敏感**的活动；**不适合“未来事件/日历提醒”**（但“即将开始”的事件可以提前一点开始展示）。

因此「北化课表」的合规使用窗口应该是：

```
上课前 15 分钟：开始发布 Live Update（倒计时 chip，setWhen + ChronometerCountDown）
上课中：        切换为“正在上课 · 还剩 X 分钟”，每 1~5 分钟更新进度（ProgressStyle 可选）
下课：          立即取消通知，回到普通闹钟模式
其余时间：       不发布 Live Update（只保留现有的普通上课提醒通知）
```

### 2.3 技术方案（v0.2.0 计划）

1. **升级构建**：compileSdk 36 / targetSdk 36（ColorOS 16 上完整呈现）+ AGP ≥ 8.9.x、androidx.core ≥ 1.17；运行时 `Build.VERSION.SDK_INT >= 36` 守卫，老系统走现有普通通知。
2. **新增 `FluidCloudNotifier`**（与现有 `ReminderScheduler` 并列，复用同一触发点）：
   - `showBeforeClass()`：BigTextStyle + `setRequestPromotedOngoing(true)` + `setWhen(上课时间)` + `setUsesChronometer(true)` + `setChronometerCountDown(true)` → 状态栏 chip 倒计时；
   - `showInClass()`：`Notification.ProgressStyle`，`setProgress(已过分钟数)`、segments 标出“课前/上课中/课间”，文本“高等数学 · 还剩 40 分钟 @ 主教-101”；
   - `dismiss()`：`NotificationManager.cancel()`；用 `setDeleteIntent` 感知用户划掉，不再重复发布。
3. **更新节奏**：上课中每 1 分钟（或 5 分钟）用 `AlarmManager.setExactAndAllowWhileIdle` 重发同 ID 通知（同 id + 更新内容即原地刷新），系统对 <1 秒的更新会合并，官方建议 ≤1 次/秒；
4. **老系统降级**：Android 15 及以下 / ColorOS 15：维持现有高优先级普通通知（ColorOS 15 的流体云不开放给普通 App，需要 OPPO Push 资质，见 2.4）；
5. **设置入口**：设置页新增“流体云/实时活动”开关 + 跳转 `ACTION_MANAGE_APP_PROMOTED_NOTIFICATIONS` 的引导按钮。

### 2.4 OPPO Push 服务端流体云（可选，P3）

若要做“服务端推课表变更/换手机同步提醒”，接 [OPPO 推送服务](https://open.oppomobile.com) 的流体云推送卡片（控制台配置见[流体云卡片设置项](https://open.oppomobile.com/documentation/page/info?id=13330)，另有 [OPPO Fluid Cloud Push Guide](https://help.aliyun.com/en/document_detail/2997310.html)）。需要 OPPO 开发者账号与推送资质。**本 App 纯本地提醒，MVP 不需要。**

---

## 3. 兼容性矩阵

| 设备/系统 | 桌面卡片 | 上课提醒 |
|---|---|---|
| ColorOS 16（OPPO） | 标准 AppWidget ✓ | Android 16 Live Updates → 流体云 ✓ |
| 原生 Android 16 | 标准 AppWidget ✓ | 推广式通知/状态栏 chip ✓ |
| ColorOS 15 / Android 13~15 | 标准 AppWidget ✓ | 普通高优先级通知（现状）|
| Android 8~12 | 标准 AppWidget ✓ | 普通通知（现状）|
| ColorOS 16 + OPPO 负一屏 | 需快应用卡片（账号/审核） | 流体云（无需额外适配）|

---

## 4. 落地排期建议

| 版本 | 内容 | 前置条件 |
|---|---|---|
| v0.1.3 ✅ 已交付 | Glance 桌面小组件（今日课程 + 本周课表）+ 设置入口 | 已完成（compileSdk 34）|
| v0.2.0 | 流体云上课提醒（Live Updates）+ 设置开关 | compileSdk 36 / AGP 升级 + ColorOS 16 真机验证 |
| v0.2.1 | 卡片点击深链、倒计时刷新优化、ColorOS 白名单引导 | 真机回归 |
| 不再规划 | OPPO 负一屏快应用卡片 / OPPO Push 流体云推送（需求决定只走原生安卓接口） | — |

## 5. 风险与对策

| 风险 | 对策 |
|---|---|
| 流体云形态因 OEM 有额外条件 | 用 `hasPromotableCharacteristics()` 探测；失败静默降级普通通知 |
| 用户划掉流体云后再发布造成骚扰 | `setDeleteIntent` 记录，当天不再重新发布 |
| Live Updates 政策（未来事件不可用） | 只在“课前 15 分钟 ~ 下课”窗口发布，严格合规 |
| compileSdk 36 升级带来回归 | 单独分支升级 AGP/依赖，先小部件后流体云，分版本交付 |
| ColorOS 16 无真机 | 先实现 + 单测模拟，上真机再做 UI 微调；旧包全部保留可回滚 |
