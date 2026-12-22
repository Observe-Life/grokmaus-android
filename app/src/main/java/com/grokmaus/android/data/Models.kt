package com.grokmaus.android.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

val MausJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    explicitNulls = false
}

val OFFICIAL_REACTIONS: List<String> = listOf("👍", "👎", "❤️", "😂", "🎉", "👀")

@Serializable
data class ServerConnection(
    val id: String,
    val name: String,
    val baseUrl: String,
    val token: String,
    val deviceId: String? = null,
    val lastEventId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val isDemo: Boolean = false
)

@Serializable
data class ModelSelection(
    val instanceId: String? = null,
    val model: String? = null,
    val label: String? = null,
    val provider: String? = null
)

@Serializable
data class ModelOption(
    val instanceId: String = "",
    val model: String = "",
    val label: String = "",
    val provider: String = "",
    val groupLabel: String = "",
    val available: Boolean = true,
    val isDefault: Boolean = false
) {
    fun effectiveCategory(): String {
        return groupLabel.takeIf { it.isNotBlank() }
            ?: provider.takeIf { it.isNotBlank() }
            ?: instanceId.takeIf { it.isNotBlank() }
            ?: "其他引擎"
    }
}

/**
 * Pins the currently selected model to the top (synthesizing a fallback entry if absent from [models])
 * and returns it alongside the remaining deduplicated options.
 */
fun orderModelsWithSelectedFirst(
    models: List<ModelOption>,
    selected: ModelSelection?
): Pair<ModelOption?, List<ModelOption>> {
    val selModel = selected?.model?.takeIf { it.isNotBlank() } ?: return null to models
    val selInst = selected.instanceId?.takeIf { it.isNotBlank() }
    val matchIdx = models.indexOfFirst { opt ->
        opt.model == selModel && (selInst == null || opt.instanceId.isBlank() || opt.instanceId == selInst)
    }
    if (matchIdx >= 0) {
        val matched = models[matchIdx]
        val remaining = models.filterIndexed { index, _ -> index != matchIdx }
        return matched to remaining
    }
    val fallback = ModelOption(
        instanceId = selInst.orEmpty(),
        model = selModel,
        label = selected.label?.takeIf { it.isNotBlank() } ?: selModel,
        provider = selected.provider.orEmpty(),
        groupLabel = selected.provider?.takeIf { it.isNotBlank() } ?: selInst.orEmpty(),
        available = true
    )
    return fallback to models
}

@Serializable
data class VoiceOption(
    val id: String = "",
    val label: String = "",
    val description: String? = null
)

@Serializable
data class WireTask(
    val threadId: String = "",
    val title: String? = null,
    val createdAt: Long? = null,
    val updatedAt: Long? = null,
    val lastThreadOrderAt: Long? = null,
    val archivedAt: Long? = null,
    val unread: Boolean? = null,
    val busy: Boolean? = null,
    val waitingForTeammates: Boolean? = null,
    val pinned: Boolean? = null,
    val routineRunId: String? = null,
    val botApi: Boolean? = null,
    val outside: Boolean? = null,
    val sharedChat: Boolean? = null,
    val activity: JsonElement? = null,
    val modelSelection: ModelSelection? = null
) {
    fun displayTitle(fallback: String = "对话"): String {
        val t = title?.trim().orEmpty()
        return if (t.isNotEmpty()) t else fallback
    }

    fun sourceTag(): String? {
        return when {
            !routineRunId.isNullOrBlank() -> "定时任务"
            botApi == true || outside == true -> "外部/API"
            archivedAt != null -> "已归档"
            sharedChat == true -> "主对话"
            else -> null
        }
    }

    fun sortTimestamp(): Long = lastThreadOrderAt ?: updatedAt ?: createdAt ?: 0L
}

@Serializable
data class WireBot(
    val id: String = "",
    val name: String = "",
    val title: String? = null,
    val description: String? = null,
    val color: String? = null,
    val mascotBody: String? = null,
    val mascotExpression: String? = null,
    val mascotFaceColor: String? = null,
    val mascotBodyColor: String? = null,
    val avatarUrl: String? = null,
    val avatar: String? = null,
    val icon: String? = null,
    val emoji: String? = null,
    val avatarCrop: String? = null,
    val mascot: JsonObject? = null,
    val threadId: String? = null,
    val mainThreadId: String? = null,
    val pinned: Boolean? = null,
    val chiefOfStaff: Boolean? = null,
    val hidden: Boolean? = null,
    val unread: Boolean? = null,
    val busy: Boolean? = null,
    val activity: JsonElement? = null,
    val notifications: Boolean? = null,
    val voice: String? = null,
    val speakReplies: Boolean? = null,
    val approvalMode: String? = null,
    val autoApprove: Boolean? = null,
    val soul: String? = null,
    val modelSelection: ModelSelection? = null,
    val updatedAt: Long? = null,
    val createdAt: Long? = null,
    val tasks: List<WireTask>? = null,
    val messages: List<WireMessage>? = null,
    val hasMore: Boolean? = null,
    val activeLeafId: String? = null
) {
    fun effectiveThreadId(): String =
        threadId?.takeIf { it.isNotBlank() }
            ?: mainThreadId?.takeIf { it.isNotBlank() }
            ?: tasks?.firstOrNull()?.threadId
            ?: id

    /** Returns every known session thread for this bot (main + sub-sessions), pinned/active ordered. */
    fun allTasksSorted(): List<WireTask> {
        val raw = tasks.orEmpty()
        val activeTid = effectiveThreadId()
        val seen = HashSet<String>()
        val list = mutableListOf<WireTask>()
        raw.forEach { t ->
            if (t.threadId.isNotBlank() && seen.add(t.threadId)) {
                list.add(t)
            }
        }
        val mainTid = mainThreadId?.takeIf { it.isNotBlank() }
        if (mainTid != null && seen.add(mainTid)) {
            list.add(WireTask(threadId = mainTid, title = "主对话", createdAt = createdAt, updatedAt = updatedAt))
        }
        if (activeTid.isNotBlank() && seen.add(activeTid)) {
            list.add(WireTask(threadId = activeTid, title = "主对话", createdAt = createdAt, updatedAt = updatedAt))
        }
        return list.sortedWith(
            compareByDescending<WireTask> { it.pinned == true }
                .thenByDescending { it.threadId == activeTid }
                .thenByDescending { it.sortTimestamp() }
        )
    }

    fun effectiveAvatarUrl(): String? =
        avatarUrl?.takeIf { it.isNotBlank() }
            ?: avatar?.takeIf { it.isNotBlank() }

    fun effectiveMascotBody(): String? =
        mascotBody?.takeIf { it.isNotBlank() }
            ?: mascotStr("body", "shape", "mascotBody")

    fun effectiveMascotColor(): String? =
        mascotBodyColor?.takeIf { it.isNotBlank() }
            ?: color?.takeIf { it.isNotBlank() }
            ?: mascotStr("bodyColor", "color")

    fun effectiveMascotFaceColor(): String? =
        mascotFaceColor?.takeIf { it.isNotBlank() }
            ?: mascotStr("faceColor", "eyeColor")

    fun effectiveMascotExpression(): String? =
        mascotExpression?.takeIf { it.isNotBlank() }
            ?: mascotStr("expression", "face", "mood")

    private fun mascotStr(vararg keys: String): String? {
        val obj = mascot ?: return null
        for (k in keys) {
            val prim = obj[k] as? JsonPrimitive ?: continue
            val content = prim.content
            if (content.isNotBlank() && !content.equals("null", ignoreCase = true)) {
                return content
            }
        }
        return null
    }

    fun isRunning(): Boolean = busy == true

    fun latestTimestamp(): Long =
        updatedAt
            ?: tasks?.maxOfOrNull { it.updatedAt ?: it.createdAt ?: 0L }
            ?: createdAt
            ?: 0L
}

@Serializable
data class MessageFrom(
    val botId: String? = null,
    val name: String? = null,
    val color: String? = null
)

@Serializable
data class WireAttachment(
    val kind: String? = null,
    val path: String? = null,
    val mime: String? = null,
    val name: String? = null,
    val source: String? = null,
    val durationMs: Long? = null
)

@Serializable
data class WireTool(
    val name: String? = null,
    val label: String? = null,
    val status: String? = null,
    val state: String? = null,
    val detail: String? = null,
    val partial: Boolean? = null,
    val ok: Boolean? = null,
    val summary: String? = null
)

@Serializable
data class AskQuestionOption(
    val label: String = "",
    val description: String? = null
)

@Serializable
data class AskQuestionItem(
    val question: String = "",
    val header: String? = null,
    val options: List<AskQuestionOption>? = null,
    val multiple: Boolean? = null,
    val multiSelect: Boolean? = null,
    val custom: Boolean? = null
)

@Serializable
data class QuestionRequestCardData(
    val questions: List<AskQuestionItem>? = null
)

@Serializable
data class OptionCardData(
    val title: String? = null,
    val subtitle: String? = null,
    val options: List<String>? = null,
    val requestType: String? = null,
    val requestId: String? = null,
    val tool: String? = null,
    val held: String? = null,
    val answered: String? = null,
    val answeredText: String? = null,
    val dismissed: Boolean? = null,
    val expired: Boolean? = null,
    val stopped: Boolean? = null,
    val allowKey: String? = null,
    val allowSession: Boolean? = null,
    val fixedOptions: Boolean? = null,
    val questionRequest: QuestionRequestCardData? = null
) {
    fun isPending(): Boolean {
        return answered.isNullOrBlank() &&
            answeredText.isNullOrBlank() &&
            dismissed != true &&
            expired != true &&
            stopped != true &&
            !requestId.isNullOrBlank()
    }

    fun isQuestion(): Boolean = requestType == "question" || questionRequest != null

    fun canAlwaysAllow(): Boolean = !isQuestion() && (!allowKey.isNullOrBlank() || allowSession == true)
}

@Serializable
data class WireMessage(
    val id: String = "",
    val role: String = "bot",
    val kind: String = "text",
    val text: String? = null,
    val at: Long? = null,
    val card: OptionCardData? = null,
    val attachments: List<WireAttachment>? = null,
    val tool: WireTool? = null,
    val turnTerminal: Boolean? = null,
    val turnSucceeded: Boolean? = null,
    val turnId: String? = null,
    val stoppedBy: JsonElement? = null,
    val widget: JsonElement? = null,
    val requestPending: Boolean? = null,
    val sendId: String? = null,
    val clientId: String? = null,
    val from: MessageFrom? = null,
    val reaction: String? = null,
    val reactions: List<MessageReaction>? = null,
    val inbox: JsonElement? = null,
    val automation: JsonElement? = null,
    val comm: JsonElement? = null,
    // Local optimistic UI state
    val localPending: Boolean = false,
    val localFailed: Boolean = false
) {
    /** Provides readable fallback text for external/inbox/automation/comm bridge rows whose `text` may be empty. */
    fun fallbackDisplayText(): String {
        val direct = text?.takeIf { it.isNotBlank() }
        if (direct != null) return direct
        (inbox as? JsonObject)?.let { obj ->
            val preview = listOf("summary", "title", "body", "note", "source")
                .mapNotNull { k -> (obj[k] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } }
                .firstOrNull()
            if (preview != null) return preview
        }
        (automation as? JsonObject)?.let { obj ->
            val name = (obj["routineName"] as? JsonPrimitive)?.content
                ?: (obj["name"] as? JsonPrimitive)?.content
                ?: "自动任务动态"
            return name
        }
        (comm as? JsonObject)?.let { obj ->
            val target = (obj["withName"] as? JsonPrimitive)?.content
                ?: (obj["targetName"] as? JsonPrimitive)?.content
                ?: (obj["botName"] as? JsonPrimitive)?.content
            if (!target.isNullOrBlank()) return "协作消息 · $target"
        }
        return ""
    }
    /**
     * Returns true when this row is an internal turn digest receipt (`kind == "digest"` or fallback
     * `[digest]` wrapper) that summarizes tool activity and duplicates the terminal reply text.
     */
    fun isDigestMessage(): Boolean {
        if (kind.equals("digest", ignoreCase = true)) return true
        return role == "bot" &&
            card == null &&
            text.orEmpty().trimStart().startsWith("[digest]", ignoreCase = true)
    }

    /** Matches upstream `isReceipt`: non-conversational receipts (digest/compaction/call/subagent). */
    fun isReceiptMessage(): Boolean {
        return isDigestMessage() ||
            kind.equals("compaction", ignoreCase = true) ||
            kind.equals("call", ignoreCase = true) ||
            kind.equals("subagent", ignoreCase = true)
    }

    /** True for legacy standalone reaction update rows without bubble content. */
    fun isReactionOnlyRow(): Boolean {
        return !reaction.isNullOrBlank() &&
            card == null &&
            text.isNullOrBlank() &&
            attachments.isNullOrEmpty()
    }

    /** Mirrors upstream chat transcript visibility: hides receipts and, when enabled, tool/digest logs. */
    fun isHiddenFromChat(hideToolLogs: Boolean): Boolean {
        if (kind.equals("screen", ignoreCase = true) ||
            kind.equals("compaction", ignoreCase = true) ||
            kind.equals("call", ignoreCase = true) ||
            kind.equals("subagent", ignoreCase = true)
        ) {
            return true
        }
        if (isReactionOnlyRow()) return true
        if (isDigestMessage() && hideToolLogs) return true
        if (hideToolLogs && kind.equals("activity", ignoreCase = true)) return true
        return false
    }

    /** Mirrors upstream `lastNonReceipt` for list previews: never previews receipts or screen frames. */
    fun isHiddenFromPreview(hideToolLogs: Boolean): Boolean {
        if (isReceiptMessage()) return true
        if (kind.equals("screen", ignoreCase = true)) return true
        if (isReactionOnlyRow()) return true
        if (hideToolLogs && kind.equals("activity", ignoreCase = true)) return true
        return false
    }
}

@Serializable
data class MessageReaction(
    val emoji: String = "",
    val by: String = "",
    val name: String? = null,
    val at: Long? = null
)

@Serializable
data class NotificationPayload(
    val id: String = "",
    val kind: String = "",
    val botId: String = "",
    val botName: String = "",
    val threadId: String = "",
    val title: String = "",
    val body: String = "",
    val avatarUrl: String? = null,
    val groupId: String? = null,
    val at: Long = 0L,
    val read: Boolean = false,
    val routine: Boolean? = null,
    val pushLine: String? = null
)

@Serializable
data class WireGroup(
    val id: String = "",
    val threadId: String = "",
    val name: String = "",
    val description: String? = null,
    val unread: Boolean? = null,
    val dm: Boolean? = null,
    val busyBotId: String? = null,
    val updatedAt: Long? = null,
    val createdAt: Long? = null,
    val memberIds: List<String>? = null,
    val messages: List<WireMessage>? = null,
    val hasMore: Boolean? = null
)

@Serializable
data class BotsResponse(
    val bots: List<WireBot>? = null,
    val groups: List<WireGroup>? = null,
    val messages: Map<String, List<WireMessage>>? = null,
    val cursor: String? = null
)

@Serializable
data class ThreadMessagesResponse(
    val messages: List<WireMessage>? = null,
    val hasMore: Boolean? = null,
    val activeLeafId: String? = null
)

@Serializable
data class PairDeviceInfo(
    val id: String? = null,
    val name: String? = null
)

@Serializable
data class PairResponse(
    val token: String? = null,
    val serverName: String? = null,
    val device: PairDeviceInfo? = null,
    val error: String? = null
)

@Serializable
data class InstancesResponse(
    val instances: List<InstanceEntry>? = null,
    val models: List<InstanceModelEntry>? = null
)

@Serializable
data class InstanceEntry(
    val id: String? = null,
    val name: String? = null,
    val provider: String? = null,
    val available: Boolean? = null,
    val models: List<InstanceModelEntry>? = null
)

@Serializable
data class InstanceModelEntry(
    val id: String? = null,
    val model: String? = null,
    val name: String? = null,
    val label: String? = null,
    val instanceId: String? = null,
    val provider: String? = null
)

@Serializable
data class SearchHit(
    val threadId: String = "",
    val messageId: String = "",
    val at: Long = 0L,
    val role: String = "bot",
    val kind: String = "text",
    val snippet: String = "",
    val matchStart: Int = 0,
    val matchLength: Int = 0,
    val from: String? = null,
    val botId: String? = null,
    val groupId: String? = null,
    val name: String = "",
    val task: String? = null,
    val onActivePath: Boolean = true
)

@Serializable
data class SearchResponse(
    val hits: List<SearchHit>? = null
)

@Serializable
data class WireRoutineSchedule(
    val type: String = "daily",
    val time: String? = null,
    val weekdays: List<Int>? = null,
    val everyMinutes: Int? = null,
    val anchorAt: Long? = null,
    val at: Long? = null,
    val cron: String? = null,
    val expression: String? = null,
    val timezone: String? = null
) {
    fun describeLabel(): String {
        return when (type.lowercase()) {
            "daily" -> {
                val t = time?.takeIf { it.isNotBlank() } ?: "09:00"
                val days = weekdays.orEmpty()
                when {
                    days.isEmpty() || days.size == 7 -> "每天 $t"
                    days.sorted() == listOf(1, 2, 3, 4, 5) -> "工作日 $t"
                    days.sorted() == listOf(0, 6) -> "周末 $t"
                    else -> "每周指定日 $t"
                }
            }
            "interval" -> "每 ${everyMinutes ?: 60} 分钟"
            "once" -> "单次执行"
            "cron" -> "Cron ${cron ?: expression ?: ""}".trim()
            else -> type
        }
    }
}

@Serializable
data class WireRoutineRun(
    val id: String = "",
    val routineId: String = "",
    val routineName: String = "",
    val prompt: String? = null,
    val target: String = "bot",
    val goalStatus: String? = null,
    val botId: String = "",
    val groupId: String? = null,
    val scheduledFor: Long = 0L,
    val status: String = "running",
    val manual: Boolean = false,
    val triggerSource: String? = null,
    val executionThreadId: String? = null,
    val resultsThreadId: String? = null,
    val threadId: String? = null,
    val startedAt: Long? = null,
    val finishedAt: Long? = null,
    val output: String? = null,
    val error: String? = null,
    val attention: String? = null
) {
    fun effectiveThreadId(): String? =
        executionThreadId?.takeIf { it.isNotBlank() }
            ?: threadId?.takeIf { it.isNotBlank() }
            ?: resultsThreadId?.takeIf { it.isNotBlank() }

    fun isActive(): Boolean = status.equals("running", true) || status.equals("queued", true) || status.equals("pending", true)
    fun isFailed(): Boolean = status.equals("failed", true) || status.equals("error", true) || goalStatus.equals("failed", true) || goalStatus.equals("blocked", true)
}

@Serializable
data class WireRoutine(
    val id: String = "",
    val name: String = "",
    val prompt: String = "",
    val target: String = "bot",
    val botId: String = "",
    val groupId: String? = null,
    val enabled: Boolean = true,
    val schedule: WireRoutineSchedule = WireRoutineSchedule(),
    val durationMinutes: Int? = null,
    val timeoutMinutes: Int? = null,
    val runOnStartup: Boolean? = null,
    val updatedAt: Long? = null,
    val createdAt: Long? = null
)

@Serializable
data class RoutinesResponse(
    val routines: List<WireRoutine>? = null,
    val runs: List<WireRoutineRun>? = null,
    val history: List<WireRoutineRun>? = null
)

@Serializable
data class ServerEventFrame(
    val kind: String? = null,
    val cursor: String? = null,
    val resumed: Boolean? = null,
    val bot: WireBot? = null,
    val tasksPartial: Boolean? = null,
    val botIds: List<String>? = null,
    val botId: String? = null,
    val threadId: String? = null,
    val message: WireMessage? = null,
    val notification: NotificationPayload? = null,
    val ids: List<String>? = null,
    val group: WireGroup? = null,
    val groupId: String? = null,
    val routine: WireRoutine? = null,
    val routineId: String? = null,
    val run: WireRoutineRun? = null,
    val event: JsonObject? = null
)

enum class ChatFontScale(val scale: Float, val label: String) {
    SMALL(0.90f, "小"),
    NORMAL(1.00f, "标准"),
    LARGE(1.12f, "大"),
    EXTRA_LARGE(1.24f, "特大");

    companion object {
        fun fromKey(key: String?): ChatFontScale =
            entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: NORMAL
    }
}

@Serializable
data class NotificationPreferences(
    val approvalAndQuestion: Boolean = true,
    val taskResults: Boolean = true,
    val regularReplies: Boolean = true,
    val hideLockScreenContent: Boolean = false
)

@Serializable
data class PendingApprovalItem(
    val botId: String,
    val botName: String,
    val threadId: String,
    val messageId: String,
    val requestId: String,
    val title: String,
    val subtitle: String,
    val isQuestion: Boolean,
    val canAlwaysAllow: Boolean,
    val options: List<String>,
    val at: Long
)

enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    DEMO,
    ERROR
}

@Serializable
data class StartupSnapshot(
    val connectionId: String,
    val bots: List<WireBot> = emptyList(),
    val groups: List<WireGroup> = emptyList(),
    val messagesByThread: Map<String, List<WireMessage>> = emptyMap(),
    val activeThreadByBot: Map<String, String> = emptyMap(),
    val hasMoreByThread: Map<String, Boolean> = emptyMap(),
    val availableModels: List<ModelOption> = emptyList(),
    val savedAt: Long = 0L
)
