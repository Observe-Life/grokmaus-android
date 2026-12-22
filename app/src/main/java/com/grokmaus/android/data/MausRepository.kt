package com.grokmaus.android.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.LruCache
import com.grokmaus.android.notify.MausNotifier
import com.grokmaus.android.service.MausKeepAliveService
import com.grokmaus.android.ui.components.TimelineStep
import com.grokmaus.android.ui.components.TimelineStepStatus
import com.grokmaus.android.ui.components.stripMarkdownForPreview
import com.grokmaus.android.voice.MausVoiceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** 流式回复缓冲：一次回合中 assistant 文本的增量累计（UI-only 状态，不落盘）。 */
data class StreamingReply(
    val messageId: String? = null,
    val text: String = ""
)

data class AppUiState(
    val connections: List<ServerConnection> = emptyList(),
    val activeConnection: ServerConnection? = null,
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val statusMessage: String = "未连接电脑端",
    val bots: List<WireBot> = emptyList(),
    val groups: List<WireGroup> = emptyList(),
    val messagesByThread: Map<String, List<WireMessage>> = emptyMap(),
    val activeThreadByBot: Map<String, String> = emptyMap(),
    val hasMoreByThread: Map<String, Boolean> = emptyMap(),
    val loadingOlderThreads: Set<String> = emptySet(),
    val loadingThreads: Set<String> = emptySet(),
    val isInitialLoading: Boolean = false,
    val draftsByThread: Map<String, String> = emptyMap(),
    val pendingApprovals: List<PendingApprovalItem> = emptyList(),
    val availableModels: List<ModelOption> = emptyList(),
    val routines: List<WireRoutine> = emptyList(),
    val routineRuns: List<WireRoutineRun> = emptyList(),
    val liveStepsByThread: Map<String, List<TimelineStep>> = emptyMap(),
    val isLoadingRoutines: Boolean = false,
    val hideToolLogs: Boolean = true,
    val keepAliveEnabled: Boolean = true,
    val preferComputerVoice: Boolean = true,
    val autoSpeakReplies: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val landscapeEnabled: Boolean = false,
    val chatFontScale: ChatFontScale = ChatFontScale.NORMAL,
    val notificationPrefs: NotificationPreferences = NotificationPreferences(),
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
    private val oldestCursorByThread = ConcurrentHashMap<String, String>()
    private val lastThreadSyncAt = ConcurrentHashMap<String, Long>()
    private val snapshotFile: File by lazy {
        File(context.filesDir, "repo_snapshot_v1.json")
    }
    @Volatile
    private var saveSnapshotJob: Job? = null
    // M13：流式线程按 bot 记账（botId → threadId）。全局单槽会让任一 bot 的 busy==false
    // 帧误清其它 bot 正在流式的气泡；delta 时用 bots 反查归属，busy 帧只清该 bot 自己的线程。
    private val streamingThreadByBot = ConcurrentHashMap<String, String>()
    private val imageCacheDir: File by lazy {
        File(context.cacheDir, "maus_img_cache").apply { mkdirs() }
    }
    private val imageMemoryCache = object : LruCache<String, Bitmap>(
        ((Runtime.getRuntime().maxMemory() / 1024L) / 12L).toInt().coerceIn(8 * 1024, 24 * 1024)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    private val _state = MutableStateFlow(
        AppUiState(
            connections = store.loadConnections(),
            hideToolLogs = store.isHideToolLogs(),
            keepAliveEnabled = store.isKeepAliveEnabled(),
            preferComputerVoice = store.isPreferComputerVoice(),
            autoSpeakReplies = store.isAutoSpeakReplies(),
            hapticsEnabled = store.isHapticsEnabled(),
            landscapeEnabled = store.isLandscapeEnabled(),
            chatFontScale = store.getChatFontScale()
        )
    )
    val state: StateFlow<AppUiState> = _state.asStateFlow()

    // 流式回复缓冲独立成流（S5）：每个 delta 只更新这张小 Map，不再整份替换 AppUiState；
    // ChatScreen 按 threadId 订阅并节流，避免整屏重组与整段 markdown 重解析。
    private val _streamingByThread = MutableStateFlow<Map<String, StreamingReply>>(emptyMap())
    val streamingByThread: StateFlow<Map<String, StreamingReply>> = _streamingByThread.asStateFlow()

    /** 连接级重置（S1/M13）：清空流式缓冲与按 bot 记账，防止跨连接/断线残留。 */
    private fun resetStreamingBuffers() {
        _streamingByThread.value = emptyMap()
        streamingThreadByBot.clear()
    }

    /** 权威帧/回合终止/打断后的记账清理（M13）：移除所有指向该线程的记账项。 */
    private fun forgetStreamingThread(threadId: String) {
        streamingThreadByBot.entries.removeIf { it.value == threadId }
    }

    init {
        restoreInitialState()
    }

    private fun restoreInitialState() {
        val connections = _state.value.connections
        val activeId = store.getActiveConnectionId()
        val active = connections.firstOrNull { it.id == activeId } ?: connections.firstOrNull()
        if (store.isDemoMode() || (active?.isDemo == true)) {
            enableDemoMode(persist = false)
            scope.launch {
                val drafts = store.loadDrafts()
                val prefs = store.loadNotificationPrefs()
                _state.update { it.copy(draftsByThread = drafts, notificationPrefs = prefs) }
            }
        } else if (active != null) {
            _state.update {
                it.copy(
                    activeConnection = active,
                    connectionState = ConnectionState.CONNECTING,
                    statusMessage = "准备连接 ${active.name}",
                    isInitialLoading = true
                )
            }
            scope.launch {
                val drafts = store.loadDrafts()
                val prefs = store.loadNotificationPrefs()
                val savedFailed = store.loadFailedMessages()
                val snap = readSnapshotFromDisk(active.id)
                if (snap != null && (snap.bots.isNotEmpty() || snap.groups.isNotEmpty())) {
                    val merged = snap.messagesByThread.toMutableMap()
                    savedFailed.forEach { (tid, failedList) ->
                        val cur = merged[tid].orEmpty()
                        val extras = failedList.filter { fl -> cur.none { it.id == fl.id } }
                        if (extras.isNotEmpty()) {
                            merged[tid] = (cur + extras).sortedBy { it.at ?: 0L }
                        }
                    }
                    _state.update { cur ->
                        // Preserve any state already populated if refresh finished first
                        if (cur.bots.isNotEmpty() || cur.activeConnection?.id != active.id) {
                            cur.copy(
                                draftsByThread = drafts,
                                notificationPrefs = prefs,
                                isInitialLoading = false
                            )
                        } else {
                            cur.copy(
                                draftsByThread = drafts,
                                notificationPrefs = prefs,
                                bots = snap.bots,
                                groups = snap.groups,
                                messagesByThread = merged,
                                activeThreadByBot = snap.activeThreadByBot,
                                hasMoreByThread = snap.hasMoreByThread,
                                availableModels = snap.availableModels,
                                pendingApprovals = computePendingApprovals(snap.bots, merged),
                                isInitialLoading = false
                            )
                        }
                    }
                } else {
                    _state.update { cur ->
                        cur.copy(
                            draftsByThread = drafts,
                            notificationPrefs = prefs,
                            messagesByThread = if (cur.messagesByThread.isEmpty()) savedFailed else cur.messagesByThread
                        )
                    }
                }
                refreshFromServer()
            }
        } else {
            scope.launch {
                val drafts = store.loadDrafts()
                val prefs = store.loadNotificationPrefs()
                _state.update { it.copy(draftsByThread = drafts, notificationPrefs = prefs) }
            }
        }
    }

    private fun readSnapshotFromDisk(expectedConnId: String): StartupSnapshot? {
        return runCatching {
            if (!snapshotFile.isFile || snapshotFile.length() == 0L) return null
            val raw = snapshotFile.readText(Charsets.UTF_8)
            val snap = MausJson.decodeFromString<StartupSnapshot>(raw)
            snap.takeIf { it.connectionId == expectedConnId }
        }.getOrNull()
    }

    private fun clearDiskSnapshot() {
        saveSnapshotJob?.cancel()
        runCatching { snapshotFile.delete() }
    }

    private fun scheduleSaveSnapshot() {
        val stateSnapshot = _state.value
        val conn = stateSnapshot.activeConnection ?: return
        if (conn.isDemo || (stateSnapshot.bots.isEmpty() && stateSnapshot.groups.isEmpty())) return
        saveSnapshotJob?.cancel()
        saveSnapshotJob = scope.launch {
            delay(650L)
            val cur = _state.value
            val activeConn = cur.activeConnection ?: return@launch
            if (activeConn.id != conn.id || activeConn.isDemo) return@launch
            runCatching {
                val compactBots = cur.bots.map { it.copy(messages = null) }
                val compactGroups = cur.groups.map { it.copy(messages = null) }
                val compactMessages = HashMap<String, List<WireMessage>>(cur.messagesByThread.size)
                cur.messagesByThread.forEach { (tid, list) ->
                    val nonFailed = list.filterNot { it.localFailed }.takeLast(25)
                    if (nonFailed.isNotEmpty()) {
                        compactMessages[tid] = nonFailed
                    }
                }
                val payload = StartupSnapshot(
                    connectionId = activeConn.id,
                    bots = compactBots,
                    groups = compactGroups,
                    messagesByThread = compactMessages,
                    activeThreadByBot = cur.activeThreadByBot,
                    hasMoreByThread = cur.hasMoreByThread,
                    availableModels = cur.availableModels,
                    savedAt = System.currentTimeMillis()
                )
                val tmp = File(context.filesDir, "repo_snapshot_v1.tmp")
                tmp.writeText(MausJson.encodeToString(payload), Charsets.UTF_8)
                if (!tmp.renameTo(snapshotFile)) {
                    snapshotFile.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
                    tmp.delete()
                }
            }
        }
    }

    fun enableDemoMode(persist: Boolean = true) {
        if (persist) {
            store.setDemoMode(true)
        }
        oldestCursorByThread.clear()
        val demoConn = DemoDataProvider.demoConnection()
        val existing = store.loadConnections().filterNot { it.isDemo }
        val bots = DemoDataProvider.createBots()
        val msgs = DemoDataProvider.createMessages()
        val routines = DemoDataProvider.demoRoutines()
        val runs = DemoDataProvider.demoRoutineRuns()
        _state.update {
            it.copy(
                connections = existing + demoConn,
                activeConnection = demoConn,
                connectionState = ConnectionState.DEMO,
                statusMessage = "Demo 预览模式（支持模拟对话与通知栏审批）",
                bots = bots,
                groups = emptyList(),
                messagesByThread = msgs,
                activeThreadByBot = bots.associate { b -> b.id to b.effectiveThreadId() },
                hasMoreByThread = emptyMap(),
                liveStepsByThread = emptyMap(),
                pendingApprovals = computePendingApprovals(bots, msgs),
                availableModels = DemoDataProvider.demoModels(),
                routines = routines,
                routineRuns = runs,
                lastSyncAt = System.currentTimeMillis()
            )
        }
        // 连接级状态重置（S1）：流式缓冲一并清空，防止跨连接/断线残留。
        resetStreamingBuffers()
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
        oldestCursorByThread.clear()
        lastThreadSyncAt.clear()
        clearDiskSnapshot()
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
                isInitialLoading = true,
                bots = emptyList(),
                messagesByThread = emptyMap(),
                hasMoreByThread = emptyMap(),
                liveStepsByThread = emptyMap(),
                pendingApprovals = emptyList()
            )
        }
        resetStreamingBuffers()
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
        oldestCursorByThread.clear()
        lastThreadSyncAt.clear()
        clearDiskSnapshot()
        _state.update {
            it.copy(
                activeConnection = target,
                connectionState = ConnectionState.CONNECTING,
                statusMessage = "正在连接 ${target.name}...",
                isInitialLoading = true,
                bots = emptyList(),
                messagesByThread = emptyMap(),
                hasMoreByThread = emptyMap(),
                liveStepsByThread = emptyMap(),
                pendingApprovals = emptyList()
            )
        }
        resetStreamingBuffers()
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
                oldestCursorByThread.clear()
                lastThreadSyncAt.clear()
                clearDiskSnapshot()
                _state.update {
                    it.copy(
                        connections = emptyList(),
                        activeConnection = null,
                        connectionState = ConnectionState.DISCONNECTED,
                        statusMessage = "未连接电脑端",
                        bots = emptyList(),
                        messagesByThread = emptyMap(),
                        hasMoreByThread = emptyMap(),
                        liveStepsByThread = emptyMap(),
                        pendingApprovals = emptyList()
                    )
                }
                resetStreamingBuffers()
            }
        } else {
            _state.update { it.copy(connections = remaining) }
        }
    }

    suspend fun refreshFromServer(showIndicator: Boolean = false): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未配置连接"))
        if (conn.isDemo) {
            _state.update { it.copy(isRefreshing = false, isInitialLoading = false, lastSyncAt = System.currentTimeMillis()) }
            return Result.success(Unit)
        }
        if (showIndicator) {
            _state.update { it.copy(isRefreshing = true) }
        }
        return try {
            coroutineScope {
                val modelsDeferred = async { api.fetchModels(conn) }
                val routinesDeferred = async { api.fetchRoutines(conn) }

                val botsRes = api.fetchBots(conn)
                if (botsRes.isFailure) {
                    modelsDeferred.cancel()
                    routinesDeferred.cancel()
                    val msg = botsRes.exceptionOrNull()?.message ?: "同步失败"
                    _state.update {
                        it.copy(
                            isRefreshing = false,
                            isInitialLoading = false,
                            connectionState = ConnectionState.ERROR,
                            statusMessage = msg
                        )
                    }
                    return@coroutineScope Result.failure(botsRes.exceptionOrNull()!!)
                }

                val payload = botsRes.getOrThrow()
                val bots = payload.bots.orEmpty().filter { it.hidden != true }
                val groups = payload.groups.orEmpty()
                val mergedMessages = _state.value.messagesByThread.toMutableMap()
                val storedFailed = store.loadFailedMessages()
                storedFailed.forEach { (tid, failedList) ->
                    val cur = mergedMessages[tid].orEmpty()
                    val extras = failedList.filter { fl -> cur.none { it.id == fl.id } }
                    if (extras.isNotEmpty()) {
                        mergedMessages[tid] = (cur + extras).sortedBy { it.at ?: 0L }
                    }
                }
                val hasMoreMap = _state.value.hasMoreByThread.toMutableMap()
                val syncNow = System.currentTimeMillis()

                fun mergeSnapshotThread(tId: String, embedded: List<WireMessage>, explicitHasMore: Boolean?) {
                    if (tId.isBlank()) return
                    val existing = mergedMessages[tId].orEmpty()
                    val alreadyPagedOlder = existing.size > embedded.size && oldestCursorByThread.containsKey(tId)
                    if (embedded.isNotEmpty()) {
                        mergedMessages[tId] = mergeServerMessageList(
                            existing = existing,
                            fetched = embedded,
                            keepOlderExisting = alreadyPagedOlder
                        )
                        lastThreadSyncAt[tId] = syncNow
                        if (!alreadyPagedOlder) {
                            firstServerMessageId(embedded)?.let { oldestCursorByThread[tId] = it }
                        }
                    }
                    if (!alreadyPagedOlder) {
                        if (explicitHasMore != null) {
                            hasMoreMap[tId] = explicitHasMore
                        } else if (embedded.isNotEmpty() && !hasMoreMap.containsKey(tId)) {
                            hasMoreMap[tId] = embedded.size >= 12
                        }
                    }
                }

                payload.messages?.forEach { (threadId, list) ->
                    mergeSnapshotThread(threadId, list, explicitHasMore = null)
                }
                bots.forEach { bot ->
                    mergeSnapshotThread(bot.effectiveThreadId(), bot.messages.orEmpty(), bot.hasMore)
                }
                groups.forEach { group ->
                    mergeSnapshotThread(group.threadId, group.messages.orEmpty(), group.hasMore)
                }

                val pending = computePendingApprovals(bots, mergedMessages)
                val preliminaryModels = mergeKnownModels(_state.value.availableModels, bots)

                // Publish bots, groups, and messages IMMEDIATELY without waiting on models/routines
                _state.update { current ->
                    val activeThreads = current.activeThreadByBot.toMutableMap()
                    bots.forEach { b ->
                        val chosen = activeThreads[b.id]
                        val knownIds = b.allTasksSorted().map { it.threadId }.toSet()
                        if (chosen.isNullOrBlank() || chosen !in knownIds) {
                            activeThreads[b.id] = b.effectiveThreadId()
                        }
                    }
                    current.copy(
                        isRefreshing = false,
                        isInitialLoading = false,
                        connectionState = ConnectionState.CONNECTED,
                        statusMessage = "已连接 ${conn.name}",
                        bots = bots,
                        groups = groups,
                        messagesByThread = mergedMessages,
                        activeThreadByBot = activeThreads,
                        hasMoreByThread = hasMoreMap,
                        pendingApprovals = pending,
                        availableModels = preliminaryModels,
                        lastSyncAt = syncNow
                    )
                }

                val fetchedModels = modelsDeferred.await().getOrDefault(_state.value.availableModels)
                val models = mergeKnownModels(fetchedModels, bots)
                val routinesResp = routinesDeferred.await().getOrNull()
                _state.update { current ->
                    current.copy(
                        availableModels = models,
                        routines = routinesResp?.routines ?: current.routines,
                        routineRuns = mergeRoutineRuns(routinesResp?.runs, routinesResp?.history, current.routineRuns)
                    )
                }
                scheduleSaveSnapshot()
                Result.success(Unit)
            }
        } finally {
            _state.update { it.copy(isRefreshing = false, isInitialLoading = false) }
        }
    }

    suspend fun loadThreadHistoryIfNeeded(threadId: String, maxAgeMs: Long = 10_000L): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (conn.isDemo || threadId.isBlank()) return Result.success(Unit)
        val hasMsgs = !_state.value.messagesByThread[threadId].isNullOrEmpty()
        val age = System.currentTimeMillis() - (lastThreadSyncAt[threadId] ?: 0L)
        if (hasMsgs && age < maxAgeMs) {
            return Result.success(Unit)
        }
        return loadThreadHistory(threadId, loadOlder = false, limit = 35)
    }

    suspend fun loadThreadHistory(
        threadId: String,
        loadOlder: Boolean = false,
        limit: Int = if (loadOlder) 50 else 35
    ): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (conn.isDemo || threadId.isBlank()) return Result.success(Unit)
        if (loadOlder) {
            if (_state.value.loadingOlderThreads.contains(threadId)) return Result.success(Unit)
            if (_state.value.hasMoreByThread[threadId] == false) return Result.success(Unit)
            _state.update { it.copy(loadingOlderThreads = it.loadingOlderThreads + threadId) }
        } else {
            _state.update { it.copy(loadingThreads = it.loadingThreads + threadId) }
        }
        return try {
            val existing = _state.value.messagesByThread[threadId].orEmpty()
            val beforeId = if (loadOlder) {
                oldestCursorByThread[threadId]?.takeIf { it.isNotBlank() }
                    ?: firstServerMessageId(existing)
            } else null
            if (loadOlder && beforeId == null) {
                _state.update {
                    it.copy(
                        hasMoreByThread = it.hasMoreByThread + (threadId to false),
                        loadingOlderThreads = it.loadingOlderThreads - threadId
                    )
                }
                return Result.success(Unit)
            }

            fun applyFetchedPage(resp: ThreadMessagesResponse) {
                val fetched = resp.messages.orEmpty()
                val combined = mergeServerMessageList(existing, fetched, keepOlderExisting = loadOlder)
                val firstServerId = firstServerMessageId(fetched)
                if (firstServerId != null) {
                    oldestCursorByThread[threadId] = firstServerId
                } else if (!loadOlder) {
                    oldestCursorByThread.remove(threadId)
                }
                lastThreadSyncAt[threadId] = System.currentTimeMillis()
                val nextHasMore = if (loadOlder) {
                    (resp.hasMore == true) && fetched.isNotEmpty() && combined.size > existing.size
                } else {
                    resp.hasMore ?: (fetched.size >= limit)
                }
                _state.update { current ->
                    val map = current.messagesByThread.toMutableMap()
                    map[threadId] = combined
                    current.copy(
                        messagesByThread = map,
                        hasMoreByThread = current.hasMoreByThread + (threadId to nextHasMore),
                        pendingApprovals = computePendingApprovals(current.bots, map)
                    )
                }
                if (!loadOlder) {
                    scheduleSaveSnapshot()
                }
            }

            val res = api.fetchMessages(conn, threadId, limit = limit, before = beforeId)
            if (res.isSuccess) {
                applyFetchedPage(res.getOrThrow())
                Result.success(Unit)
            } else {
                val err = res.exceptionOrNull() ?: IllegalStateException("加载失败")
                if (loadOlder && err is ApiException && err.code == 404) {
                    val fallbackId = existing.firstOrNull {
                        isServerCursorableMessage(it) && it.id != beforeId
                    }?.id
                    if (fallbackId != null) {
                        val retryRes = api.fetchMessages(conn, threadId, limit = limit, before = fallbackId)
                        if (retryRes.isSuccess) {
                            applyFetchedPage(retryRes.getOrThrow())
                            return Result.success(Unit)
                        }
                    }
                    oldestCursorByThread.remove(threadId)
                    _state.update {
                        it.copy(hasMoreByThread = it.hasMoreByThread + (threadId to false))
                    }
                    Result.success(Unit)
                } else {
                    Result.failure(err)
                }
            }
        } finally {
            if (loadOlder) {
                _state.update { it.copy(loadingOlderThreads = it.loadingOlderThreads - threadId) }
            } else {
                _state.update { it.copy(loadingThreads = it.loadingThreads - threadId) }
            }
        }
    }

    suspend fun loadThreadAround(threadId: String, messageId: String) {
        val conn = _state.value.activeConnection ?: return
        if (conn.isDemo || threadId.isBlank() || messageId.isBlank()) return
        api.fetchMessages(conn, threadId, limit = 50, around = messageId).onSuccess { resp ->
            val fetched = resp.messages.orEmpty()
            if (fetched.isEmpty()) return@onSuccess
            _state.update { current ->
                val existing = current.messagesByThread[threadId].orEmpty()
                var acc = existing
                fetched.forEach { acc = mergeUpsertMessage(acc, it) }
                val map = current.messagesByThread.toMutableMap()
                map[threadId] = acc.sortedBy { it.at ?: 0L }
                current.copy(
                    messagesByThread = map,
                    pendingApprovals = computePendingApprovals(current.bots, map)
                )
            }
        }
    }

    fun selectBotThread(botId: String, threadId: String) {
        if (botId.isBlank() || threadId.isBlank()) return
        _state.update { current ->
            current.copy(activeThreadByBot = current.activeThreadByBot + (botId to threadId))
        }
        val conn = _state.value.activeConnection
        if (conn != null && !conn.isDemo) {
            scope.launch {
                api.selectBotTask(conn, botId, threadId).onSuccess { updatedBot ->
                    if (updatedBot != null) applyUpdatedBot(updatedBot)
                }
            }
            scope.launch {
                loadThreadHistoryIfNeeded(threadId)
            }
        }
    }

    suspend fun createNewSession(botId: String, title: String? = null): Result<String?> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (conn.isDemo) {
            val newTid = "demo_thread_${System.currentTimeMillis()}"
            val newTask = WireTask(
                threadId = newTid,
                title = title?.trim()?.takeIf { it.isNotEmpty() } ?: "新会话",
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            )
            _state.update { current ->
                current.copy(
                    bots = current.bots.map { b ->
                        if (b.id == botId) {
                            b.copy(threadId = newTid, tasks = listOf(newTask) + b.tasks.orEmpty())
                        } else b
                    },
                    activeThreadByBot = current.activeThreadByBot + (botId to newTid)
                )
            }
            return Result.success(newTid)
        }
        val res = api.createBotTask(conn, botId, title)
        if (res.isFailure) return Result.failure(res.exceptionOrNull()!!)
        val updatedBot = res.getOrNull()
        if (updatedBot != null) {
            applyUpdatedBot(updatedBot)
            val newTid = updatedBot.effectiveThreadId()
            _state.update { it.copy(activeThreadByBot = it.activeThreadByBot + (botId to newTid)) }
            loadThreadHistory(newTid, loadOlder = false)
            return Result.success(newTid)
        }
        refreshFromServer()
        val refreshedTid = _state.value.bots.firstOrNull { it.id == botId }?.effectiveThreadId()
        if (!refreshedTid.isNullOrBlank()) {
            _state.update { it.copy(activeThreadByBot = it.activeThreadByBot + (botId to refreshedTid)) }
        }
        return Result.success(refreshedTid)
    }

    fun saveDraft(threadId: String, text: String) {
        if (threadId.isBlank()) return
        val existing = _state.value.draftsByThread[threadId].orEmpty()
        if (existing == text) return
        store.saveDraft(threadId, text)
        _state.update { current ->
            val next = current.draftsByThread.toMutableMap()
            if (text.isBlank()) next.remove(threadId) else next[threadId] = text
            current.copy(draftsByThread = next)
        }
    }

    suspend fun retryFailedMessage(botId: String, threadId: String, failedMsg: WireMessage): Result<Unit> {
        deleteFailedMessage(threadId, failedMsg.id)
        return sendMessage(
            botId = botId,
            threadId = threadId,
            text = failedMsg.text.orEmpty(),
            attachments = failedMsg.attachments.orEmpty()
        )
    }

    fun deleteFailedMessage(threadId: String, messageId: String) {
        var nextMessages: Map<String, List<WireMessage>>? = null
        _state.update { current ->
            val list = current.messagesByThread[threadId].orEmpty().filterNot { it.id == messageId }
            val map = current.messagesByThread.toMutableMap().apply { put(threadId, list) }
            nextMessages = map
            current.copy(messagesByThread = map)
        }
        nextMessages?.let { store.saveFailedMessages(it) }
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

        val isGroup = _state.value.groups.any { it.id == botId || it.threadId == threadId }
        val res = if (isGroup) {
            val gid = _state.value.groups.firstOrNull { it.threadId == threadId || it.id == botId }?.id ?: botId
            api.sendGroupMessage(conn, gid, threadId, text, sendId, attachments)
        } else {
            api.sendMessage(conn, botId, threadId, text, sendId, attachments)
        }
        if (res.isFailure) {
            markLocalMessageFailed(threadId, optimistic.id)
        } else {
            saveDraft(threadId, "")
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
            notifier.showMessageNotification(
                botId,
                botName,
                threadId,
                reply.text.orEmpty(),
                hideLockScreenContent = _state.value.notificationPrefs.hideLockScreenContent
            )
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


    /**
     * 回传 widget 卡交互：POST messages 携带 widgetAction（官方协议 bot-messages.ts:241,318；
     * MyMaus widget_card.dart:352-360 同款）。成功后本地把该 widget 折叠为一行（rev 不变），
     * 服务端的 settled patch 随后经 SSE message.patch 对账。
     */
    suspend fun respondWidgetPress(
        botId: String,
        threadId: String,
        messageId: String,
        ref: String,
        values: JsonObject? = null,
        rev: Int = 0
    ): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (!conn.isDemo) {
            val isGroup = _state.value.groups.any { it.id == botId || it.threadId == threadId }
            api.respondWidgetPress(
                conn = conn,
                botId = botId,
                threadId = threadId,
                messageId = messageId,
                ref = ref,
                values = values,
                rev = rev,
                isGroup = isGroup
            ).getOrElse {
                return Result.failure(it)
            }
        }
        _state.update { current ->
            val list = current.messagesByThread[threadId].orEmpty().map { m ->
                if (m.id == messageId && m.widget != null) {
                    val obj = m.widget as? JsonObject ?: return@map m
                    m.copy(widget = JsonObject(obj.toMutableMap().apply {
                        put("settled", buildJsonObject {
                            put("ref", ref)
                        })
                    }))
                } else m
            }
            current.copy(messagesByThread = current.messagesByThread.toMutableMap().apply { put(threadId, list) })
        }
        return Result.success(Unit)
    }

    suspend fun interruptBot(botId: String, threadId: String): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        val result = if (conn.isDemo) {
            setBotBusyLocal(botId, false)
            Result.success(Unit)
        } else {
            api.interrupt(conn, botId, threadId)
        }
        if (result.isSuccess) {
            // 打断成功（S1）：终止事件可能不再到达，兜底清流式缓冲。
            _streamingByThread.update { clearStreamingReply(it, threadId) }
            forgetStreamingThread(threadId)
        }
        return result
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
        var updatedBotFromServer: WireBot? = null
        if (!conn.isDemo) {
            updatedBotFromServer = api.setModel(conn, botId, threadId, selection).getOrElse { return Result.failure(it) }
        }
        val newSelection = ModelSelection(
            instanceId = selection.instanceId,
            model = selection.model,
            label = selection.label,
            provider = selection.provider
        )
        _state.update { current ->
            current.copy(
                bots = current.bots.map { bot ->
                    if (bot.id != botId) bot
                    else if (updatedBotFromServer != null) updatedBotFromServer
                    else {
                        bot.copy(
                            modelSelection = newSelection,
                            tasks = bot.tasks?.map { task ->
                                if (task.threadId == threadId) task.copy(modelSelection = newSelection) else task
                            }
                        )
                    }
                }
            )
        }
        return Result.success(Unit)
    }

    suspend fun uploadImage(mime: String, bytes: ByteArray, fileName: String): Result<WireAttachment> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (conn.isDemo) {
            val att = WireAttachment(kind = "image", path = "demo/$fileName", mime = mime, name = fileName)
            withContext(Dispatchers.IO) { cacheLocalImageBytes(att.path.orEmpty(), bytes) }
            return Result.success(att)
        }
        val res = api.uploadImage(conn, mime, bytes, fileName)
        res.getOrNull()?.path?.takeIf { it.isNotBlank() }?.let { uploadedPath ->
            withContext(Dispatchers.IO) { cacheLocalImageBytes(uploadedPath, bytes) }
        }
        return res
    }

    private fun imageCacheKey(connId: String?, pathOrUrl: String, threadId: String? = null, messageId: String? = null): String {
        val norm = pathOrUrl.trim().replace('\\', '/')
        val keyBody = when {
            norm.isBlank() -> "msg:${threadId.orEmpty()}:${messageId.orEmpty()}"
            norm.startsWith("content://", true) ||
                norm.startsWith("file://", true) ||
                norm.startsWith("http://", true) ||
                norm.startsWith("https://", true) ||
                norm.startsWith("/api/threads/", true) -> norm
            else -> {
                val baseName = norm.substringAfterLast('/')
                if (baseName.isNotBlank()) "att:$baseName" else norm
            }
        }
        return "${connId.orEmpty()}|$keyBody"
    }

    private fun diskCacheFile(cacheKey: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(cacheKey.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return File(imageCacheDir, "$hex.bin")
    }

    private fun decodeScaledBitmap(bytes: ByteArray, maxEdgePx: Int = 2048): Bitmap? {
        if (bytes.isEmpty()) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    val longest = maxOf(w, h)
                    if (longest > maxEdgePx && w > 0 && h > 0) {
                        val ratio = maxEdgePx.toFloat() / longest.toFloat()
                        decoder.setTargetSize(
                            (w * ratio).toInt().coerceAtLeast(1),
                            (h * ratio).toInt().coerceAtLeast(1)
                        )
                    }
                }
            }.getOrNull()?.let { return it }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxEdgePx || bounds.outHeight / sample > maxEdgePx) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    fun getCachedImageBitmap(pathOrUrl: String, threadId: String? = null, messageId: String? = null): Bitmap? {
        if (pathOrUrl.isBlank() && messageId.isNullOrBlank()) return null
        val key = imageCacheKey(_state.value.activeConnection?.id, pathOrUrl, threadId, messageId)
        return imageMemoryCache.get(key)
    }

    fun cacheLocalImageBytes(pathOrUrl: String, bytes: ByteArray) {
        if (pathOrUrl.isBlank() || bytes.isEmpty()) return
        val key = imageCacheKey(_state.value.activeConnection?.id, pathOrUrl)
        runCatching {
            val file = diskCacheFile(key)
            file.writeBytes(bytes)
        }
        decodeScaledBitmap(bytes)?.let { bmp ->
            imageMemoryCache.put(key, bmp)
        }
    }

    suspend fun loadAttachmentBitmap(
        attachmentPath: String,
        threadId: String? = null,
        messageId: String? = null
    ): Result<Bitmap> = withContext(Dispatchers.IO) {
        val conn = _state.value.activeConnection
        val key = imageCacheKey(conn?.id, attachmentPath, threadId, messageId)
        imageMemoryCache.get(key)?.let { return@withContext Result.success(it) }

        val diskFile = diskCacheFile(key)
        if (diskFile.isFile && diskFile.length() > 0L) {
            runCatching { diskFile.readBytes() }.getOrNull()?.let { cachedBytes ->
                decodeScaledBitmap(cachedBytes)?.let { bmp ->
                    imageMemoryCache.put(key, bmp)
                    return@withContext Result.success(bmp)
                }
            }
        }

        if (attachmentPath.startsWith("content://", ignoreCase = true) ||
            attachmentPath.startsWith("file://", ignoreCase = true)
        ) {
            val localBytes = runCatching {
                context.contentResolver.openInputStream(Uri.parse(attachmentPath))?.use { it.readBytes() }
            }.getOrNull()
            if (localBytes != null && localBytes.isNotEmpty()) {
                val bmp = decodeScaledBitmap(localBytes)
                if (bmp != null) {
                    runCatching { diskFile.writeBytes(localBytes) }
                    imageMemoryCache.put(key, bmp)
                    return@withContext Result.success(bmp)
                }
            }
            return@withContext Result.failure(IllegalStateException("无法读取本地图片"))
        }

        if (conn == null) {
            return@withContext Result.failure(IllegalStateException("未连接电脑端"))
        }
        if (conn.isDemo) {
            return@withContext Result.failure(IllegalStateException("Demo 占位图片"))
        }

        val fetched = api.fetchAttachmentImageBytes(conn, attachmentPath, threadId, messageId)
        fetched.fold(
            onSuccess = { bytes ->
                val bmp = decodeScaledBitmap(bytes)
                    ?: return@withContext Result.failure(IllegalStateException("图片格式无法解码"))
                runCatching { diskFile.writeBytes(bytes) }
                imageMemoryCache.put(key, bmp)
                Result.success(bmp)
            },
            onFailure = { Result.failure(it) }
        )
    }

    suspend fun uploadFile(mime: String, bytes: ByteArray, fileName: String): Result<WireAttachment> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (conn.isDemo) {
            return Result.success(WireAttachment(kind = "file", path = "demo/$fileName", mime = mime, name = fileName))
        }
        return api.uploadFile(conn, mime, bytes, fileName)
    }

    suspend fun uploadMediaFile(mime: String, file: File, fileName: String): Result<WireAttachment> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (conn.isDemo) {
            return Result.success(WireAttachment(kind = "file", path = "demo/$fileName", mime = mime, name = fileName))
        }
        return api.uploadFileFromFile(conn, mime, file, fileName)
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

    fun setLandscapeEnabled(enabled: Boolean) {
        store.setLandscapeEnabled(enabled)
        _state.update { it.copy(landscapeEnabled = enabled) }
    }

    fun setChatFontScale(scale: ChatFontScale) {
        store.setChatFontScale(scale)
        _state.update { it.copy(chatFontScale = scale) }
    }

    fun updateNotificationPrefs(transform: (NotificationPreferences) -> NotificationPreferences) {
        val next = transform(_state.value.notificationPrefs)
        store.saveNotificationPrefs(next)
        _state.update { it.copy(notificationPrefs = next) }
    }

    suspend fun forceReconnect(): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (!conn.isDemo && _state.value.keepAliveEnabled) {
            MausKeepAliveService.startIfNeeded(context)
        }
        return refreshFromServer(showIndicator = true)
    }

    suspend fun computeAppCacheBytes(): Long = withContext(Dispatchers.IO) {
        directoryBytes(context.cacheDir) + (context.externalCacheDir?.let { directoryBytes(it) } ?: 0L)
    }

    suspend fun clearAppCache(): Long = withContext(Dispatchers.IO) {
        imageMemoryCache.evictAll()
        val before = computeAppCacheBytes()
        runCatching { context.cacheDir.listFiles()?.forEach { it.deleteRecursively() } }
        runCatching { context.externalCacheDir?.listFiles()?.forEach { it.deleteRecursively() } }
        val after = computeAppCacheBytes()
        (before - after).coerceAtLeast(0L)
    }

    private fun directoryBytes(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var sum = 0L
        dir.walkTopDown().forEach { if (it.isFile) sum += it.length() }
        return sum
    }

    suspend fun searchAllMessages(query: String, threadId: String? = null): List<SearchHit> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val st = _state.value
        val conn = st.activeConnection
        if (conn != null && !conn.isDemo) {
            val remote = api.searchMessages(conn, q, limit = 50, threadId = threadId).getOrNull()
            if (!remote.isNullOrEmpty()) return remote
        }
        // Local full-text search (Demo mode or offline fallback)
        val hits = mutableListOf<SearchHit>()
        val targetThreads: List<Pair<String, List<WireMessage>>> = if (!threadId.isNullOrBlank()) {
            st.messagesByThread[threadId]?.let { listOf(threadId to it) } ?: emptyList()
        } else {
            st.messagesByThread.entries.map { it.key to it.value }
        }
        targetThreads.forEach { (tId, list) ->
            val bot = st.bots.firstOrNull { b -> b.effectiveThreadId() == tId || b.tasks.orEmpty().any { it.threadId == tId } }
            val group = if (bot == null) st.groups.firstOrNull { it.threadId == tId } else null
            val convName = bot?.name ?: group?.name ?: "对话"
            val taskTitle = bot?.tasks?.firstOrNull { it.threadId == tId }?.title
            list.asReversed().forEach { msg ->
                if (msg.isReceiptMessage() || msg.kind.equals("screen", true)) return@forEach
                val body = stripMarkdownForPreview(msg.fallbackDisplayText().ifBlank { msg.card?.title.orEmpty() })
                val idx = body.indexOf(q, ignoreCase = true)
                if (idx >= 0) {
                    val start = (idx - 22).coerceAtLeast(0)
                    val end = (idx + q.length + 48).coerceAtMost(body.length)
                    val snippet = (if (start > 0) "..." else "") + body.substring(start, end) + (if (end < body.length) "..." else "")
                    val matchOffset = if (start > 0) idx - start + 3 else idx
                    hits.add(
                        SearchHit(
                            threadId = tId,
                            messageId = msg.id,
                            at = msg.at ?: 0L,
                            role = msg.role,
                            kind = msg.kind,
                            snippet = snippet,
                            matchStart = matchOffset,
                            matchLength = q.length,
                            botId = bot?.id,
                            groupId = group?.id,
                            name = convName,
                            task = taskTitle
                        )
                    )
                }
            }
        }
        return hits.sortedByDescending { it.at }.take(60)
    }

    suspend fun refreshRoutines(): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (conn.isDemo) return Result.success(Unit)
        _state.update { it.copy(isLoadingRoutines = true) }
        return try {
            val res = api.fetchRoutines(conn)
            res.onSuccess { resp ->
                _state.update { current ->
                    current.copy(
                        routines = resp.routines.orEmpty(),
                        routineRuns = mergeRoutineRuns(resp.runs, resp.history, emptyList()),
                        isLoadingRoutines = false
                    )
                }
            }
            res.map { }
        } finally {
            _state.update { it.copy(isLoadingRoutines = false) }
        }
    }

    suspend fun toggleRoutineEnabled(routineId: String, enabled: Boolean): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (conn.isDemo) {
            _state.update { current ->
                current.copy(routines = current.routines.map { if (it.id == routineId) it.copy(enabled = enabled) else it })
            }
            return Result.success(Unit)
        }
        val payload = buildJsonObject { put("enabled", enabled) }
        val res = api.patchRoutine(conn, routineId, payload)
        res.onSuccess { updated ->
            _state.update { current ->
                current.copy(routines = current.routines.map { if (it.id == routineId) (updated ?: it.copy(enabled = enabled)) else it })
            }
        }
        return res.map { }
    }

    suspend fun saveRoutine(
        existingId: String?,
        name: String,
        prompt: String,
        botId: String,
        enabled: Boolean,
        schedule: WireRoutineSchedule
    ): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (conn.isDemo) {
            val item = WireRoutine(
                id = existingId ?: "demo_routine_${System.currentTimeMillis()}",
                name = name,
                prompt = prompt,
                botId = botId,
                enabled = enabled,
                schedule = schedule,
                updatedAt = System.currentTimeMillis()
            )
            _state.update { current ->
                val list = if (existingId == null) {
                    listOf(item) + current.routines
                } else {
                    current.routines.map { if (it.id == existingId) item else it }
                }
                current.copy(routines = list)
            }
            return Result.success(Unit)
        }
        val scheduleObj = buildJsonObject {
            put("type", schedule.type)
            when (schedule.type.lowercase()) {
                "daily" -> {
                    put("time", schedule.time?.ifBlank { "09:00" } ?: "09:00")
                    val days = schedule.weekdays?.takeIf { it.isNotEmpty() } ?: listOf(0, 1, 2, 3, 4, 5, 6)
                    put("weekdays", JsonArray(days.map { kotlinx.serialization.json.JsonPrimitive(it) }))
                }
                "interval" -> {
                    put("everyMinutes", (schedule.everyMinutes ?: 60).coerceAtLeast(5))
                    put("anchorAt", schedule.anchorAt ?: System.currentTimeMillis())
                }
                "cron" -> {
                    put("cron", schedule.cron?.ifBlank { "0 9 * * *" } ?: "0 9 * * *")
                }
            }
        }
        val payload = buildJsonObject {
            put("name", name)
            put("prompt", prompt)
            put("botId", botId)
            if (existingId == null) put("target", "bot")
            put("enabled", enabled)
            put("schedule", scheduleObj)
        }
        val res = if (existingId == null) api.createRoutine(conn, payload) else api.patchRoutine(conn, existingId, payload)
        res.onSuccess { saved ->
            if (saved != null) {
                _state.update { current ->
                    val exists = current.routines.any { it.id == saved.id }
                    val next = if (exists) current.routines.map { if (it.id == saved.id) saved else it } else listOf(saved) + current.routines
                    current.copy(routines = next)
                }
            } else {
                refreshRoutines()
            }
        }
        return res.map { }
    }

    suspend fun deleteRoutine(routineId: String): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (conn.isDemo) {
            _state.update { current ->
                current.copy(routines = current.routines.filterNot { it.id == routineId })
            }
            return Result.success(Unit)
        }
        val res = api.deleteRoutine(conn, routineId)
        res.onSuccess {
            _state.update { current ->
                current.copy(routines = current.routines.filterNot { it.id == routineId })
            }
        }
        return res
    }

    suspend fun runRoutineNow(routineId: String): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (conn.isDemo) {
            val routine = _state.value.routines.firstOrNull { it.id == routineId }
            val run = WireRoutineRun(
                id = "demo_run_${System.currentTimeMillis()}",
                routineId = routineId,
                routineName = routine?.name ?: "定时任务",
                botId = routine?.botId.orEmpty(),
                scheduledFor = System.currentTimeMillis(),
                status = "running",
                manual = true,
                startedAt = System.currentTimeMillis()
            )
            _state.update { it.copy(routineRuns = listOf(run) + it.routineRuns) }
            return Result.success(Unit)
        }
        val res = api.runRoutineNow(conn, routineId)
        res.onSuccess { run ->
            if (run != null) {
                _state.update { current ->
                    current.copy(routineRuns = mergeRoutineRuns(listOf(run), null, current.routineRuns))
                }
            }
        }
        return res.map { }
    }

    suspend fun cancelRoutineRun(runId: String): Result<Unit> {
        val conn = _state.value.activeConnection ?: return Result.failure(IllegalStateException("未连接"))
        if (conn.isDemo) {
            _state.update { current ->
                current.copy(
                    routineRuns = current.routineRuns.map {
                        if (it.id == runId) it.copy(status = "cancelled", finishedAt = System.currentTimeMillis()) else it
                    }
                )
            }
            return Result.success(Unit)
        }
        val res = api.cancelRoutineRun(conn, runId)
        res.onSuccess { run ->
            if (run != null) {
                _state.update { current ->
                    current.copy(routineRuns = mergeRoutineRuns(listOf(run), null, current.routineRuns))
                }
            }
        }
        return res.map { }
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
                    // M10：重连且会话未续（对照 MyMaus workspace.dart:595 needsRefresh 分支）——
                    // 全量刷新前先清各线程残留的半截流式气泡与过期 liveSteps，避免断线前的旧状态留存。
                    resetStreamingBuffers()
                    _state.update { it.copy(liveStepsByThread = emptyMap()) }
                    scope.launch { refreshFromServer() }
                }
            }
            "bot" -> {
                val bot = frame.bot ?: return
                _state.update { current ->
                    if (bot.hidden == true) {
                        current.copy(bots = current.bots.filterNot { it.id == bot.id })
                    } else {
                        val existing = current.bots.firstOrNull { it.id == bot.id }
                        val mergedBot = if (existing != null && frame.tasksPartial == true && bot.tasks != null) {
                            val byTid = bot.tasks.associateBy { it.threadId }
                            val mergedTasks = existing.tasks.orEmpty().map { byTid[it.threadId] ?: it } +
                                bot.tasks.filter { nt -> existing.tasks.orEmpty().none { it.threadId == nt.threadId } }
                            bot.copy(tasks = mergedTasks)
                        } else if (existing != null && bot.tasks == null) {
                            bot.copy(tasks = existing.tasks)
                        } else bot
                        val newList = if (existing != null) {
                            current.bots.map { if (it.id == bot.id) mergedBot else it }
                        } else {
                            listOf(mergedBot) + current.bots
                        }
                        current.copy(bots = newList)
                    }
                }
                // bot 帧会话不忙（S1/M11/M13）：终止事件丢失时兜底清流式缓冲。busy 帧不携带
                // threadId，按 bot 记账只清该 bot 自己最近在流式的线程（对照 MyMaus
                // workspace.dart:728 只清当前会话），不影响其它 bot 的在途气泡。
                if (bot.busy == false) {
                    val streamingTid = streamingThreadByBot.remove(bot.id)
                    if (streamingTid != null) {
                        _streamingByThread.update { clearStreamingReply(it, streamingTid) }
                    }
                }
            }
            "group" -> {
                val group = frame.group ?: return
                _state.update { current ->
                    val exists = current.groups.any { it.id == group.id }
                    val next = if (exists) current.groups.map { if (it.id == group.id) group else it } else current.groups + group
                    current.copy(groups = next)
                }
            }
            "group.deleted" -> {
                val gid = frame.groupId ?: return
                _state.update { current -> current.copy(groups = current.groups.filterNot { it.id == gid }) }
            }
            "routine" -> {
                val routine = frame.routine ?: return
                _state.update { current ->
                    val exists = current.routines.any { it.id == routine.id }
                    val next = if (exists) current.routines.map { if (it.id == routine.id) routine else it } else listOf(routine) + current.routines
                    current.copy(routines = next)
                }
            }
            "routine.deleted" -> {
                val rId = frame.routineId ?: return
                _state.update { current ->
                    current.copy(routines = current.routines.filterNot { it.id == rId })
                }
            }
            "routine.run" -> {
                val run = frame.run ?: return
                _state.update { current ->
                    current.copy(routineRuns = mergeRoutineRuns(listOf(run), null, current.routineRuns))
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
                // 流式对账：权威的全量 assistant 文本帧到达，替换（清掉）流式缓冲。
                if (isAuthoritativeAssistantText(msg)) {
                    _streamingByThread.update { clearStreamingReply(it, tId) }
                    forgetStreamingThread(tId)
                }
            }
            "runtime" -> {
                val ev = frame.event ?: return
                val tId = (ev["threadId"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
                    ?: frame.threadId?.takeIf { it.isNotBlank() }
                    ?: return
                // 流式输出：消费 assistant 文本增量帧（对照官方 live-reply.ts:186-197 与
                // MyMaus workspace.dart:768-779）。不加打字机动画，增量直接进缓冲。
                when ((ev["type"] as? JsonPrimitive)?.content) {
                    "content.delta" -> {
                        val streamKind = (ev["streamKind"] as? JsonPrimitive)?.content
                        val delta = (ev["delta"] as? JsonPrimitive)?.content
                        val deltaMsgId = (ev["messageId"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
                        _streamingByThread.update { current ->
                            val next = applyContentDelta(current[tId], streamKind, delta, deltaMsgId)
                            if (next != null) current + (tId to next) else current
                        }
                        if (streamKind == "assistant_text" && !delta.isNullOrEmpty()) {
                            ownerBotIdOfThread(_state.value.bots, _state.value.groups, tId)?.let { streamingThreadByBot[it] = tId }
                        }
                        return
                    }
                    "turn.completed", "turn.failed", "turn.aborted" -> {
                        // 回合终止：权威 message 帧已（或将）对账，清掉流式缓冲。
                        _streamingByThread.update { clearStreamingReply(it, tId) }
                        forgetStreamingThread(tId)
                    }
                }
                _state.update { current ->
                    val existing = current.liveStepsByThread[tId].orEmpty()
                    val nextSteps = applyRuntimeEventToSteps(existing, ev) ?: return@update current
                    val nextMap = if (nextSteps.isEmpty()) {
                        current.liveStepsByThread - tId
                    } else {
                        current.liveStepsByThread + (tId to nextSteps)
                    }
                    current.copy(liveStepsByThread = nextMap)
                }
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
        notifier.showApprovalNotification(item, hideLockScreenContent = _state.value.notificationPrefs.hideLockScreenContent)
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
        notifier.showApprovalNotification(item, hideLockScreenContent = _state.value.notificationPrefs.hideLockScreenContent)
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
                val matchesThread = b.effectiveThreadId() == threadId || b.tasks.orEmpty().any { it.threadId == threadId }
                if (matchesThread) {
                    val msgTime = msg.at ?: System.currentTimeMillis()
                    b.copy(
                        updatedAt = maxOf(b.updatedAt ?: 0L, msgTime),
                        tasks = b.tasks?.map { task ->
                            if (task.threadId == threadId) {
                                task.copy(updatedAt = maxOf(task.updatedAt ?: 0L, msgTime))
                            } else task
                        }
                    )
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
            val clearLiveSteps = msg.role == "bot" &&
                msg.kind == "text" &&
                !msg.isReceiptMessage() &&
                msg.turnTerminal == true
            current.copy(
                bots = botsUpdated,
                messagesByThread = map,
                liveStepsByThread = if (clearLiveSteps) current.liveStepsByThread - threadId else current.liveStepsByThread,
                pendingApprovals = pending
            )
        }
        val prefs = _state.value.notificationPrefs
        if (pendingToNotify != null && prefs.approvalAndQuestion) {
            notifier.showApprovalNotification(pendingToNotify!!, hideLockScreenContent = prefs.hideLockScreenContent)
        }
        if (msg.role == "bot" && msg.kind == "text" && !msg.isReceiptMessage() && msg.turnTerminal == true && !msg.text.isNullOrBlank()) {
            val st = _state.value
            val bot = st.bots.firstOrNull { b -> b.effectiveThreadId() == threadId || b.tasks.orEmpty().any { it.threadId == threadId } }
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

        val prefs = _state.value.notificationPrefs
        when (notif.kind) {
            "approval", "question" -> {
                if (!prefs.approvalAndQuestion) return
                val matching = _state.value.pendingApprovals.firstOrNull { it.threadId == notif.threadId }
                if (matching != null) {
                    val reqKey = "approval:${matching.requestId}"
                    if (!store.hasNotifiedKey(reqKey)) {
                        store.markNotifiedKey(reqKey)
                        notifier.showApprovalNotification(matching, hideLockScreenContent = prefs.hideLockScreenContent)
                    }
                } else {
                    notifier.showMessageNotification(
                        notif.botId,
                        notif.botName.ifBlank { "MausBot" },
                        notif.threadId,
                        stripMarkdownForPreview(notif.body.ifBlank { notif.title }),
                        hideLockScreenContent = prefs.hideLockScreenContent
                    )
                }
            }
            "done", "routine-failed", "turn-failed", "incident", "sign-in", "secret" -> {
                if (!prefs.taskResults) return
                notifier.showMessageNotification(
                    notif.botId,
                    notif.botName.ifBlank { "MausBot" },
                    notif.threadId,
                    stripMarkdownForPreview(
                        notif.pushLine?.takeIf { it.isNotBlank() }
                            ?: notif.body.ifBlank { notif.title }
                    ),
                    hideLockScreenContent = prefs.hideLockScreenContent
                )
            }
            "mention", "brief" -> {
                if (!prefs.regularReplies) return
                notifier.showMessageNotification(
                    notif.botId,
                    notif.botName.ifBlank { "MausBot" },
                    notif.threadId,
                    stripMarkdownForPreview(
                        notif.pushLine?.takeIf { it.isNotBlank() }
                            ?: notif.body.ifBlank { notif.title }
                    ),
                    hideLockScreenContent = prefs.hideLockScreenContent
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
        var nextMessages: Map<String, List<WireMessage>>? = null
        _state.update { current ->
            val list = current.messagesByThread[threadId].orEmpty().map {
                if (it.id == localId) it.copy(localPending = false, localFailed = true) else it
            }
            val map = current.messagesByThread.toMutableMap().apply { put(threadId, list) }
            nextMessages = map
            current.copy(messagesByThread = map)
        }
        nextMessages?.let { store.saveFailedMessages(it) }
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
        private fun JsonObject.str(key: String): String? =
            (this[key] as? JsonPrimitive)?.content
                ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }

        /** 流式缓冲清理（纯函数，供单元测试；S1）：重置点、打断成功、bot 帧不忙、权威帧、回合终止共用。 */
        fun clearStreamingReply(
            streaming: Map<String, StreamingReply>,
            threadId: String?
        ): Map<String, StreamingReply> =
            if (threadId.isNullOrBlank()) streaming else streaming - threadId

        /** 流式增量累积（纯函数，供单元测试）：只收 assistant_text，空增量忽略；messageId 变化时新开缓冲（S3）。 */
        fun applyContentDelta(
            current: StreamingReply?,
            streamKind: String?,
            delta: String?,
            deltaMessageId: String?
        ): StreamingReply? {
            if (streamKind != "assistant_text") return null
            if (delta.isNullOrEmpty()) return null
            // S3：messageId 变了说明这是另一条回答的增量，不能接在旧缓冲后面，新开缓冲。
            val startNewBuffer = deltaMessageId != null &&
                current?.messageId != null &&
                deltaMessageId != current.messageId
            return StreamingReply(
                messageId = deltaMessageId ?: current?.messageId,
                text = if (startNewBuffer) delta else current?.text.orEmpty() + delta
            )
        }

        /**
         * 流式线程归属（纯函数，供单元测试；M13/M14）：反查 threadId 属于哪个 bot；反查不到返回
         * null（不记账）。groups 一并参与反查（M14）：群聊线程在 MainActivity 侧合成 WireBot
         * （id = group.id），不在 state.bots 里，busy==false 帧按 group.id 记账清理，否则群聊
         * 的兜底清理路径失效。bot 优先于 group。
         */
        fun ownerBotIdOfThread(bots: List<WireBot>, groups: List<WireGroup>, threadId: String): String? =
            bots.firstOrNull { bot ->
                bot.id == threadId ||
                    bot.threadId == threadId ||
                    bot.mainThreadId == threadId ||
                    bot.tasks.orEmpty().any { it.threadId == threadId }
            }?.id
                ?: groups.firstOrNull { group -> group.id == threadId || group.threadId == threadId }?.id

        /**
         * 流式对账（纯函数，供单元测试；S2）：对照 MyMaus workspace.dart:748，role 必须是 bot；
         * kind 缺省按 text 处理（WireMessage.kind 非空默认 "text"，且 MausJson explicitNulls=false
         * 会把 JSON 里的 kind:null 解码成默认值，因此这里只需判 kind == "text"）。
         */
        fun isAuthoritativeAssistantText(msg: WireMessage): Boolean =
            msg.role == "bot" &&
                msg.kind == "text" &&
                !msg.text.isNullOrBlank() &&
                !msg.localPending

        fun applyRuntimeEventToSteps(
            existing: List<TimelineStep>,
            event: JsonObject,
            nowMs: Long = System.currentTimeMillis()
        ): List<TimelineStep>? {
            val type = event.str("type") ?: return null
            val itemId = event.str("itemId").orEmpty()
            val itemType = event.str("itemType")

            fun upsertRunningStep(title: String, detail: String): List<TimelineStep> {
                val cleanDetail = if (detail == title) "" else detail
                val targetIdx = when {
                    itemId.isNotBlank() -> existing.indexOfFirst { it.id == itemId }
                    else -> existing.indexOfLast { it.status == TimelineStepStatus.RUNNING }
                }
                return if (targetIdx >= 0) {
                    val prev = existing[targetIdx]
                    existing.toMutableList().apply {
                        set(
                            targetIdx,
                            prev.copy(
                                title = title.ifBlank { prev.title },
                                detail = cleanDetail.ifBlank { prev.detail },
                                status = TimelineStepStatus.RUNNING,
                                at = nowMs
                            )
                        )
                    }
                } else {
                    val stepId = itemId.ifBlank { "step_${existing.size}_$nowMs" }
                    existing + TimelineStep(
                        id = stepId,
                        title = title,
                        detail = cleanDetail,
                        status = TimelineStepStatus.RUNNING,
                        at = nowMs
                    )
                }
            }

            return when (type) {
                "turn.started" -> emptyList()
                "item.started", "item.updated" -> {
                    if (itemType != "tool") return null
                    val stepObj = event["step"] as? JsonObject
                    val title = stepObj?.str("target")
                        ?: event.str("title")
                        ?: event.str("summary")
                        ?: "执行步骤"
                    val detail = stepObj?.str("detail")
                        ?: event.str("summary")
                        ?: ""
                    upsertRunningStep(stripMarkdownForPreview(title), stripMarkdownForPreview(detail))
                }
                "turn.progress" -> {
                    val activityLabel = when (event.str("activity")?.lowercase()) {
                        "write" -> "写入文件"
                        "edit" -> "编辑文件"
                        "command" -> "运行命令"
                        "web" -> "搜索网络"
                        "read" -> "读取文件"
                        "fetch" -> "获取网页"
                        "search" -> "检索内容"
                        else -> "处理任务"
                    }
                    val title = event.str("target")
                        ?: event.str("file")
                        ?: event.str("tool")
                        ?: activityLabel
                    val detail = event.str("detail").orEmpty()
                    upsertRunningStep(stripMarkdownForPreview(title), stripMarkdownForPreview(detail))
                }
                "item.completed" -> {
                    if (itemType != "tool") return null
                    val ok = (event["ok"] as? JsonPrimitive)?.content != "false"
                    val nextStatus = if (ok) TimelineStepStatus.DONE else TimelineStepStatus.FAILED
                    val idx = when {
                        itemId.isNotBlank() -> existing.indexOfFirst { it.id == itemId }
                        else -> existing.indexOfLast { it.status == TimelineStepStatus.RUNNING }
                    }
                    if (idx < 0) return null
                    existing.toMutableList().apply {
                        set(idx, existing[idx].copy(status = nextStatus, at = nowMs))
                    }
                }
                "turn.completed" -> {
                    if (existing.isEmpty()) return null
                    val ok = (event["ok"] as? JsonPrimitive)?.content != "false"
                    val settled = if (ok) TimelineStepStatus.DONE else TimelineStepStatus.FAILED
                    existing.map { step ->
                        if (step.status == TimelineStepStatus.RUNNING || step.status == TimelineStepStatus.PENDING) {
                            step.copy(status = settled)
                        } else {
                            step
                        }
                    }
                }
                else -> null
            }
        }

        private fun isServerCursorableMessage(msg: WireMessage): Boolean =
            !msg.localPending && msg.id.isNotBlank() && !msg.id.startsWith("local_")

        private fun firstServerMessageId(messages: List<WireMessage>): String? =
            messages.firstOrNull { isServerCursorableMessage(it) }?.id

        fun mergeRoutineRuns(
            primary: List<WireRoutineRun>?,
            history: List<WireRoutineRun>?,
            existing: List<WireRoutineRun>
        ): List<WireRoutineRun> {
            val map = LinkedHashMap<String, WireRoutineRun>()
            existing.forEach { if (it.id.isNotBlank()) map[it.id] = it }
            history.orEmpty().forEach { if (it.id.isNotBlank()) map[it.id] = it }
            primary.orEmpty().forEach { if (it.id.isNotBlank()) map[it.id] = it }
            return map.values.sortedByDescending { it.startedAt ?: it.scheduledFor }
        }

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
            var normalizedIncoming = incoming.copy(localPending = false, localFailed = false)
            return if (matchIdx >= 0) {
                val old = existing[matchIdx]
                // 对照 MyMaus workspace.dart 的 {...old, ...row} 合并：patch 帧可能不带 widget/card，
                // 直接整条替换会把富媒体卡片从聊天里冲掉——新值缺失时保留旧值。
                if (normalizedIncoming.widget == null && old.widget != null) {
                    normalizedIncoming = normalizedIncoming.copy(widget = old.widget)
                }
                if (normalizedIncoming.card == null && old.card != null) {
                    normalizedIncoming = normalizedIncoming.copy(card = old.card)
                }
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
            // Preserve failed messages (regardless of age) and recent optimistic localPending messages
            val preservedLocals = existing.filter { old ->
                old.localFailed || (old.localPending && (nowMs - (old.at ?: nowMs)) <= 60_000L)
            }
            var result: List<WireMessage> = base.sortedBy { it.at ?: 0L }
            preservedLocals.forEach { localMsg ->
                val alreadyOnServer = result.any { srv ->
                    (localMsg.id.isNotBlank() && srv.id == localMsg.id) ||
                        (!localMsg.sendId.isNullOrBlank() && srv.sendId == localMsg.sendId) ||
                        (!localMsg.clientId.isNullOrBlank() && srv.clientId == localMsg.clientId) ||
                        (
                            srv.role == "user" &&
                                srv.text.orEmpty().trim() == localMsg.text.orEmpty().trim() &&
                                kotlin.math.abs((srv.at ?: 0L) - (localMsg.at ?: 0L)) <= 15_000L
                            )
                }
                if (!alreadyOnServer) {
                    result = (result + localMsg).sortedBy { it.at ?: 0L }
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
            val botByThread = HashMap<String, WireBot>()
            bots.forEach { b ->
                botByThread[b.effectiveThreadId()] = b
                b.mainThreadId?.takeIf { it.isNotBlank() }?.let { botByThread[it] = b }
                b.tasks?.forEach { t ->
                    if (t.threadId.isNotBlank()) botByThread[t.threadId] = b
                }
            }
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
