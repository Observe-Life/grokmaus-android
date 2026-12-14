# GrokMausBot Android

**简体中文** | [English](README_EN.md)

[![Version](https://img.shields.io/badge/version-v1.2.6-111111.svg)](CHANGELOG.md)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-19B85B.svg)](#环境要求与构建)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7C5CE6.svg)](app/build.gradle.kts)
[![License](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

[OpenMausBot (MausBot)](https://github.com/milind-soni/OpenMausBot) 的非官方原生 Android 第三方客户端（Kotlin + Jetpack Compose）。  
采用极简 Grok Bot 风格聊天界面，直接对接电脑端 `companion` HTTP + SSE 协议，支持低功耗空闲长连接保活、通知栏直接审批/回复、3D 指针小怪兽动态表情、Markdown 表格与代码块渲染及语音输入/朗读。

---

## 主要界面预览

> 以下为基于 `v1.2.6` 界面布局与 Demo 模式数据渲染的效果预览图（支持直接替换为真机实拍截图）。

| 首页 · 官方小怪兽与状态动画 | 对话 · 全宽气泡与自由复制 | 机器人设置 · 官方造型定制 | 系统设置 · 触感与 OPPO 保活 |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/home.png" width="210" alt="首页界面"/> | <img src="docs/screenshots/chat.png" width="210" alt="聊天对话界面"/> | <img src="docs/screenshots/bot_settings.png" width="210" alt="机器人设置界面"/> | <img src="docs/screenshots/settings.png" width="210" alt="系统设置与保活界面"/> |

---

## 核心特性

1. **Grok Bot 极简视觉与无缝状态栏融合**
   * 纯白高留白首页、三列置顶大号机器人网格、无分割线会话列表与四级统一圆角体系（`MausDimens`）。
   * 聊天页采用半透明扁平胶囊顶栏，配合从屏幕最顶端贯穿系统状态栏的 6 停点垂直渐隐遮罩，消除顶栏与通知栏割裂感。
   * 纯不透明横向侧滑页面转场，可全局开关的触感震动反馈与无波纹干脆切换开关（`MausSwitch`）。

2. **官方 OpenMausBot 矢量素材与全套状态动画**
   * 直接移植 OpenMausBot 官方 10 种 SVG 轮廓路径（含 1:1 官方光标 `cursor`）、48 点眼环表情与官方三维对角高光渐变（支持 Chrome 金属质感）。
   * 支持 `data:image` Base64、相对路径与带 Bearer Token / Query Token 双重鉴权的云端自定义头像同步。
   * 完整实现官方状态动画：静止时自然微眨眼；思考/运行中启用节拍跳动与压扁伸展；待审批/警示状态（`alerting`）开启高频双轴震动并周期切换官方感叹号（`!`）；未读消息展示轻柔浮动提示。

3. **全宽气泡、长按震动菜单与原地「自由复制」**
   * 对话气泡保持完整阅读宽度，长按气泡或附件伴随触感震动弹出连续硬件柔光阴影菜单（6 枚官方 Emoji 反应 + 竖向「自由复制 / 复制全文 / 引用回复 / 语音朗读」）。
   * 点击「自由复制」后当条消息原地激活 `SelectionContainer` 自由划词选中，轻点任意空白处即可平滑退出。

4. **富文本 Markdown 与交互卡片全面适配**
   * 支持 GFM 横向可滑动表格、1~6 级标题、引用块、待办清单、代码块一键复制与链接点击。
   * 自动剥离 `[digest] ... reply:`、ANSI 转义符与不可见控制字符。
   * 完整适配工具审批卡片（`允许` / `始终允许` / `拒绝`）、多题多选提问卡片及图文/音频/通用文件附件卡片。

5. **低功耗后台守候与通知栏直接审批**
   * **零轮询单 SSE 保活**：`MausKeepAliveService` 仅维护一条空闲 SSE 连接，不持常驻 `WakeLock`，断网时自动停表并在恢复后携带 `Last-Event-ID` 断点续传。
   * **通知栏直接决策**：高优先级 `maus_approval` 通知直接提供审批按钮与 `RemoteInput` 快捷文本回复，通过 `ApprovalActionReceiver` 在后台完成提交并更新回执。
   * **隐身保活选项**：保活通道采用极简静默配置，并提供一键直达系统渠道开关彻底隐藏常驻通知（不影响审批通知）。

6. **多媒体、语音与离线体验**
   * 支持相册图片/任意文件上传（`/api/attachments`、`/api/files`）、麦克风语音听写、电脑端 `/api/tts/speak` 与本地中文 TTS 降级播报。
   * 竖屏沉浸式 ZXing 二维码扫描（零 GMS 依赖，兼容国行设备，支持手电筒与相册截图识码）。
   * 内置独立「测试与实验室」与离线 **Demo 模式**，无需后端即可完整体验对话流与通知审批测试。

---

## 快速上手与 OPPO (ColorOS) 保活设置

1. **安装或构建 APK**：在 [Releases](../../releases) 下载打包好的 APK，或参考下方源码构建。
2. **电脑端配对**：在电脑端 OpenMausBot 设置开启手机配对，支持局域网 IP、Tailscale 或自建 HTTPS 域名，打开 App 扫码或粘贴 `openmausbot://pair?...` / 网页配对链接。
3. **免配对先行体验**：若暂无电脑环境，可在配对页底部直接进入 **Demo 模式**。
4. **OPPO / 国行设备防杀后台建议**：
   * 进入首页左上角头像 → **设置** → **后台与通知**；
   * 授予「系统通知权限」，点击「忽略电池优化」加入系统白名单；
   * 按需点击「隐藏保活常驻通知」关闭常驻保活图标，同时保留高优先级审批弹窗；
   * 点击「OPPO 后台保活指南」前往系统应用信息页，开启 **允许完全后台行为** 与 **允许自启动**，并在最近任务界面锁定本应用。

---

## 环境要求与构建

* **JDK**：17（已验证：Microsoft OpenJDK `17.0.19`）
* **Android SDK**：`compileSdk = 35`、`minSdk = 26`、`targetSdk = 35`
* **构建栈**：Gradle `8.7` / AGP `8.5.2` / Kotlin `2.0.21` / Jetpack Compose BOM `2024.10.01`

在项目根目录创建 `local.properties` 并配置本机 SDK 路径（例如 `sdk.dir=C\:\\Users\\YourName\\AppData\\Local\\Android\\Sdk`）后执行：

```powershell
# 运行全部单元测试
.\gradlew.bat testDebugUnitTest

# 构建 Debug APK
.\gradlew.bat assembleDebug

# 构建 R8 压缩与资源裁剪版 Release APK
.\gradlew.bat assembleRelease
```

输出产物命名遵循：`app/build/outputs/apk/<buildType>/GrokMausBot-v<versionName>-<buildType>.apk`。

---

## 安全与签名说明

* **局域网明文传输**：[AndroidManifest.xml](app/src/main/AndroidManifest.xml) 当前启用了 `android:usesCleartextTraffic="true"`，用于兼容同一局域网下未配置 TLS 证书的本地 OpenMausBot `companion` 服务（如 `http://192.168.x.x:8810`）。在公网或不可信网络环境下，强烈建议配合 HTTPS 反向代理或 Tailscale 等加密隧道使用。
* **Release 签名**：为便于个人真机直接覆盖安装测试，[app/build.gradle.kts](app/build.gradle.kts) 中 `release` 构建类型当前默认复用了 `debug` 签名配置。若面向公开发行，请替换为自己的正式 Keystore 签名配置（切勿将密钥文件提交至仓库）。

---

## 项目结构

```text
├── README.md                                   # 中文说明文档
├── README_EN.md                                # English documentation
├── CHANGELOG.md                                # 版本更新日志
├── LICENSE                                     # MIT License
├── docs/
│   ├── ARCHITECTURE.md                         # 架构与 companion 协议设计说明
│   └── screenshots/                            # 主要界面预览图
└── app/src/
    ├── main/
    │   ├── AndroidManifest.xml
    │   ├── res/                                # 图标、主题与竖屏扫码布局
    │   └── java/com/grokmaus/android/
    │       ├── MausApplication.kt              # 应用级依赖装配
    │       ├── MainActivity.kt                 # 路由导航、侧滑转场与深链处理
    │       ├── data/
    │       │   ├── Models.kt                   # 协议数据模型与容错解析
    │       │   ├── PairingParser.kt            # 配对链接与二维码解析
    │       │   ├── MausApiClient.kt            # OkHttp + SSE 客户端与多格式模型解析
    │       │   ├── LocalStore.kt               # SharedPreferences 本地持久化
    │       │   ├── DemoDataProvider.kt         # 离线 Demo 模拟数据
    │       │   └── MausRepository.kt           # 单一状态源、乐观更新与消息合并
    │       ├── notify/
    │       │   ├── MausNotifier.kt             # 3 渠道通知与 RemoteInput 构建
    │       │   └── ApprovalActionReceiver.kt   # 通知栏按钮与快捷回复后台广播处理
    │       ├── service/
    │       │   ├── MausKeepAliveService.kt     # 单 SSE 低功耗前台守护服务
    │       │   └── BootReceiver.kt             # 开机与升级自启恢复
    │       ├── voice/
    │       │   └── MausVoiceManager.kt         # 电脑端/本地 TTS 与语音听写
    │       └── ui/
    │           ├── theme/
    │           │   ├── Theme.kt                # 黑白极简明暗主题
    │           │   └── Tokens.kt               # 4 级圆角、间距与动效常量规范
    │           ├── components/
    │           │   ├── OfficialMascotAssets.kt # OpenMausBot 官方矢量轮廓、眼环表情与感叹号图元
    │           │   ├── BotMascotAvatar.kt      # 官方渐变、震动感叹号/思考动画与头像同步
    │           │   ├── FloatingContextMenu.kt  # 硬件连续投影悬浮菜单、长按震动与可滚动下拉
    │           │   ├── MausDesignSystem.kt     # 通用卡片、顶栏、无波纹开关与触感工具
    │           │   ├── SimpleMarkdown.kt       # 富文本 AST 解析与调试符号清理
    │           │   └── ModernScanOverlayView.kt# 扫码框与扫描光束视图
    │           └── screens/
    │               ├── HomeScreen.kt           # 置顶网格、会话列表与长按快捷菜单
    │               ├── ChatScreen.kt           # 置底全宽对话流、无缝顶栏遮罩与自由复制模式
    │               ├── BotSettingsScreen.kt    # 机器人外观、人设、模型与音色设置
    │               ├── SettingsScreen.kt       # 连接管理、后台保活与 OPPO 引导
    │               ├── DiagnosticsScreen.kt    # 独立测试与实验室页面
    │               ├── PairingScreen.kt        # 扫码/链接/手动配对与 Demo 入口
    │               └── PortraitCaptureActivity.kt # 竖屏扫码与相册二维码识别
    └── test/java/com/grokmaus/android/
        └── ProtocolAndModelsTest.kt            # 协议解析、遮罩布局与清洗单元测试
```

---

## 相关文档

* [架构与协议设计文档](docs/ARCHITECTURE.md)
* [版本更新日志 (Changelog)](CHANGELOG.md)
* [MIT License](LICENSE)
