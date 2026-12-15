package com.grokmaus.android.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grokmaus.android.data.WireMessage
import com.grokmaus.android.ui.theme.MausColors
import com.grokmaus.android.ui.theme.MausDimens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class TimelineStepStatus {
    PENDING,
    RUNNING,
    DONE,
    FAILED
}

data class TimelineStep(
    val id: String,
    val title: String,
    val detail: String,
    val status: TimelineStepStatus,
    val at: Long
)

sealed interface ChatFeedItem {
    val itemKey: String
    val timestamp: Long

    data class SingleMessage(val message: WireMessage) : ChatFeedItem {
        override val itemKey: String = "msg_${message.id}"
        override val timestamp: Long = message.at ?: 0L
    }

    data class ExecutionTimelineItem(
        val id: String,
        val steps: List<TimelineStep>,
        val isRunning: Boolean,
        val summaryTitle: String,
        val at: Long
    ) : ChatFeedItem {
        override val itemKey: String = "tl_$id"
        override val timestamp: Long = at
    }
}

/**
 * Transforms raw chronological thread messages into chat feed items:
 * - Drops internal receipts (`screen`, `compaction`, `call`, `subagent`, reaction-only rows)
 * - Groups consecutive `activity` + `digest` tool steps into an [ChatFeedItem.ExecutionTimelineItem]
 * - Keeps running timelines visible even when [hideToolLogs] is enabled
 */
fun buildChatFeedItems(
    messages: List<WireMessage>,
    hideToolLogs: Boolean
): List<ChatFeedItem> {
    val result = mutableListOf<ChatFeedItem>()
    val pendingSteps = mutableListOf<TimelineStep>()

    fun flushPendingSteps() {
        if (pendingSteps.isEmpty()) return
        val anyRunning = pendingSteps.any { it.status == TimelineStepStatus.RUNNING }
        if (!hideToolLogs || anyRunning) {
            val failedCount = pendingSteps.count { it.status == TimelineStepStatus.FAILED }
            val summaryTitle = when {
                anyRunning -> "正在执行 · ${pendingSteps.last().title}"
                failedCount > 0 -> "执行过程 · ${pendingSteps.size} 步（$failedCount 步失败）"
                else -> "执行过程 · 共 ${pendingSteps.size} 步"
            }
            val firstId = pendingSteps.first().id
            val lastAt = pendingSteps.maxOfOrNull { it.at } ?: 0L
            result.add(
                ChatFeedItem.ExecutionTimelineItem(
                    id = firstId,
                    steps = pendingSteps.toList(),
                    isRunning = anyRunning,
                    summaryTitle = summaryTitle,
                    at = lastAt
                )
            )
        }
        pendingSteps.clear()
    }

    for (msg in messages) {
        if (msg.kind.equals("screen", ignoreCase = true) ||
            msg.kind.equals("compaction", ignoreCase = true) ||
            msg.kind.equals("call", ignoreCase = true) ||
            msg.kind.equals("subagent", ignoreCase = true) ||
            msg.isReactionOnlyRow()
        ) {
            continue
        }

        if (msg.kind.equals("activity", ignoreCase = true)) {
            val rawTitle = msg.tool?.label?.takeIf { it.isNotBlank() }
                ?: msg.tool?.name?.takeIf { it.isNotBlank() }
                ?: msg.text.orEmpty()
            val title = stripMarkdownForPreview(rawTitle).ifBlank { "执行工具调用" }
            val detail = msg.tool?.detail?.let { stripMarkdownForPreview(it) }.orEmpty()
            val rawStatus = (msg.tool?.status ?: msg.tool?.state).orEmpty().lowercase()
            val status = when {
                rawStatus in listOf("running", "pending", "in_progress", "queued") -> TimelineStepStatus.RUNNING
                rawStatus in listOf("failed", "error", "denied") -> TimelineStepStatus.FAILED
                else -> TimelineStepStatus.DONE
            }
            pendingSteps.add(
                TimelineStep(
                    id = msg.id.ifBlank { "step_${pendingSteps.size}" },
                    title = title,
                    detail = if (detail == title) "" else detail,
                    status = status,
                    at = msg.at ?: 0L
                )
            )
            continue
        }

        if (msg.isDigestMessage()) {
            val digestSummary = extractDigestToolSummary(msg.text.orEmpty())
            if (digestSummary.isNotBlank() && !hideToolLogs) {
                if (pendingSteps.isEmpty()) {
                    pendingSteps.add(
                        TimelineStep(
                            id = msg.id.ifBlank { "digest_${result.size}" },
                            title = digestSummary,
                            detail = "",
                            status = TimelineStepStatus.DONE,
                            at = msg.at ?: 0L
                        )
                    )
                }
            }
            continue
        }

        flushPendingSteps()
        result.add(ChatFeedItem.SingleMessage(msg))
    }

    flushPendingSteps()
    return result
}

fun buildLiveTimelineItem(
    threadId: String,
    steps: List<TimelineStep>
): ChatFeedItem.ExecutionTimelineItem {
    val anyRunning = steps.any { it.status == TimelineStepStatus.RUNNING }
    val failedCount = steps.count { it.status == TimelineStepStatus.FAILED }
    val summaryTitle = when {
        anyRunning -> "正在执行 · ${steps.lastOrNull { it.status == TimelineStepStatus.RUNNING }?.title ?: steps.last().title}"
        failedCount > 0 -> "执行过程 · ${steps.size} 步（$failedCount 步失败）"
        else -> "执行过程 · 共 ${steps.size} 步"
    }
    return ChatFeedItem.ExecutionTimelineItem(
        id = "live_$threadId",
        steps = steps,
        isRunning = anyRunning,
        summaryTitle = summaryTitle,
        at = steps.maxOfOrNull { it.at } ?: 0L
    )
}

@Composable
fun ExecutionTimelineCard(
    item: ChatFeedItem.ExecutionTimelineItem,
    containerColor: Color,
    primaryText: Color,
    secondaryText: Color,
    modifier: Modifier = Modifier
) {
    var expanded by remember(item.id) { mutableStateOf(item.isRunning) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(MausDimens.RadiusItem))
            .background(containerColor.copy(alpha = 0.78f))
            .clickable { expanded = !expanded }
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (item.isRunning) {
                CircularProgressIndicator(
                    strokeWidth = 1.7.dp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Timeline,
                    contentDescription = null,
                    tint = secondaryText,
                    modifier = Modifier.size(15.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = item.summaryTitle,
                color = if (item.isRunning) primaryText else secondaryText,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (expanded) "收起过程" else "展开过程",
                tint = secondaryText,
                modifier = Modifier.size(17.dp)
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item.steps.forEachIndexed { idx, step ->
                    val isLast = idx == item.steps.lastIndex
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.width(18.dp)
                        ) {
                            when (step.status) {
                                TimelineStepStatus.PENDING -> {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 3.dp)
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(secondaryText.copy(alpha = 0.4f))
                                    )
                                }
                                TimelineStepStatus.RUNNING -> {
                                    CircularProgressIndicator(
                                        strokeWidth = 1.6.dp,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                                TimelineStepStatus.DONE -> {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = MausColors.AccentGreen,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                TimelineStepStatus.FAILED -> {
                                    Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = MausColors.AccentRed,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            if (!isLast) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 3.dp)
                                        .width(1.5.dp)
                                        .height(if (step.detail.isNotBlank()) 22.dp else 12.dp)
                                        .clip(CircleShape)
                                        .background(secondaryText.copy(alpha = 0.25f))
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = step.title,
                                    color = primaryText,
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                                    modifier = Modifier.weight(1f)
                                )
                                if (step.at > 0L) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(step.at)),
                                        color = secondaryText.copy(alpha = 0.72f),
                                        fontSize = 10.5.sp
                                    )
                                }
                            }
                            if (step.detail.isNotBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = step.detail,
                                    color = secondaryText,
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
