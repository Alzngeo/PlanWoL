# PlanWoL

**Android 上的 Wake-on-LAN 定时唤醒工具** —— 让家里的电脑按计划自动开机。

局域网魔术包、每周 / 每隔 N 天计划、多设备、远程中继、推送通知，界面参考 KernelSU / Miuix 风格。

[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
[![Platform](https://img.shields.io/badge/Android-8.0%2B-green.svg)](https://developer.android.com)
[![Version](https://img.shields.io/badge/version-1.0.0-orange.svg)](https://github.com/Alzneo/PlanWoL)

![设备页](docs/screenshot.png)

## 功能

### 定时唤醒

- **仅一次 / 每天 / 每周几 / 每隔 N 天** 四种重复方式；
- 使用系统精确闹钟（`AlarmManager.setExactAndAllowWhileIdle`），App 未打开、屏幕锁定也会触发；
- 重启手机后自动恢复所有计划；
- 每个计划可命名、搜索，并单独选择多台设备；
- **计划不强制绑定设备**：可以先建计划，之后再补设备。

### 设备管理

- 保存名称、MAC、IP 地址、广播地址（可选）、端口；
- 广播地址优先于 IP：适合跨网段广播或中继地址；
- 设备与计划互相独立：删除设备不会删除计划，执行时自动跳过已删除设备；
- 搜索框支持按名称 / MAC / 地址过滤；
- **长按设备或计划进入批量管理**：全选、批量唤醒、批量删除。

### 设备详情

- 顶部「‹ 设备名称」，支持自定义横幅背景图（可裁切展示、可清除）；
- 唤醒 / 编辑 / 计划 / 更多 四个 Lucide 图标操作；
- 编辑在虚线框内完成，保存后原地展示信息；
- 「计划」在框内勾选已保存的计划，保存后立即更新关联；
- 进入 / 退出详情页跟随「过渡动画」设置。

<table>
<tr>
<td><img src="docs/device-detail.png" alt="设备详情"></td>
<td><img src="docs/device-edit.png" alt="框内编辑"></td>
<td><img src="docs/device-plans.png" alt="框内选择计划"></td>
</tr>
</table>

### 运行与权限

- 「运行」页集中显示 **通知权限 / 精确闹钟 / 电池优化** 状态，一键申请或跳转系统设置；
- 可选 **前台服务常驻**，通知栏显示下一次唤醒时间；
- 可选 **Root 守护**：加入 Doze 白名单、放开后台限制，并安装 Magisk / KernelSU / APatch 开机脚本，被杀后自动拉起。

### 推送通知

唤醒成功或失败后可推送到：

- 邮箱（SMTP，支持 SSL / STARTTLS / 不加密）
- 企业微信机器人
- Server 酱
- 自定义 Webhook（支持自定义请求头与 JSON 模板）

多个渠道可同时启用，支持单独测试与停用。

### 远程唤醒

跨 NAT / 跨网段时，用局域网内的常开设备运行中继脚本：

```
手机 ── UDP（可选令牌）──▶ 中继 ── 广播 ──▶ 目标电脑
```

中继脚本见 [`relay/wol-relay.mjs`](relay/wol-relay.mjs)，部署说明见 [`relay/README.md`](relay/README.md)。

### 外观与多语言

- 浅色 / 深色 / 跟随系统，Monet 取色与自定义强调色（含最近使用颜色）；
- 导航位置：顶部标签 / 侧栏 / 底栏 / 跟随设备；
- 过渡动画：关闭 / 淡入 / 滑动 / 缩放，可调时长；
- 背景：纯色、图片、高斯模糊强度；
- 内置简体中文、繁體中文、English，可导入 `.lang` 语言包。

<table>
<tr>
<td><img src="docs/theme.png" alt="主题设置"></td>
<td><img src="docs/settings.png" alt="设置"></td>
<td><img src="docs/run.png" alt="运行与权限"></td>
</tr>
</table>

## 安装

从 [Releases](https://github.com/Alzneo/PlanWoL/releases) 下载 APK，或自行构建后安装 `WOLScheduler.apk`：

```bash
adb install -r WOLScheduler.apk
```

也可以把 APK 传到手机点击安装（需允许安装未知来源应用）。

- 包名：`com.planwol.app`
- minSdk 26（Android 8.0），targetSdk 33
- 首次使用请授予 **通知** 与 **闹钟和提醒** 权限

## 快速开始

1. 手机与电脑连接到同一 Wi-Fi / 局域网；
2. 「设备」页点「＋」，填写 MAC 地址（Windows 可用 `ipconfig /all` 查看）；
3. 同一网段可直接填 `255.255.255.255`，被路由器拦截时改填网段广播地址（如 `192.168.1.255`）；
4. 「计划」页新建计划，选择时间、重复方式与设备；
5. 到点后 App 会发送 Wake-on-LAN 魔术包；建议先在目标电脑 BIOS / 网卡驱动中开启 **Wake-on-LAN**。

> 跨网络时无法直接发公网 IP，请部署中继，并在设备里填写中继地址与令牌。

## 权限说明

| 权限 | 用途 |
|---|---|
| `INTERNET` | 发送魔术包、推送、中继请求 |
| `ACCESS_NETWORK_STATE` / `ACCESS_WIFI_STATE` | 判断网络状态 |
| `POST_NOTIFICATIONS` | 前台服务通知、推送（Android 13+） |
| `SCHEDULE_EXACT_ALARM` | 精确闹钟定时唤醒 |
| `RECEIVE_BOOT_COMPLETED` | 重启后恢复计划 |
| `WAKE_LOCK` | 到点唤醒 CPU 执行发送 |
| `FOREGROUND_SERVICE` | 可选的前台常驻服务 |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | 引导加入电池优化白名单 |

## 从源码构建

项目**不依赖 Gradle 构建**，使用 Android SDK 命令行工具直接打包：

### 环境要求

- Windows + PowerShell
- JDK 17
- Android SDK，包含：
  - build-tools `36.0.0`
  - platform `android-37.0`

### 构建

```powershell
$env:JAVA_HOME = "C:\path\to\jdk-17"
$env:ANDROID_SDK_ROOT = "$env:LOCALAPPDATA\Android\Sdk"

.\build.ps1
```

也可以显式传入路径：

```powershell
.\build.ps1 -Jdk "C:\path\to\jdk-17" -Sdk "C:\path\to\Android\Sdk"
```

脚本会依次执行 `aapt2 compile/link` → `javac` → `d8` → `zipalign` → `apksigner`，输出 `WOLScheduler.apk`。

> 首次构建会在 `signing/` 下生成自签名 keystore（默认口令 `wolsched`），该目录已被 `.gitignore` 排除。
> **公开 fork 前请替换为你自己的签名文件**，不要提交私人 keystore 或口令。

### 测试

```powershell
.\tests\run.ps1        # WOL / 地址 / 时间计算 / 语言解析
.\tests\run-push.ps1   # SMTP / HTTP 推送报文
node relay/relay-test.mjs
```

## 项目结构

```
android-wol/
├── app/src/main/
│   ├── java/com/planwol/app/   # 全部 Java 源码（无 AndroidX）
│   ├── res/                     # 布局、图标、主题资源
│   └── assets/lang/             # 内置语言包
├── docs/                        # README 截图
├── relay/                       # Node.js 中继与测试
├── tests/                       # JVM 单元测试
├── signing/                     # 本地签名（请勿公开）
├── build.ps1                    # 无 Gradle 构建脚本
└── WOLScheduler.apk             # 本地构建产物（不提交）
```

主要代码：

- `MainActivity.java`：全部界面与交互（纯 Java 代码构建 View）
- `Store.java`：设备 / 计划 / 设置持久化
- `Wol.java`：魔术包、地址校验与广播地址计算
- `AlarmScheduler.java` / `WakeReceiver.java`：定时与触发
- `WolService.java` / `RootKeeper.java`：前台服务与 Root 守护
- `PushService.java` / `SmtpSender.java` / `HttpSender.java`：推送

## 语言包

格式为 UTF-8 文本，每行 `key=value`：

```ini
app_name=PlanWoL
tab_devices=设备
tab_plans=计划
```

- 未覆盖的 key 回退到简体中文；
- 至少 5 条且必须包含 `app_name`；
- 导入后作为新语言出现在「设置 → 语言」中。

## 隐私

- 所有设备、计划、设置数据仅保存在本机 SharedPreferences；
- 不包含统计 SDK、广告 SDK，不访问第三方分析服务；
- 推送凭据（SMTP 密码、SendKey、Webhook 头）以明文保存在应用私有目录，请自行评估风险；
- 应用允许 `http://` 推送地址，公网环境建议使用 HTTPS。

## 开源许可

本项目使用 [MIT License](LICENSE)。

第三方资源：

- [Lucide](https://lucide.dev) 图标 —— ISC License（版权声明见 [NOTICE](NOTICE)）
- Android SDK —— Apache-2.0

## 链接

- GitHub：<https://github.com/Alzneo/PlanWoL>
- 问题反馈：<https://github.com/Alzneo/PlanWoL/issues>

---

如果这个项目对你有帮助，欢迎 Star ⭐
