package com.grokmaus.android.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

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
    val provider: String = ""
)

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
    val unread: Boolean? = null,
    val busy: Boolean? = null,
    val pinned: Boolean? = null,
    val modelSelection: ModelSelection? = null
)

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
    val tasks: List<WireTask>? = null
) {
    fun effectiveThreadId(): String =
        threadId?.takeIf { it.isNotBlank() }
            ?: mainThreadId?.takeIf { it.isNotBlank() }
            ?: tasks?.firstOrNull()?.threadId
            ?: id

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
    val partial: Boolean? = null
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
    val requestPending: Boolean? = null,
    val sendId: String? = null,
    val clientId: String? = null,
    val from: MessageFrom? = null,
    val reaction: String? = null,
    val reactions: List<MessageReaction>? = null,
    // Local optimistic UI state
    val localPending: Boolean = false,
    val localFailed: Boolean = false
) {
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
data class BotsResponse(
    val bots: List<WireBot>? = null,
    val messages: Map<String, List<WireMessage>>? = null
)

@Serializable
data class ThreadMessagesResponse(
    val messages: List<WireMessage>? = null,
    val hasMore: Boolean? = null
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
data class ServerEventFrame(
    val kind: String? = null,
    val cursor: String? = null,
    val resumed: Boolean? = null,
    val bot: WireBot? = null,
    val botIds: List<String>? = null,
    val botId: String? = null,
    val threadId: String? = null,
    val message: WireMessage? = null,
    val notification: NotificationPayload? = null,
    val ids: List<String>? = null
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
