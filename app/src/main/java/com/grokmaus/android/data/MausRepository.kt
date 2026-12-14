package com.grokmaus.android.data

import android.content.Context
import android.os.Build
import com.grokmaus.android.notify.MausNotifier
import com.grokmaus.android.ui.components.stripMarkdownForPreview
import com.grokmaus.android.voice.MausVoiceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID

data class AppUiState(
    val connections: List<ServerConnection> = emptyList(),
    val activeConnection: ServerConnection? = null,
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val statusMessage: String = "未连接电脑端",
    val bots: List<WireBot> = emptyList(),
    val messagesByThread: Map<String, List<WireMessage>> = emptyMap(),
    val pendingApprovals: List<PendingApprovalItem> = emptyList(),
    val availableModels: List<ModelOption> = emptyList(),
    val hideToolLogs: Boolean = true,
    val keepAliveEnabled: Boolean = true,
    val preferComputerVoice: Boolean = true,
    val autoSpeakReplies: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val isRefreshing: Boolean = false,
    val lastSyncAt: Long = 0L
)

class MausRepository(
    private val context: Context,
    private val store: LocalStore,
    private val api: MausApiClient,
    private val notifier: MausNotifier,
    private val voiceManager: MausVoiceManager? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(
        AppUiState(
            connections = store.loadConnections(),
            hideToolLogs = store.isHideToolLogs(),
            keepAliveEnabled = store.isKeepAliveEnabled(),
            preferComputerVoice = store.isPreferComputerVoice(),
            autoSpeakReplies = store.isAutoSpeakReplies(),
            hapticsEnabled = store.isHapticsEnabled()
        )
    )
    val state: StateFlow<AppUiState> = _state.asStateFlow()

    init {
        restoreInitialState()
    }

    private fun restoreInitialState() {
        val connections = store.loadConnections()
        val activeId = store.getActiveConnectionId()
        val active = connections.firstOrNull { it.id == activeId } ?: connections.firstOrNull()
        if (store.isDemoMode() || (active?.isDemo == true)) {
            enableDemoMode(persist = false)
        } else if (active != null) {
            _state.update {
                it.copy(
                    connections = connections,
                    activeConnection = active,
                    connectionState = ConnectionState.CONNECTING,
                    statusMessage = "准备连接 ${active.name}"
                )
            }
            scope.launch { refreshFromServer() }
        }
    }

    fun enableDemoMode(persist: Boolean = true) {
        if (persist) {
            store.setDemoMode(true)
        }
        val demoConn = DemoDataProvider.demoConnection()
        val existing = store.loadConnections().filterNot { it.isDemo }
        val bots = DemoDataProvider.createBots()
        val msgs = DemoDataProvider.createMessages()
        _state.update {
            it.copy(
                connections = existing + demoConn,
                activeConnection = demoConn,
                connectionState = ConnectionState.DEMO,
                statusMessage = "Demo 预览模式（支持模拟对话与通知栏审批）",
                bots = bots,
                messagesByThread = msgs,
                pendingApprovals = computePendingApprovals(bots, msgs),
                availableModels = DemoDataProvider.demoModels(),
                lastSyncAt = System.currentTimeMillis()
            )
        }
    }

    suspend fun pairWithInvite(invite: ParsedPairingInvite): Result<ServerConnection> {
        val deviceName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
        var lastError: Throwable? = null

        for (candidate in invite.candidateUrls) {
            val healthOk = api.health(candidate).getOrDefault(false)
            if (!healthOk) {
                lastError = IllegalStateException("无法访问 $candidate（请确认手机与电脑在同一局域网或 Tailscale 已开启）")
                continue
            }
            val pairRes = api.pair(candidate, invite.credential, deviceName)
            if (pairRes.isSuccess) {
                val resp = pairRes.getOrThrow()
                val token = resp.token?.takeIf { it.isNotBlank() }
                    ?: return Result.failure(IllegalStateException("服务端未返回设备 token"))
                val conn = ServerConnection(
                    id = UUID.randomUUID().toString(),
                    name = resp.serverName?.takeIf { it.isNotBlank() } ?: invite.serverLabel,
                    baseUrl = candidate,
                    token = token,
                    deviceId = resp.device?.id
                )
                saveAndActivateConnection(conn)
                return Result.success(conn)
            } else {
                lastError = pairRes.exceptionOrNull()
            }
        }
        return Result.failure(lastError ?: IllegalStateException("所有候选地址均无法配对"))
    }

    private suspend fun saveAndActivateConnection(conn: ServerConnection) {
        store.setDemoMode(false)
        val updated = store.loadConnections()
            .filterNot { it.isDemo || it.baseUrl == conn.baseUrl } + conn
        store.saveConnections(updated)
        store.setActiveConnectionId(conn.id)
        _state.update {
            it.copy(
                connections = updated,
                activeConnection = conn,
                connectionState = ConnectionState.CONNECTING,
                statusMessage = "正在同步 ${conn.name}...",
                bots = emptyList(),
                messagesByThread = emptyMap(),
                pendingApprovals = emptyList()
            )
        }
        refreshFromServer()
    }

    fun switchConnection(connectionId: String) {
        val target = _state.value.connections.firstOrNull { it.id == connectionId } ?: return
        if (target.isDemo) {
            enableDemoMode(persist = true)
            return
        }
        store.setDemoMode(false)
        store.setActiveConnectionId(target.id)
        _state.update {
            it.copy(
                activeConnection = target,
                connectionState = ConnectionState.CONNECTING,
                statusMessage = "正在连接 ${target.name}...",
                bots = emptyList(),
                messagesByThread = emptyMap(),
                pendingApprovals = emptyList()
            )
        }
        scope.launch { refreshFromServer() }
    }

    fun removeConnection(connectionId: String) {
        val remaining = store.loadConnections().filterNot { it.id == connectionId }
        store.saveConnections(remaining)
        val wasActive = _state.value.activeConnection?.id == connectionId
        if (wasActive) {
            val next = remaining.firstOrNull()
            store.setActiveConnectionId(next?.id)
            if (next != null) {
                switchConnection(next.id)
            } else {
                store.setDemoMode(false)
                _state.update {
                    it.copy(
                        connections = emptyList(),
                        activeConnection = null,
                        connectionState = ConnectionState.DISCONNECTED,
                        statusMessage = "未连接电脑端",
                        bots = emptyList(),
                        messagesByThread = emptyMap(),
                        pendingApprovals = emptyList()
                    )
                }
            }
        } else {
            _state.update { it.copy(connections = remaining) }
        }
    }

    suspend fun refreshFromServer(showIndicator: Boolean = false): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未配置连接"))
        if (conn.isDemo) {
            _state.update { it.copy(isRefreshing = false, lastSyncAt = System.currentTimeMillis()) }
            return Result.success(Unit)
        }
        if (showIndicator) {
            _state.update { it.copy(isRefreshing = true) }
        }
        return try {
            val botsRes = api.fetchBots(conn)
            if (botsRes.isFailure) {
                val msg = botsRes.exceptionOrNull()?.message ?: "同步失败"
                _state.update {
                    it.copy(
                        isRefreshing = false,
                        connectionState = ConnectionState.ERROR,
                        statusMessage = msg
                    )
                }
                return Result.failure(botsRes.exceptionOrNull()!!)
            }
            val payload = botsRes.getOrThrow()
            val bots = payload.bots.orEmpty().filter { it.hidden != true }
            val mergedMessages = _state.value.messagesByThread.toMutableMap()
            payload.messages?.forEach { (threadId, list) ->
                val existing = mergedMessages[threadId].orEmpty()
                mergedMessages[threadId] = mergeServerMessageList(existing, list, keepOlderExisting = false)
            }
            val fetchedModels = api.fetchModels(conn).getOrDefault(_state.value.availableModels)
            val models = mergeKnownModels(fetchedModels, bots)
            val pending = computePendingApprovals(bots, mergedMessages)
            _state.update {
                it.copy(
                    isRefreshing = false,
                    connectionState = ConnectionState.CONNECTED,
                    statusMessage = "已连接 ${conn.name}",
                    bots = bots,
                    messagesByThread = mergedMessages,
                    pendingApprovals = pending,
                    availableModels = models,
                    lastSyncAt = System.currentTimeMillis()
                )
            }
            Result.success(Unit)
        } finally {
            _state.update { it.copy(isRefreshing = false) }
        }
    }

    suspend fun loadThreadHistory(threadId: String, loadOlder: Boolean = false) {
        val conn = _state.value.activeConnection ?: return
        if (conn.isDemo) return
        val existing = _state.value.messagesByThread[threadId].orEmpty()
        val beforeId = if (loadOlder) existing.firstOrNull()?.id else null
        api.fetchMessages(conn, threadId, limit = 50, before = beforeId).onSuccess { resp ->
            val fetched = resp.messages.orEmpty()
            val combined = mergeServerMessageList(existing, fetched, keepOlderExisting = loadOlder)
            _state.update { current ->
                val map = current.messagesByThread.toMutableMap()
                map[threadId] = combined
                current.copy(
                    messagesByThread = map,
                    pendingApprovals = computePendingApprovals(current.bots, map)
                )
            }
        }
    }

    suspend fun sendMessage(
        botId: String,
        threadId: String,
        text: String,
        attachments: List<WireAttachment> = emptyList()
    ): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        val sendId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val optimistic = WireMessage(
            id = "local_$sendId",
            role = "user",
            kind = "text",
            text = text,
            at = now,
            attachments = attachments.ifEmpty { null },
            sendId = sendId,
            clientId = sendId,
            localPending = !conn.isDemo
        )
        appendMessageLocal(threadId, optimistic)

        if (conn.isDemo) {
            simulateDemoReply(botId, threadId, text)
            return Result.success(Unit)
        }

        val res = api.sendMessage(conn, botId, threadId, text, sendId, attachments)
        if (res.isFailure) {
            markLocalMessageFailed(threadId, optimistic.id)
        }
        return res
    }

    private fun simulateDemoReply(botId: String, threadId: String, userText: String) {
        scope.launch {
            setBotBusyLocal(botId, true)
            delay(750)
            val botName = _state.value.bots.firstOrNull { it.id == botId }?.name ?: "Bot"
            val reply = WireMessage(
                id = "demo_reply_${System.currentTimeMillis()}",
                role = "bot",
                kind = "text",
                text = "收到：「$userText」。当前为 Demo 体验模式，配对真实电脑端 OpenMausBot 后即可由本地 Agent 执行。",
                at = System.currentTimeMillis(),
                turnTerminal = true
            )
            appendMessageLocal(threadId, reply)
            setBotBusyLocal(botId, false)
            notifier.showMessageNotification(botId, botName, threadId, reply.text.orEmpty())
            val st = _state.value
            if (st.autoSpeakReplies) {
                val bot = st.bots.firstOrNull { it.id == botId }
                voiceManager?.speak(
                    messageId = reply.id,
                    markdownText = reply.text.orEmpty(),
                    botVoiceId = bot?.voice,
                    connection = st.activeConnection,
                    preferComputerVoice = st.preferComputerVoice
                )
            }
        }
    }

    suspend fun respondApproval(
        botId: String,
        threadId: String,
        messageId: String,
        requestId: String,
        allow: Boolean,
        alwaysAllow: Boolean
    ): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (!conn.isDemo) {
            if (alwaysAllow) {
                val res = api.alwaysAllow(conn, botId, threadId, requestId)
                if (res.isFailure) {
                    // Fallback to standard respond allow
                    api.respondCard(conn, threadId, requestId, "allow").getOrElse {
                        return Result.failure(it)
                    }
                }
            } else {
                val behavior = if (allow) "allow" else "deny"
                api.respondCard(conn, threadId, requestId, behavior).getOrElse {
                    return Result.failure(it)
                }
            }
        }
        val verdict = when {
            alwaysAllow -> "Always Allow"
            allow -> "Allowed"
            else -> "Denied"
        }
        settleCardLocal(threadId, messageId, requestId, verdict, null)
        notifier.cancelNotification(requestId)
        return Result.success(Unit)
    }

    suspend fun respondQuestion(
        botId: String,
        threadId: String,
        messageId: String,
        requestId: String,
        answerText: String
    ): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (!conn.isDemo) {
            api.respondCard(conn, threadId, requestId, "answer", answerText).getOrElse {
                return Result.failure(it)
            }
        }
        settleCardLocal(threadId, messageId, requestId, answerText, answerText)
        notifier.cancelNotification(requestId)
        return Result.success(Unit)
    }

    suspend fun interruptBot(botId: String, threadId: String): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (conn.isDemo) {
            setBotBusyLocal(botId, false)
            return Result.success(Unit)
        }
        return api.interrupt(conn, botId, threadId)
    }

    suspend fun markBotRead(botId: String, threadId: String) {
        _state.update { current ->
            current.copy(
                bots = current.bots.map { if (it.id == botId) it.copy(unread = false) else it }
            )
        }
        val conn = _state.value.activeConnection ?: return
        if (!conn.isDemo) {
            api.markRead(conn, botId, threadId)
        }
    }

    suspend fun togglePinBot(botId: String, pinned: Boolean) {
        _state.update { current ->
            current.copy(
                bots = current.bots.map { if (it.id == botId) it.copy(pinned = pinned) else it }
            )
        }
        val conn = _state.value.activeConnection ?: return
        if (!conn.isDemo) {
            val patch = buildJsonObject { put("pinned", pinned) }
            api.patchBot(conn, botId, patch)
        }
    }

    suspend fun fetchAvailableVoices(): List<VoiceOption> {
        val conn = _state.value.activeConnection ?: return emptyList()
        if (conn.isDemo) {
            return listOf(
                VoiceOption("vivian", "Vivian", "自然女声"),
                VoiceOption("adam", "Adam", "沉稳男声"),
                VoiceOption("nova", "Nova", "清亮女声")
            )
        }
        return api.fetchVoices(conn).getOrDefault(emptyList())
    }

    suspend fun updateBotProfile(
        botId: String,
        name: String,
        title: String,
        description: String,
        soul: String?,
        notifications: Boolean,
        speakReplies: Boolean,
        voice: String?
    ): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (!conn.isDemo) {
            val patch = buildJsonObject {
                put("name", name)
                put("title", title)
                put("description", description)
                if (soul != null) put("soul", soul)
                put("notifications", notifications)
                put("speakReplies", speakReplies)
                if (voice.isNullOrBlank()) put("voice", JsonNull) else put("voice", voice)
            }
            val res = api.patchBotProfile(conn, botId, patch)
            if (res.isFailure) {
                val fallback = api.patchBot(conn, botId, patch)
                if (fallback.isFailure) return Result.failure(res.exceptionOrNull()!!)
                fallback.getOrNull()?.let { updatedBot -> applyUpdatedBot(updatedBot) }
            } else {
                res.getOrNull()?.let { updatedBot -> applyUpdatedBot(updatedBot) }
            }
        }
        _state.update { current ->
            current.copy(
                bots = current.bots.map {
                    if (it.id == botId) {
                        it.copy(
                            name = name,
                            title = title,
                            description = description,
                            soul = soul ?: it.soul,
                            notifications = notifications,
                            speakReplies = speakReplies,
                            voice = voice
                        )
                    } else it
                }
            )
        }
        return Result.success(Unit)
    }

    suspend fun updateBotMascotAppearance(
        botId: String,
        color: String,
        mascotBody: String,
        mascotFaceColor: String
    ): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (!conn.isDemo) {
            val patch = buildJsonObject {
                put("color", color)
                put("mascotBody", mascotBody)
                put("mascotBodyColor", color)
                put("mascotFaceColor", mascotFaceColor)
                put("avatarCrop", "mascot")
                put("avatarUrl", JsonNull)
                put("avatar", JsonNull)
            }
            val primaryRes = api.patchBot(conn, botId, patch)
            val finalRes = if (primaryRes.isFailure) api.patchBotProfile(conn, botId, patch) else primaryRes
            if (finalRes.isFailure) return Result.failure(finalRes.exceptionOrNull()!!)
            finalRes.getOrNull()?.let { applyUpdatedBot(it) }
        }
        val now = System.currentTimeMillis()
        _state.update { current ->
            current.copy(
                bots = current.bots.map {
                    if (it.id == botId) {
                        it.copy(
                            color = color,
                            mascotBody = mascotBody,
                            mascotBodyColor = color,
                            mascotFaceColor = mascotFaceColor,
                            avatarCrop = "mascot",
                            avatarUrl = null,
                            avatar = null,
                            updatedAt = now
                        )
                    } else it
                }
            )
        }
        return Result.success(Unit)
    }

    suspend fun updateBotPhotoAvatar(
        botId: String,
        mime: String,
        bytes: ByteArray,
        fileName: String
    ): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (conn.isDemo) {
            return Result.failure(IllegalStateException("Demo 模式下暂不支持保存自定义相册头像，请连接电脑端后使用"))
        }
        val uploadRes = api.uploadImage(conn, mime, bytes, fileName)
        if (uploadRes.isFailure) return Result.failure(uploadRes.exceptionOrNull()!!)
        val storedPath = uploadRes.getOrThrow().path.orEmpty()
        val fileNameOnly = storedPath.replace('\\', '/').substringAfterLast('/')
        if (fileNameOnly.isBlank()) {
            return Result.failure(IllegalStateException("上传头像返回值缺少文件路径"))
        }
        val avatarUrl = "/api/attachments/$fileNameOnly"
        val patch = buildJsonObject {
            put("avatarUrl", avatarUrl)
            put("avatarCrop", "circle")
        }
        val primaryRes = api.patchBotProfile(conn, botId, patch)
        val finalRes = if (primaryRes.isFailure) api.patchBot(conn, botId, patch) else primaryRes
        if (finalRes.isFailure) return Result.failure(finalRes.exceptionOrNull()!!)
        finalRes.getOrNull()?.let { applyUpdatedBot(it) }
        val now = System.currentTimeMillis()
        _state.update { current ->
            current.copy(
                bots = current.bots.map {
                    if (it.id == botId) {
                        it.copy(avatarUrl = avatarUrl, avatarCrop = "circle", updatedAt = now)
                    } else it
                }
            )
        }
        return Result.success(Unit)
    }

    private fun applyUpdatedBot(updated: WireBot) {
        _state.update { current ->
            current.copy(bots = current.bots.map { if (it.id == updated.id) updated else it })
        }
    }

    suspend fun refreshModels(): List<ModelOption> {
        val conn = _state.value.activeConnection ?: return _state.value.availableModels
        if (conn.isDemo) return _state.value.availableModels
        val fetched = api.fetchModels(conn).getOrNull() ?: emptyList()
        val merged = mergeKnownModels(fetched.ifEmpty { _state.value.availableModels }, _state.value.bots)
        _state.update { it.copy(availableModels = merged) }
        return merged
    }

    private fun mergeKnownModels(fetched: List<ModelOption>, bots: List<WireBot>): List<ModelOption> {
        val out = fetched.toMutableList()
        val seen = out.map { "${it.instanceId.lowercase()}::${it.model.lowercase()}" }.toMutableSet()
        fun addSelection(sel: ModelSelection?) {
            val modelId = sel?.model?.takeIf { it.isNotBlank() } ?: return
            val instId = sel.instanceId.orEmpty()
            val key = "${instId.lowercase()}::${modelId.lowercase()}"
            if (seen.add(key)) {
                out.add(
                    ModelOption(
                        instanceId = instId,
                        model = modelId,
                        label = sel.label?.takeIf { it.isNotBlank() } ?: modelId,
                        provider = sel.provider.orEmpty()
                    )
                )
            }
        }
        bots.forEach { b ->
            addSelection(b.modelSelection)
            b.tasks?.forEach { t -> addSelection(t.modelSelection) }
        }
        return out
    }

    suspend fun setBotModel(botId: String, threadId: String, selection: ModelOption): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (!conn.isDemo) {
            api.setModel(conn, botId, threadId, selection).getOrElse { return Result.failure(it) }
        }
        _state.update { current ->
            current.copy(
                bots = current.bots.map {
                    if (it.id == botId) {
                        it.copy(
                            modelSelection = ModelSelection(
                                instanceId = selection.instanceId,
                                model = selection.model,
                                label = selection.label,
                                provider = selection.provider
                            )
                        )
                    } else it
                }
            )
        }
        return Result.success(Unit)
    }

    suspend fun uploadImage(mime: String, bytes: ByteArray, fileName: String): Result<WireAttachment> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (conn.isDemo) {
            return Result.success(WireAttachment(kind = "image", path = "demo/$fileName", mime = mime, name = fileName))
        }
        return api.uploadImage(conn, mime, bytes, fileName)
    }

    suspend fun uploadFile(mime: String, bytes: ByteArray, fileName: String): Result<WireAttachment> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (conn.isDemo) {
            return Result.success(WireAttachment(kind = "file", path = "demo/$fileName", mime = mime, name = fileName))
        }
        return api.uploadFile(conn, mime, bytes, fileName)
    }

    fun setHideToolLogs(hide: Boolean) {
        store.setHideToolLogs(hide)
        _state.update { it.copy(hideToolLogs = hide) }
    }

    fun setKeepAliveEnabled(enabled: Boolean) {
        store.setKeepAliveEnabled(enabled)
        _state.update { it.copy(keepAliveEnabled = enabled) }
    }

    fun setPreferComputerVoice(prefer: Boolean) {
        store.setPreferComputerVoice(prefer)
        _state.update { it.copy(preferComputerVoice = prefer) }
    }

    fun setAutoSpeakReplies(autoSpeak: Boolean) {
        store.setAutoSpeakReplies(autoSpeak)
        _state.update { it.copy(autoSpeakReplies = autoSpeak) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        store.setHapticsEnabled(enabled)
        _state.update { it.copy(hapticsEnabled = enabled) }
    }

    fun buildAttachmentUrl(path: String): String? {
        val conn = _state.value.activeConnection ?: return null
        if (conn.isDemo) return null
        return api.buildAttachmentUrl(conn, path)
    }

    fun updateConnectionStatus(state: ConnectionState, message: String) {
        _state.update { it.copy(connectionState = state, statusMessage = message) }
    }

    fun handleSseEvent(eventId: String?, data: String) {
        val conn = _state.value.activeConnection ?: return
        if (!eventId.isNullOrBlank() && !conn.isDemo) {
            store.updateCursor(conn.id, eventId)
        }
        val frame = runCatching { MausJson.decodeFromString<ServerEventFrame>(data) }.getOrNull() ?: return
        when (frame.kind) {
            "hello" -> {
                _state.update {
                    it.copy(
                        connectionState = ConnectionState.CONNECTED,
                        statusMessage = "已连接 ${conn.name}（实时守护）",
                        lastSyncAt = System.currentTimeMillis()
                    )
                }
                if (frame.resumed != true) {
                    scope.launch { refreshFromServer() }
                }
            }
            "bot" -> {
                val bot = frame.bot ?: return
                _state.update { current ->
                    if (bot.hidden == true) {
                        current.copy(bots = current.bots.filterNot { it.id == bot.id })
                    } else {
                        val exists = current.bots.any { it.id == bot.id }
                        val newList = if (exists) {
                            current.bots.map { if (it.id == bot.id) bot else it }
                        } else {
                            listOf(bot) + current.bots
                        }
                        current.copy(bots = newList)
                    }
                }
            }
            "bots.order" -> {
                val ids = frame.botIds ?: return
                _state.update { current ->
                    val byId = current.bots.associateBy { it.id }
                    val reordered = ids.mapNotNull { byId[it] }
                    val extras = current.bots.filterNot { it.id in ids }
                    current.copy(bots = reordered + extras)
                }
            }
            "bot.deleted" -> {
                val removedId = frame.botId ?: return
                _state.update { current ->
                    current.copy(bots = current.bots.filterNot { it.id == removedId })
                }
            }
            "message", "message.patch" -> {
                val tId = frame.threadId ?: return
                val msg = frame.message ?: return
                upsertMessageFromServer(tId, msg)
            }
            "notify" -> {
                val notif = frame.notification ?: return
                dispatchServerNotification(notif)
            }
        }
    }

    fun triggerTestApprovalNotification() {
        val now = System.currentTimeMillis()
        val reqId = "test_req_$now"
        val bot = _state.value.bots.firstOrNull()
        val botId = bot?.id ?: "bot_chief"
        val botName = bot?.name ?: "Chief of Staff"
        val threadId = bot?.effectiveThreadId() ?: "thread_chief"

        val msg = WireMessage(
            id = "m_test_$now",
            role = "bot",
            kind = "options",
            at = now,
            card = OptionCardData(
                title = "测试通知栏审批",
                subtitle = "允许 $botName 执行测试命令并发送汇总报告吗？（可直接在通知栏点允许/拒绝）",
                options = listOf("Allow", "Deny"),
                requestType = "permission",
                requestId = reqId,
                tool = "demo_shell_exec",
                allowKey = "demo_shell_exec",
                allowSession = true
            )
        )
        appendMessageLocal(threadId, msg)
        val item = PendingApprovalItem(
            botId = botId,
            botName = botName,
            threadId = threadId,
            messageId = msg.id,
            requestId = reqId,
            title = "测试通知栏审批",
            subtitle = msg.card?.subtitle.orEmpty(),
            isQuestion = false,
            canAlwaysAllow = true,
            options = listOf("Allow", "Deny"),
            at = now
        )
        notifier.showApprovalNotification(item)
    }

    fun triggerTestQuestionNotification() {
        val now = System.currentTimeMillis()
        val reqId = "test_q_$now"
        val bot = _state.value.bots.firstOrNull()
        val botId = bot?.id ?: "bot_chief"
        val botName = bot?.name ?: "Chief of Staff"
        val threadId = bot?.effectiveThreadId() ?: "thread_chief"

        val msg = WireMessage(
            id = "m_test_q_$now",
            role = "bot",
            kind = "options",
            at = now,
            card = OptionCardData(
                title = "测试通知栏提问",
                subtitle = "$botName 询问：周报已整理完毕，请问何时发给全体成员？",
                options = listOf("立即发送", "明天上午 9 点", "我先再改改"),
                requestType = "question",
                requestId = reqId,
                questionRequest = QuestionRequestCardData(
                    questions = listOf(
                        AskQuestionItem(
                            question = "$botName 询问：周报已整理完毕，请问何时发给全体成员？",
                            options = listOf(
                                AskQuestionOption("立即发送"),
                                AskQuestionOption("明天上午 9 点"),
                                AskQuestionOption("我先再改改")
                            ),
                            custom = true
                        )
                    )
                )
            )
        )
        appendMessageLocal(threadId, msg)
        val item = PendingApprovalItem(
            botId = botId,
            botName = botName,
            threadId = threadId,
            messageId = msg.id,
            requestId = reqId,
            title = "测试通知栏提问",
            subtitle = msg.card?.subtitle.orEmpty(),
            isQuestion = true,
            canAlwaysAllow = false,
            options = listOf("立即发送", "明天上午 9 点", "我先再改改"),
            at = now
        )
        notifier.showApprovalNotification(item)
    }

    suspend fun toggleMessageReaction(
        threadId: String,
        messageId: String,
        emoji: String
    ): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        // Optimistic update immediately
        _state.update { current ->
            val list = current.messagesByThread[threadId].orEmpty().map { m ->
                if (m.id == messageId) {
                    m.copy(reactions = toggleReactionList(m.reactions, emoji))
                } else m
            }
            val map = current.messagesByThread.toMutableMap().apply { put(threadId, list) }
            current.copy(messagesByThread = map)
        }
        if (conn.isDemo) return Result.success(Unit)
        val res = api.reactToMessage(conn, threadId, messageId, emoji)
        res.onSuccess { serverMsg ->
            if (serverMsg != null) {
                upsertMessageFromServer(threadId, serverMsg)
            }
        }
        return res.map { }
    }

    private fun upsertMessageFromServer(threadId: String, msg: WireMessage) {
        var pendingToNotify: PendingApprovalItem? = null
        _state.update { current ->
            val oldList = current.messagesByThread[threadId].orEmpty()
            val updatedList = mergeUpsertMessage(oldList, msg)
            val map = current.messagesByThread.toMutableMap().apply { put(threadId, updatedList) }
            val botsUpdated = current.bots.map { b ->
                if (b.effectiveThreadId() == threadId) {
                    b.copy(updatedAt = maxOf(b.updatedAt ?: 0L, msg.at ?: System.currentTimeMillis()))
                } else b
            }
            val pending = computePendingApprovals(botsUpdated, map)
            val card = msg.card
            if (card != null && card.isPending()) {
                val rId = card.requestId.orEmpty()
                val dedupKey = "approval:$rId"
                if (!store.hasNotifiedKey(dedupKey)) {
                    store.markNotifiedKey(dedupKey)
                    pendingToNotify = pending.firstOrNull { it.requestId == rId }
                }
            }
            current.copy(
                bots = botsUpdated,
                messagesByThread = map,
                pendingApprovals = pending
            )
        }
        pendingToNotify?.let { notifier.showApprovalNotification(it) }
        if (msg.role == "bot" && msg.kind == "text" && !msg.isReceiptMessage() && msg.turnTerminal == true && !msg.text.isNullOrBlank()) {
            val st = _state.value
            val bot = st.bots.firstOrNull { it.effectiveThreadId() == threadId }
            if (st.autoSpeakReplies || bot?.speakReplies == true) {
                val speakKey = "spoken:${msg.id}"
                if (!store.hasNotifiedKey(speakKey)) {
                    store.markNotifiedKey(speakKey)
                    voiceManager?.speak(
                        messageId = msg.id,
                        markdownText = msg.text,
                        botVoiceId = bot?.voice,
                        connection = st.activeConnection,
                        preferComputerVoice = st.preferComputerVoice
                    )
                }
            }
        }
    }

    private fun dispatchServerNotification(notif: NotificationPayload) {
        val dedupKey = "notify:${notif.id.ifBlank { "${notif.kind}:${notif.threadId}:${notif.at}" }}"
        if (store.hasNotifiedKey(dedupKey)) return
        store.markNotifiedKey(dedupKey)

        when (notif.kind) {
            "approval", "question" -> {
                val matching = _state.value.pendingApprovals.firstOrNull { it.threadId == notif.threadId }
                if (matching != null) {
                    val reqKey = "approval:${matching.requestId}"
                    if (!store.hasNotifiedKey(reqKey)) {
                        store.markNotifiedKey(reqKey)
                        notifier.showApprovalNotification(matching)
                    }
                } else {
                    // Fallback plain notification that opens the thread
                    notifier.showMessageNotification(
                        notif.botId,
                        notif.botName.ifBlank { "MausBot" },
                        notif.threadId,
                        stripMarkdownForPreview(notif.body.ifBlank { notif.title })
                    )
                }
            }
            "done", "mention", "brief", "routine-failed", "turn-failed", "incident", "sign-in", "secret" -> {
                notifier.showMessageNotification(
                    notif.botId,
                    notif.botName.ifBlank { "MausBot" },
                    notif.threadId,
                    stripMarkdownForPreview(
                        notif.pushLine?.takeIf { it.isNotBlank() }
                            ?: notif.body.ifBlank { notif.title }
                    )
                )
            }
        }
    }

    private fun appendMessageLocal(threadId: String, msg: WireMessage) {
        _state.update { current ->
            val oldList = current.messagesByThread[threadId].orEmpty()
            val map = current.messagesByThread.toMutableMap().apply { put(threadId, oldList + msg) }
            current.copy(
                messagesByThread = map,
                pendingApprovals = computePendingApprovals(current.bots, map)
            )
        }
    }

    private fun markLocalMessageFailed(threadId: String, localId: String) {
        _state.update { current ->
            val list = current.messagesByThread[threadId].orEmpty().map {
                if (it.id == localId) it.copy(localPending = false, localFailed = true) else it
            }
            val map = current.messagesByThread.toMutableMap().apply { put(threadId, list) }
            current.copy(messagesByThread = map)
        }
    }

    private fun setBotBusyLocal(botId: String, busy: Boolean) {
        _state.update { current ->
            current.copy(bots = current.bots.map { if (it.id == botId) it.copy(busy = busy) else it })
        }
    }

    private fun settleCardLocal(
        threadId: String,
        messageId: String,
        requestId: String,
        verdict: String,
        answeredText: String?
    ) {
        _state.update { current ->
            val list = current.messagesByThread[threadId].orEmpty().map { m ->
                val c = m.card
                if (c != null && (m.id == messageId || c.requestId == requestId)) {
                    m.copy(card = c.copy(answered = verdict, answeredText = answeredText))
                } else m
            }
            val map = current.messagesByThread.toMutableMap().apply { put(threadId, list) }
            current.copy(
                messagesByThread = map,
                pendingApprovals = computePendingApprovals(current.bots, map)
            )
        }
    }

    companion object {
        fun mergeUpsertMessage(existing: List<WireMessage>, incoming: WireMessage): List<WireMessage> {
            val incomingTrimmedText = incoming.text.orEmpty().trim()
            val matchIdx = existing.indexOfFirst { old ->
                (incoming.id.isNotBlank() && old.id == incoming.id) ||
                    (!incoming.sendId.isNullOrBlank() && old.sendId == incoming.sendId) ||
                    (!incoming.clientId.isNullOrBlank() && old.clientId == incoming.clientId) ||
                    (
                        incoming.role == "user" &&
                            old.localPending &&
                            old.role == "user" &&
                            old.text.orEmpty().trim() == incomingTrimmedText &&
                            kotlin.math.abs((incoming.at ?: 0L) - (old.at ?: 0L)) <= 15_000L
                        )
            }
            val normalizedIncoming = incoming.copy(localPending = false, localFailed = false)
            return if (matchIdx >= 0) {
                existing.toMutableList().apply { set(matchIdx, normalizedIncoming) }
            } else {
                (existing + normalizedIncoming).sortedBy { it.at ?: 0L }
            }
        }

        fun mergeServerMessageList(
            existing: List<WireMessage>,
            fetched: List<WireMessage>,
            keepOlderExisting: Boolean,
            nowMs: Long = System.currentTimeMillis()
        ): List<WireMessage> {
            val base = if (keepOlderExisting) {
                var acc = existing
                fetched.forEach { msg ->
                    acc = mergeUpsertMessage(acc, msg)
                }
                return acc.sortedBy { it.at ?: 0L }
            } else {
                mutableListOf<WireMessage>()
            }
            // Deduplicate fetched messages keeping latest entry per non-blank id
            val seenIds = HashMap<String, Int>()
            fetched.forEach { raw ->
                val msg = raw.copy(localPending = false, localFailed = false)
                if (msg.id.isNotBlank()) {
                    val prevIdx = seenIds[msg.id]
                    if (prevIdx != null) {
                        base[prevIdx] = msg
                    } else {
                        seenIds[msg.id] = base.size
                        base.add(msg)
                    }
                } else {
                    base.add(msg)
                }
            }
            // Preserve recent optimistic localPending messages not yet reflected by server
            val pendingLocals = existing.filter { old ->
                old.localPending && (nowMs - (old.at ?: nowMs)) <= 60_000L
            }
            var result: List<WireMessage> = base.sortedBy { it.at ?: 0L }
            pendingLocals.forEach { pending ->
                val alreadyOnServer = result.any { srv ->
                    (pending.id.isNotBlank() && srv.id == pending.id) ||
                        (!pending.sendId.isNullOrBlank() && srv.sendId == pending.sendId) ||
                        (!pending.clientId.isNullOrBlank() && srv.clientId == pending.clientId) ||
                        (
                            srv.role == "user" &&
                                srv.text.orEmpty().trim() == pending.text.orEmpty().trim() &&
                                kotlin.math.abs((srv.at ?: 0L) - (pending.at ?: 0L)) <= 15_000L
                            )
                }
                if (!alreadyOnServer) {
                    result = (result + pending).sortedBy { it.at ?: 0L }
                }
            }
            return result
        }

        fun toggleReactionList(
            existing: List<MessageReaction>?,
            emoji: String,
            nowMs: Long = System.currentTimeMillis()
        ): List<MessageReaction> {
            val current = existing.orEmpty()
            val myPrev = current.firstOrNull { it.by == "user" }
            val withoutMine = current.filterNot { it.by == "user" }
            return if (myPrev?.emoji == emoji) {
                withoutMine
            } else {
                withoutMine + MessageReaction(emoji = emoji, by = "user", at = nowMs)
            }
        }

        fun computePendingApprovals(
            bots: List<WireBot>,
            messagesByThread: Map<String, List<WireMessage>>
        ): List<PendingApprovalItem> {
            val botByThread = bots.associateBy { it.effectiveThreadId() }
            val result = mutableListOf<PendingApprovalItem>()
            messagesByThread.forEach { (threadId, msgs) ->
                val bot = botByThread[threadId]
                msgs.forEach { msg ->
                    val card = msg.card
                    if (card != null && card.isPending()) {
                        val questionItem = card.questionRequest?.questions?.firstOrNull()
                        val opts = questionItem?.options?.map { it.label }
                            ?: card.options.orEmpty()
                        result.add(
                            PendingApprovalItem(
                                botId = bot?.id ?: msg.from?.botId.orEmpty(),
                                botName = bot?.name ?: msg.from?.name ?: "MausBot",
                                threadId = threadId,
                                messageId = msg.id,
                                requestId = card.requestId.orEmpty(),
                                title = stripMarkdownForPreview(card.title?.takeIf { it.isNotBlank() } ?: "需要确认"),
                                subtitle = stripMarkdownForPreview(
                                    card.subtitle?.takeIf { it.isNotBlank() }
                                        ?: questionItem?.question
                                        ?: card.held
                                        ?: "等待你的操作"
                                ),
                                isQuestion = card.isQuestion(),
                                canAlwaysAllow = card.canAlwaysAllow(),
                                options = opts,
                                at = msg.at ?: 0L
                            )
                        )
                    }
                }
            }
            return result.sortedByDescending { it.at }
        }
    }
}
