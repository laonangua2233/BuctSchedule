# 北化课表（BUCT Schedule）

从北京化工大学正方教务系统导入课程、生成本地周课表的 Android 应用（MVP 核心模块）。
本项目为教学/个人工具性质，**非北京化工大学官方应用**。

## 已实现（MVP）

- **正方教务课表解析**：`xskbcx_cxXsKb.html` 返回 JSON 的容错解析（多版本字段映射、`1-16周(单)` 等周次展开、节次连续展开）。
- **两种导入方式**
  - 网页授权导入（默认）：应用内 WebView 打开学校新版统一身份认证（sidportal.buct.edu.cn），登录成功后自动进入教务课表页并由 JS 抓取课表 JSON；支持图形验证码、短信与二次验证，密码不落盘。
  - 账号直连导入：OkHttp 复刻新版统一身份认证登录——提取 `execution` 与 `croypto` → AES-128-ECB/PKCS7 加密 → 表单登录 → 302 进入教务 → 抓取。
- **周课表（竖屏）**：按节次槽位垂直展示，无课时间段显示空白占位；周切换、今日卡片（当前/下一节课 + 倒计时）、课程详情、删除课程、手动添加课程。
- **数据层**：Room 持久化 + DataStore 设置 + 导入幂等覆盖。
- **系统通知上课提醒**：`AlarmManager.setExactAndAllowWhileIdle`，默认提前 15 分钟，开机/改时间后自动重建。
- **流体云（原生 Android 16 Live Updates）**：课前 15 分钟发布倒计时实时活动 → 上课中 ProgressStyle 进度 → 下课自动消失；ColorOS 16 自动呈现为流体云，老系统自动降级普通通知（可在设置中关闭）。
- **桌面小组件（原生 AppWidget + Jetpack Glance）**：今日课程卡片（2×2 起）与近三天课表卡片（4×3 起），结构化块状布局；App 数据变化、上课提醒触发、每 15 分钟自动刷新。
- **作息时间表**：网页导入时自动抓取教务页面节次时间；设置里可手动逐节编辑并保存，重复导入不覆盖自定义配置。

## 工程结构

```
app/             Compose UI、WebView 导入、系统通知提醒
core/network/    新版统一身份认证 + 正方教务 OkHttp 客户端（登录、课表抓取）
core/parser/     kbList JSON 解析、周次表达式解析（纯 Kotlin，重点单测）
core/schedule/   周课表引擎（周次/当天/当前下一节/冲突检测，纯 Kotlin）
core/data/       Room 数据库、Repository、Settings
core/model/      领域模型（Term / Course / ClassSession / WeekSchedule…）
```

`core/schedule` 与 `core/parser` 不依赖 Android，小组件、流体云等后续能力可直接复用。

## 构建要求

- Android Studio Ladybug 或更新版本（自带 JDK 17+）
- Gradle 8.11.1（仓库已含 `gradle-wrapper.properties`；如缺少 wrapper jar，在项目根目录执行一次 `gradle wrapper --gradle-version 8.11.1`，或直接让 Android Studio 用本地 Gradle 打开）
- compileSdk 36 / targetSdk 36 / minSdk 26 / Kotlin 2.0.21 / AGP 8.9.1

打开根目录 `buct-schedule/` 即可同步构建。首次运行在 API 33+ 设备上请允许通知权限。

## 使用流程

1. 首次启动进入「导入课表」；
2. 默认「网页授权导入」：在应用内打开学校新版统一身份认证页（sidportal.buct.edu.cn），用**学号和统一身份认证密码**登录；登录成功后会自动进入课表页并抓取。也可使用「统一身份认证快速登录」在 App 输入框提交（需要图形验证码/短信/二次验证时，请直接在下方网页中完成）；
3. 「账号直连导入」同样使用**统一身份认证密码**（无需正方教务单独密码）；登录失败时 App 会显示统一身份认证的真实错误提示；账号开启了图形验证码、短信或二次验证时请改用「网页授权导入」；
4. 弹出日期选择框，确认**本学期第 1 周周一**的日期；
5. 导入完成自动进入周课表；「添加」可手动补课；
6. 右上角「设置」可：开关上课提醒、调整提前分钟数、修改开学日期（第 1 周周一）；
7. 上课前 15 分钟会收到系统通知（默认开启，可在设置中关闭）。

## 已知限制与待办

- 作息时间默认 12 节通用时间；网页导入会自动尝试抓取教务页面节次时间，也可在设置中手动校准。
- 正方接口字段名随学校/版本漂移，如导入失败请用浏览器 F12 抓取
  `POST /jwglxt/kbcx/xskbcx_cxXsKb.html?gnmkdm=N2151` 的返回 JSON 并反馈。
- 未实现：ICS 导出、课程周次手动编辑。
- 直连登录遇到图形验证码、短信或二次验证会失败，请改用网页授权导入；统一身份认证页面再次改版时，网页授权导入无需改代码即可跟随学校页面更新。
- 统一身份认证登录参数（`execution`、`croypto`）每次打开登录页都会变化，直连模式每次登录都会重新获取；若学校调整字段或加密方式，需要按 F12 抓包更新 `SidHtmlParser` / `SidCrypto`。

## ColorOS 适配状态

- **桌面小组件**：Jetpack Glance 标准 AppWidget，ColorOS 桌面原生支持，已完成。
- **流体云**：Android 16 Live Updates（ColorOS 16 兼容 Google 实时活动 API），已完成，需 ColorOS 16 真机最终验证。
- **负一屏卡片 / OPPO Push**：按需求不做，只走原生安卓接口。

## 隐私说明

- 密码只在内存中用于登录，不落盘；直连模式 Cookie 只保存在内存。
- 课表数据全部存储在本机 Room 数据库，不包含任何上传逻辑。
- 请勿用于抢课、爬虫等滥用行为；请求频率已做单次导入限制。
