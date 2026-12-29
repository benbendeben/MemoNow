# 暂记 · MemoNow

**数据本机 · 隐私自持** — 把短信、通知、截图里的取件码、车次、取餐号等小事，整理成一张张清爽的票券卡片。

> 无账号 · 不联网 · 无广告 · 全免费

## 功能

- **智能识别**：快递短信到达时在本机识别取件码 / 地址 / 快递公司并直接成卡；通知栏、截图、粘贴原文也能识别。
- **16 类事项**：快递、取餐、排队、出行、乘车、航班、停车、电影、演唱会、赛事、提醒、签到、约会、纪念日、疫苗、购物、信用卡还款。
- **票券卡片**：18 种主题色，取件码一眼看清；支持深色 / 浅色模式。
- **收件箱**：新快递短信（含系统短信通知兜底）按严格规则直接入库；其它通知 / 截屏内容先进草稿，点「确认入库」才写进卡片库。
- **桌面小组件**：快递等信息常显在桌面上 / 锁屏，结束进程后内容仍在。打开能一眼看到，方便你取快递时不用各种app打开找取件码。

## 截图

| | | |
|---|---|---|
| ![取件码一眼看清](screenshots/01.png) | ![过往票券一目了然](screenshots/02.png) | ![粘贴原文智能识别](screenshots/03.png) |
| ![短信通知自动成卡](screenshots/04.png) | ![大小事分门别类](screenshots/05.png) | ![数据本机隐私自持](screenshots/06.png) |

## 权限说明

| 权限 | 用途 | 是否可拒绝 |
|---|---|---|
| 接收短信 RECEIVE_SMS | 新快递短信到达那一刻读取这一条正文，本机识别并成卡；**不读历史短信、不发短信** | 可拒绝，拒绝后退回通知栏识别 |
| 通知使用权 | 读取通知栏文字生成待确认草稿，需你在系统设置里手动开启 | 可拒绝 |
| 发送通知 POST_NOTIFICATIONS | 草稿提示、卡片显示 | 可拒绝 |
| 读取图片 READ_MEDIA_IMAGES | 读取你主动选的截图做本机 OCR | 可拒绝 |
| 开机启动 RECEIVE_BOOT_COMPLETED | 重启后重绘小组件、恢复定时任务、重绑通知监听 | 普通权限，自动授予 |

**不申请联网权限**（AndroidManifest 中已移除 INTERNET），无账号、无支付、无第三方 SDK。完整说明见 [PRIVACY_POLICY.md](PRIVACY_POLICY.md)。

> 小米 / Redmi / HyperOS 等机型需在「设置 → 应用设置 → 权限管理 → 暂记 → 其他权限」把「通知类短信」设为「始终允许」，后台才能正常接收快递短信。

## 下载

在 [Releases](../../releases) 下载正式签名 APK（证书 CN=MemoNow）。当前版本 **v1.10**。

## 从源码构建

需要 JDK 17 + Android SDK（compileSdk 35）。

- Windows：双击 `build-apk.bat`
- 命令行：`./gradlew assembleRelease`

> 仓库**不含签名密钥**。若需自己构建正式签名包，请在 `app/keystore.properties` 配置你自己的 keystore（ gradle 从该文件读取 storeFile / storePassword / keyAlias / keyPassword ）。

## 技术栈

Kotlin + Jetpack Compose + Hilt + Room + WorkManager + Navigation Compose + ML Kit（设备端离线 OCR）

## 开源协议

[MIT](LICENSE) — 可自由使用、修改、分发，只需保留版权声明。

## 开发者

玩ai的摄影师阿浩 · wuaiwanyi@163.com
