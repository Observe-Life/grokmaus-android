package com.grokmaus.android.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grokmaus.android.data.AppUiState
import com.grokmaus.android.data.PendingApprovalItem
import com.grokmaus.android.data.WireBot
import com.grokmaus.android.data.WireRoutineRun
import com.grokmaus.android.ui.components.BotMascotAvatar
import com.grokmaus.android.ui.components.MausEmptyState
import com.grokmaus.android.ui.components.MausPrimaryButton
import com.grokmaus.android.ui.components.MausSecondaryButton
import com.grokmaus.android.ui.components.MausSectionCard
import com.grokmaus.android.ui.components.MausSegmentedControl
import com.grokmaus.android.ui.components.MausTopBar
import com.grokmaus.android.ui.components.pressScaleClickable
import com.grokmaus.android.ui.components.stripMarkdownForPreview
import com.grokmaus.android.ui.theme.MausColors
import com.grokmaus.android.ui.theme.MausDimens
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class TaskCenterTab(val label: String) {
    PENDING("待审批"),
    RUNNING("进行中"),
    DONE("已完成"),
    FAILED("失败")
}

private data class FailedMessageItem(
    val botId: String,
    val botName: String,
    val threadId: String,
    val messageId: String,
    val preview: String,
    val at: Long
)

@Composable
fun TaskCenterScreen(
    uiState: AppUiState,
    onBack: () -> Unit,
    onRefresh: suspend () -> Result<Unit>,
    onOpenRoutines: () -> Unit,
    onOpenThread: (botId: String, threadId: String, focusMessageId: String?) -> Unit,
    onApprove: suspend (PendingApprovalItem, Boolean, Boolean) -> Result<Unit>,
    onInterruptBot: suspend (botId: String, threadId: String) -> Result<Unit>,
    onCancelRoutineRun: suspend (runId: String) -> Result<Unit>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(TaskCenterTab.PENDING) }
    var isRefreshing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        scope.launch { onRefresh() }
    }

    val surfaceColor = MaterialTheme.colorScheme.background
    val primaryText = MaterialTheme.colorScheme.onBackground
    val secondaryText = MaterialTheme.colorScheme.onSurfaceVariant
    val softSurface = MaterialTheme.colorScheme.surfaceVariant

    val activeRuns = remember(uiState.routineRuns) {
        uiState.routineRuns.filter { it.isActive() }
    }
    val runningBots = remember(uiState.bots) {
        uiState.bots.filter { it.isRunning() || it.tasks.orEmpty().any { t -> t.busy == true } }
    }
    val failedRuns = remember(uiState.routineRuns) {
        uiState.routineRuns.filter { it.isFailed() }
    }
    val doneRuns = remember(uiState.routineRuns) {
        uiState.routineRuns.filter { !it.isActive() && !it.isFailed() }
    }
    val failedMessages = remember(uiState.messagesByThread, uiState.bots) {
        val list = mutableListOf<FailedMessageItem>()
        uiState.messagesByThread.forEach { (tid, msgs) ->
            val bot = uiState.bots.firstOrNull { b -> b.effectiveThreadId() == tid || b.tasks.orEmpty().any { it.threadId == tid } }
            msgs.forEach { m ->
                val isFailed = m.localFailed || m.turnSucceeded == false
                if (isFailed) {
                    list.add(
                        FailedMessageItem(
                            botId = bot?.id.orEmpty(),
                            botName = bot?.name ?: "MausBot",
                            threadId = tid,
                            messageId = m.id,
                            preview = stripMarkdownForPreview(m.fallbackDisplayText()).ifBlank { "执行或发送失败" },
                            at = m.at ?: 0L
                        )
                    )
                }
            }
        }
        list.sortedByDescending { it.at }
    }

    val pendingTitle = if (uiState.pendingApprovals.isNotEmpty()) "待审批(${uiState.pendingApprovals.size})" else "待审批"
    val runningCount = activeRuns.size + runningBots.size
    val runningTitle = if (runningCount > 0) "进行中($runningCount)" else "进行中"
    val failedCount = failedRuns.size + failedMessages.size
    val failedTitle = if (failedCount > 0) "失败($failedCount)" else "失败"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(surfaceColor)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = MausDimens.ScreenHorizontal)
    ) {
        MausTopBar(
            title = "任务中心",
            onBack = onBack,
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .pressScaleClickable(onClick = onOpenRoutines)
                            .clip(CircleShape)
                            .background(softSurface)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = "定时任务",
                            tint = primaryText,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "定时任务",
                            color = primaryText,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .pressScaleClickable {
                                if (isRefreshing) return@pressScaleClickable
                                isRefreshing = true
                                scope.launch {
                                    onRefresh()
                                    isRefreshing = false
                                }
                            }
                            .clip(CircleShape)
                            .background(softSurface),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(strokeWidth = 1.8.dp, color = primaryText, modifier = Modifier.size(16.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "刷新",
                                tint = primaryText,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        )

        MausSegmentedControl(
            options = listOf(
                TaskCenterTab.PENDING to pendingTitle,
                TaskCenterTab.RUNNING to runningTitle,
                TaskCenterTab.DONE to "已完成",
                TaskCenterTab.FAILED to failedTitle
            ),
            selected = activeTab,
            onSelect = { activeTab = it }
        )

        Spacer(modifier = Modifier.height(12.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (activeTab) {
                TaskCenterTab.PENDING -> {
                    if (uiState.pendingApprovals.isEmpty()) {
                        item(key = "empty_pending") {
                            MausEmptyState(
                                title = "暂无待审批任务",
                                subtitle = "高危操作审批与 Bot 提问会第一时间出现在这里"
                            )
                        }
                    } else {
                        items(uiState.pendingApprovals, key = { it.requestId }) { item ->
                            val bot = uiState.bots.firstOrNull { it.id == item.botId }
                            MausSectionCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (bot != null) {
                                        BotMascotAvatar(
                                            bot = bot,
                                            size = 34.dp,
                                            baseUrl = uiState.activeConnection?.baseUrl,
                                            authToken = uiState.activeConnection?.token,
                                            isAlerting = true
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${item.botName} · ${item.title}",
                                            color = primaryText,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = formatTaskTime(item.at),
                                            color = secondaryText,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                }
                                Text(
                                    text = item.subtitle,
                                    color = secondaryText,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (!item.isQuestion) {
                                        MausPrimaryButton(
                                            label = "允许",
                                            onClick = {
                                                scope.launch {
                                                    onApprove(item, true, false).onFailure {
                                                        Toast.makeText(context, "审批失败：${it.message}", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                        MausSecondaryButton(
                                            label = "拒绝",
                                            onClick = {
                                                scope.launch {
                                                    onApprove(item, false, false).onFailure {
                                                        Toast.makeText(context, "操作失败：${it.message}", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    MausSecondaryButton(
                                        label = "查看会话",
                                        onClick = { onOpenThread(item.botId, item.threadId, item.messageId) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }

                TaskCenterTab.RUNNING -> {
                    if (runningBots.isEmpty() && activeRuns.isEmpty()) {
                        item(key = "empty_running") {
                            MausEmptyState(
                                title = "暂无进行中任务",
                                subtitle = "Bot 思考或后台定时任务运行时，可在此实时查看与停止"
                            )
                        }
                    } else {
                        items(runningBots, key = { "rb_${it.id}" }) { bot ->
                            RunningBotRowCard(
                                bot = bot,
                                baseUrl = uiState.activeConnection?.baseUrl,
                                authToken = uiState.activeConnection?.token,
                                primaryText = primaryText,
                                secondaryText = secondaryText,
                                onOpen = { onOpenThread(bot.id, bot.effectiveThreadId(), null) },
                                onStop = {
                                    scope.launch {
                                        onInterruptBot(bot.id, bot.effectiveThreadId()).onFailure {
                                            Toast.makeText(context, "停止失败：${it.message}", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            )
                        }
                        items(activeRuns, key = { "rr_${it.id}" }) { run ->
                            RoutineRunCard(
                                run = run,
                                bot = uiState.bots.firstOrNull { it.id == run.botId },
                                baseUrl = uiState.activeConnection?.baseUrl,
                                authToken = uiState.activeConnection?.token,
                                primaryText = primaryText,
                                secondaryText = secondaryText,
                                onOpen = {
                                    val tid = run.effectiveThreadId()
                                    if (!tid.isNullOrBlank() && run.botId.isNotBlank()) {
                                        onOpenThread(run.botId, tid, null)
                                    }
                                },
                                onCancel = {
                                    scope.launch {
                                        onCancelRoutineRun(run.id).onFailure {
                                            Toast.makeText(context, "取消失败：${it.message}", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                TaskCenterTab.DONE -> {
                    if (doneRuns.isEmpty()) {
                        item(key = "empty_done") {
                            MausEmptyState(
                                title = "暂无已完成记录",
                                subtitle = "后台长任务与定时任务的完成记录会按时间保存在这里"
                            )
                        }
                    } else {
                        items(doneRuns, key = { "dr_${it.id}" }) { run ->
                            RoutineRunCard(
                                run = run,
                                bot = uiState.bots.firstOrNull { it.id == run.botId },
                                baseUrl = uiState.activeConnection?.baseUrl,
                                authToken = uiState.activeConnection?.token,
                                primaryText = primaryText,
                                secondaryText = secondaryText,
                                onOpen = {
                                    val tid = run.effectiveThreadId()
                                    if (!tid.isNullOrBlank() && run.botId.isNotBlank()) {
                                        onOpenThread(run.botId, tid, null)
                                    }
                                },
                                onCancel = null
                            )
                        }
                    }
                }

                TaskCenterTab.FAILED -> {
                    if (failedRuns.isEmpty() && failedMessages.isEmpty()) {
                        item(key = "empty_failed") {
                            MausEmptyState(
                                title = "暂无失败任务",
                                subtitle = "当前所有任务均运行正常"
                            )
                        }
                    } else {
                        items(failedRuns, key = { "fr_${it.id}" }) { run ->
                            RoutineRunCard(
                                run = run,
                                bot = uiState.bots.firstOrNull { it.id == run.botId },
                                baseUrl = uiState.activeConnection?.baseUrl,
                                authToken = uiState.activeConnection?.token,
                                primaryText = primaryText,
                                secondaryText = secondaryText,
                                onOpen = {
                                    val tid = run.effectiveThreadId()
                                    if (!tid.isNullOrBlank() && run.botId.isNotBlank()) {
                                        onOpenThread(run.botId, tid, null)
                                    }
                                },
                                onCancel = null
                            )
                        }
                        items(failedMessages, key = { "fm_${it.messageId}" }) { item ->
                            MausSectionCard {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (item.botId.isNotBlank()) {
                                                onOpenThread(item.botId, item.threadId, item.messageId)
                                            }
                                        },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = MausColors.AccentRed,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${item.botName} · 发送/执行失败",
                                            color = primaryText,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = item.preview,
                                            color = secondaryText,
                                            fontSize = 12.5.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (item.at > 0L) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = formatTaskTime(item.at),
                                            color = secondaryText,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RunningBotRowCard(
    bot: WireBot,
    baseUrl: String?,
    authToken: String?,
    primaryText: Color,
    secondaryText: Color,
    onOpen: () -> Unit,
    onStop: () -> Unit
) {
    MausSectionCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BotMascotAvatar(
                bot = bot,
                size = 38.dp,
                baseUrl = baseUrl,
                authToken = authToken
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = bot.name,
                    color = primaryText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "正在执行当前对话任务...",
                    color = MausColors.AccentGreen,
                    fontSize = 12.5.sp
                )
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .pressScaleClickable(onClick = onStop)
                    .clip(CircleShape)
                    .background(MausColors.AccentRed.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Stop,
                    contentDescription = "停止",
                    tint = MausColors.AccentRed,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun RoutineRunCard(
    run: WireRoutineRun,
    bot: WireBot?,
    baseUrl: String?,
    authToken: String?,
    primaryText: Color,
    secondaryText: Color,
    onOpen: () -> Unit,
    onCancel: (() -> Unit)?
) {
    val isActive = run.isActive()
    val isFailed = run.isFailed()
    val badgeColor = when {
        isActive -> MausColors.AccentBlue
        isFailed -> MausColors.AccentRed
        else -> MausColors.AccentGreen
    }
    val badgeText = when {
        isActive -> "运行中"
        isFailed -> "失败"
        else -> "已完成"
    }

    MausSectionCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (bot != null) {
                BotMascotAvatar(bot = bot, size = 34.dp, baseUrl = baseUrl, authToken = authToken)
                Spacer(modifier = Modifier.width(10.dp))
            } else {
                Icon(
                    imageVector = if (isFailed) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = badgeColor,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = run.routineName.ifBlank { "定时任务" },
                    color = primaryText,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val ts = run.finishedAt ?: run.startedAt ?: run.scheduledFor
                Text(
                    text = "${bot?.name ?: run.botId} · ${formatTaskTime(ts)}",
                    color = secondaryText,
                    fontSize = 11.5.sp
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(MausDimens.RadiusSmall))
                    .background(badgeColor.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(text = badgeText, color = badgeColor, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
            }
            if (isActive && onCancel != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .pressScaleClickable(onClick = onCancel)
                        .clip(CircleShape)
                        .background(MausColors.AccentRed.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = "取消运行",
                        tint = MausColors.AccentRed,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
        val detail = run.error?.takeIf { it.isNotBlank() } ?: run.output?.takeIf { it.isNotBlank() }
        if (!detail.isNullOrBlank()) {
            Text(
                text = stripMarkdownForPreview(detail),
                color = if (isFailed) MausColors.AccentRed else secondaryText,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatTaskTime(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    return SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()).format(Date(epochMs))
}
