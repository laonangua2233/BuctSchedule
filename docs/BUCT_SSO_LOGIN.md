# 新版统一身份认证（sidportal）登录协议

> 记录时间：2026-12-30。学校认证页面改版后，App 的 `SidHtmlParser` / `SidCrypto` / 快速登录注入脚本均以此为准；
> 若以后登录失败，请先用浏览器 F12 重新核对页面结构与字段。

## 入口与跳转

- 登录入口：`https://sidportal.buct.edu.cn/login?service=https%3A%2F%2Fjwglxt.buct.edu.cn%2Fsso%2Fjziotlogin`
- 教务课表页未登录时先 302 到 `/jwglxt/xtgl/login_slogin.html`（正方本地登录页）；`https://jwglxt.buct.edu.cn/sso/jziotlogin` 则 302 到上面的 sidportal 登录页。
- sidportal 登录成功后会 302 回到 `https://jwglxt.buct.edu.cn/sso/jziotlogin?ticket=…`，教务系统校验 ticket 后写入教务会话并进入教务首页（如 `/jwglxt/xtgl/index_initMenu.html`）。

## 登录页关键节点

页面是 Angular 单页应用（`/public/cas-login/main-es2015.*.js` 等），登录所需参数直接输出在隐藏节点中：

| 节点 id | 含义 |
| --- | --- |
| `#login-page-flowkey` | 本次登录流程的 `execution`（约 12 KB 的 Base64 串） |
| `#login-croypto` | 本次登录的 AES-128 密钥，Base64，解码后 16 字节；每次打开页面都会变化 |
| `#login-error-msg` | 登录失败时服务端渲染的错误提示（里面包着 `<span>`） |
| `#login-error-code` | 错误码（注意：普通“用户名或密码错误”时可能为空） |
| `#captcha-url` | 非空表示需要图形验证码 |
| `#normalLoginForm` | 用户名密码登录表单：`method=POST`、`action=login` |
| `#nameInput` | 用户名输入框（`name=username`） |
| `#submitBtn` | 登录按钮 |

隐藏表单字段：`type=UsernamePassword`、`_eventId=submit`、`geolocation=`、`execution=<flowkey>`、`captcha_code=`。

## 加密与提交

登录页自己的 `onSubmit`（在 `main-es2015` 中）会：

1. 取 `key = #login-croypto` 的文本；
2. `password = CryptoJS.AES.encrypt(明文密码, Base64.parse(key), {mode: ECB, padding: Pkcs7}).toString()`；
3. 追加隐藏字段并 `form.submit()`：

| 字段 | 值 |
| --- | --- |
| `type` | `UsernamePassword` |
| `_eventId` | `submit` |
| `geolocation` | 空 |
| `execution` | `#login-page-flowkey` 文本 |
| `captcha_code` | 空（或页面验证码输入值） |
| `username` | 学号 |
| `password` | AES-128-ECB/PKCS7 密文（Base64） |
| `croypto` | 本次 AES 密钥（Base64） |
| `captcha_payload` | `AES(key, "{}")`（无验证码时） |

提交地址是 `https://sidportal.buct.edu.cn/login`（表单 `action=login`，不要带 `service` 查询参数；`service` 已编码在 `execution` 中）。

实测（2026-12-30，使用不存在的账号）：POST 返回 **HTTP 401**，正文仍是登录页，并带有 `#login-error-msg` = “用户名或密码错误”。提交错误/过期字段则不会被当成正常登录请求处理。

## App 中的两种实现

- **网页授权导入**：WebView 直接打开 sidportal 登录页，登录后自动进入课表页抓取；快速登录输入框通过注入脚本读取页面上的 `execution`/`croypto`，用页面自带的 `CryptoJS` 加密后追加隐藏字段并 `form.submit()`，与真实登录页行为一致。
- **账号直连导入**：`ZfApiClient.login()` 用 OkHttp 完成同样的 GET → AES 加密 → POST → 302 流程，Cookie 由 `MemoryCookieJar` 自动保存；测试账号回显错误码说明协议字段正确。

## 失败/限制

- 出现 `#captcha-url`（图形验证码）、短信验证码、通行密钥或二次验证时，直连会失败并提示改用「网页授权导入」；网页导入可直接在页面完成这些验证。
- 若学校再次改版（字段名、加密方式变化），需要更新 `SidHtmlParser` / `SidCrypto`；网页授权导入通常更能跟随页面变化。
