# 架构与协议设计文档

## 1. 整体架构

应用采用单 Activity + Jetpack Compose 状态驱动架构，`MausApplication` 持有全局单例（`LocalStore`、`MausApiClient`、`MausNotifier`、`MausVoiceManager`、`MausRepository`），保证后台 `MausKeepAliveService`、`ApprovalActionReceiver` 与前台 UI 共享同一份实时状态源（`StateFlow<AppUiState>`）。

```text
OpenMausBot Desktop / Server (companion :8810)
   ├── HTTP JSON API ◄──► MausApiClient ◄──► MausRepository (StateFlow) ◄──► Compose UI
   └── SSE /api/events ◄──► MausKeepAliveService ──► MausNotifier ──► ApprovalActionReceiver
```

---

## 2. 对接的 OpenMausBot `companion` 协议路由

| 模块 | 方法与路径 | 说明 |
| :--- | :--- | :--- |
| 健康检查 | `GET /api/health` | 配对前逐一探测候选地址连通性 |
| 设备配对 | `POST /api/pair` | 换取设备 `Bearer token` |
| 机器人列表 | `GET /api/bots?messages=50` | 拉取 Bot 快照与最近消息 |
| 历史分页 | `GET /api/threads/{threadId}/messages` | 拉取指定会话历史 |
| 发送消息 | `POST /api/bots/{botId}/messages` | 支持 `sendId` 幂等与乐观气泡去重 |
| 审批 / 提问 | `POST /api/threads/{threadId}/respond` | `behavior` 为 `allow` / `deny` / `answer` |
| 始终允许 | `POST /api/bots/{botId}/always-allow` | 记住工具放行权限 |
| 中断执行 | `POST /api/bots/{botId}/interrupt` | 停止当前运行中的 Bot 回合 |
| 标为已读 | `POST /api/bots/{botId}/read` | 清除服务端未读标记 |
| 资料与外观 | `PATCH /api/bots/{botId}/profile` & `PATCH /api/bots/{botId}` | 更新头像、小怪兽形状配色、名称、Soul、通知及语音偏好 |
| 模型列表与切换 | `GET /api/instances` & `PATCH/POST /api/bots/{botId}/model` | 读取与切换 Bot 模型 |
| 消息表情 | `POST /api/threads/{threadId}/messages/{messageId}/reactions` | 提交官方 6 枚表情：`👍 👎 ❤️ 😂 🎉 👀` |
| 附件上传 | `POST /api/attachments` & `POST /api/files` | 分别上传图片与通用文件（最大 20MB） |
| 语音接口 | `GET /api/config`、`GET /api/tts/voices`、`POST /api/tts/speak` | 读取电脑端 TTS 配置并合成 MP3 语音 |
| 实时事件流 | `GET /api/events?screens=off` | 携带 `Last-Event-ID` 断点续传的 SSE 长连接 |

---

## 3. 低功耗后台与通知栏直接审批链路

1. **零轮询长连接**：`MausKeepAliveService` 仅打开一条 `OkHttp` SSE 连接（`readTimeout = 0`、`pingInterval = 45s`），不持有常驻 `WakeLock`，无事件时 CPU 正常休眠。
2. **断网零耗电**：注册 `ConnectivityManager.NetworkCallback`，检测到无可用网络时立即停止重连定时器；网络恢复或 Wi-Fi/5G 切换后自动携带持久化的 `lastEventId` 重建连接。
3. **通知栏直接决策**：
   * `MausNotifier` 建立独立的高优先级审批渠道 `maus_approval`；
   * 审批卡片通知附带 `允许` / `拒绝` / `始终允许` `PendingIntent` 广播；提问通知附带 `RemoteInput` 与选项快捷按钮；
   * `ApprovalActionReceiver` 通过 `goAsync()` 在 `Dispatchers.IO` 协程直接向服务端发送决策并更新通知回执，无需拉起主界面。

---

## 4. UI 流畅度与 R8 构建优化

* **会话默认置底**：`ChatScreen` 的 `LazyColumn` 使用 `reverseLayout = true` 且配合 `top = 88.dp, bottom = 16.dp` 安全边距，单条消息不贴近顶栏，长会话第 0 帧即停在最底部。
* **设计 Token 与边界规范**：`ui/theme/Tokens.kt` 统一规定全站水平边界（`16.dp`）、顶部浮空栏（`44.dp`）、气泡分组圆角与安全边距；所有长按浮窗均通过 `FingerPopupPositionProvider` 在无黑幕遮罩下贴近手指并限制在窗口安全区域内。
* **富文本解析缓存**：`SimpleMarkdownText` 通过 `remember(markdown)` 缓存块级 AST 与 `AnnotatedString`，避免滚动重组期间重复执行正则解析。
* **R8 + ART Profile**：`release` 构建开启 `isMinifyEnabled = true` 与 `isShrinkResources = true` 并复用 `debug` 签名，显著缩减安装包体积并提升冷启动与列表帧率稳定性。
