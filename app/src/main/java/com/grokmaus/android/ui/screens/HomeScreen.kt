package com.grokmaus.android.ui.screens

import android.widget.Toast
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grokmaus.android.data.AppUiState
import com.grokmaus.android.data.WireBot
import com.grokmaus.android.data.WireMessage
import com.grokmaus.android.ui.components.AnchoredActionMenu
import com.grokmaus.android.ui.components.BotMascotAvatar
import com.grokmaus.android.ui.components.FloatingMenuAction
import com.grokmaus.android.ui.components.MausPrimaryButton
import com.grokmaus.android.ui.components.fingerLongPressClickable
import com.grokmaus.android.ui.components.pressScaleClickable
import com.grokmaus.android.ui.components.stripMarkdownForPreview
import com.grokmaus.android.ui.theme.MausColors
import com.grokmaus.android.ui.theme.MausDimens
import com.grokmaus.android.ui.theme.isMausDarkTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: AppUiState,
    searchOpen: Boolean,
    onSearchOpenChange: (Boolean) -> Unit,
    onOpenBot: (WireBot) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPairing: () -> Unit,
    onRefresh: () -> Unit,
    onTogglePin: (WireBot) -> Unit,
    onMarkRead: (WireBot) -> Unit,
    onOpenBotSettings: (WireBot) -> Unit,
    onOpenDiagnostics: () -> Unit
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var longPressedBot by remember { mutableStateOf<WireBot?>(null) }
    var longPressAnchor by remember { mutableStateOf(IntOffset.Zero) }

    val surfaceColor = MaterialTheme.colorScheme.background
    val primaryText = MaterialTheme.colorScheme.onBackground
    val secondaryText = MaterialTheme.colorScheme.onSurfaceVariant
    val softSurface = MaterialTheme.colorScheme.surfaceVariant
    val sectionBg = MausColors.sectionBackground(isMausDarkTheme())
    val pullState = rememberPullToRefreshState()

    val visibleBots = remember(uiState.bots, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) uiState.bots
        else uiState.bots.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.title.orEmpty().contains(q, ignoreCase = true) ||
                it.description.orEmpty().contains(q, ignoreCase = true)
        }
    }

    val pinnedBots = remember(visibleBots, searchQuery, searchOpen) {
        if (searchOpen && searchQuery.isNotBlank()) emptyList()
        else visibleBots.filter { it.pinned == true }.take(6)
    }

    val listBots = remember(visibleBots, pinnedBots) {
        val pinnedIds = pinnedBots.map { it.id }.toSet()
        visibleBots.filterNot { it.id in pinnedIds }
            .sortedByDescending { bot ->
                val threadMsgs = uiState.messagesByThread[bot.effectiveThreadId()].orEmpty()
                threadMsgs.lastOrNull()?.at ?: bot.latestTimestamp()
            }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(surfaceColor)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Minimal Grok-style Top Bar (Clean circular user icon without status red dot)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MausDimens.ScreenHorizontal, vertical = MausDimens.TopBarVerticalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(MausDimens.TopFloatingBarHeight)
                    .pressScaleClickable(onClick = onOpenSettings)
                    .clip(CircleShape)
                    .background(softSurface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = "打开连接与防杀后台设置",
                    tint = primaryText,
                    modifier = Modifier.size(22.dp)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(MausDimens.TopFloatingBarHeight)
                        .pressScaleClickable {
                            val next = !searchOpen
                            onSearchOpenChange(next)
                            if (!next) searchQuery = ""
                        }
                        .clip(CircleShape)
                        .background(softSurface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                        contentDescription = "搜索 Bot",
                        tint = primaryText,
                        modifier = Modifier.size(21.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(MausDimens.TopFloatingBarHeight)
                        .pressScaleClickable(onClick = onOpenPairing)
                        .clip(CircleShape)
                        .background(softSurface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "配对新电脑",
                        tint = primaryText,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = searchOpen,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MausDimens.ScreenHorizontal, vertical = 4.dp)
                    .clip(RoundedCornerShape(MausDimens.RadiusPill))
                    .background(sectionBg)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = secondaryText,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text("搜索 Bot 名称或职责...", color = secondaryText, fontSize = 14.sp)
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = primaryText, fontSize = 14.sp),
                        cursorBrush = SolidColor(primaryText),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = { searchQuery = "" },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "清除搜索",
                            tint = secondaryText,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // Demo Mode Compact Pill Link to DiagnosticsScreen
        AnimatedVisibility(
            visible = uiState.activeConnection?.isDemo == true,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MausDimens.ScreenHorizontal, vertical = 4.dp)
                    .clip(RoundedCornerShape(MausDimens.RadiusPill))
                    .background(sectionBg)
                    .clickable(onClick = onOpenDiagnostics)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Demo 预览模式",
                    color = secondaryText,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "测试与实验室",
                        color = primaryText,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = secondaryText,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Pending Approvals Action Pill
        AnimatedVisibility(
            visible = uiState.pendingApprovals.isNotEmpty(),
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            val firstPending = uiState.pendingApprovals.firstOrNull()
            if (firstPending != null) {
                val targetBot = uiState.bots.firstOrNull { it.id == firstPending.botId }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = MausDimens.ScreenHorizontal, vertical = 6.dp)
                        .pressScaleClickable(scaleTarget = 0.97f) {
                            if (targetBot != null) onOpenBot(targetBot)
                        }
                        .clip(RoundedCornerShape(MausDimens.CardCorner))
                        .background(primaryText)
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = surfaceColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${uiState.pendingApprovals.size} 项待你审批 · ${firstPending.botName}：${firstPending.title}",
                        color = surfaceColor,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "去处理",
                        color = surfaceColor.copy(alpha = 0.8f),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = onRefresh,
            state = pullState,
            indicator = {
                if (uiState.isRefreshing || pullState.distanceFraction > 0.02f) {
                    PullToRefreshDefaults.Indicator(
                        state = pullState,
                        isRefreshing = uiState.isRefreshing,
                        modifier = Modifier.align(Alignment.TopCenter),
                        containerColor = surfaceColor,
                        color = primaryText
                    )
                }
            },
            modifier = Modifier.fillMaxSize()
        ) {
            if (uiState.bots.isEmpty() && uiState.activeConnection == null) {
                EmptyWelcomeState(onOpenPairing = onOpenPairing)
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    // 3-Column Pinned Bots Grid (Grok Bot style)
                    if (pinnedBots.isNotEmpty()) {
                        item(key = "pinned_grid") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = MausDimens.ScreenHorizontal, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                pinnedBots.chunked(3).forEach { rowBots ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        rowBots.forEachIndexed { index, bot ->
                                            val isChief = bot.chiefOfStaff == true || (pinnedBots.firstOrNull()?.id == bot.id)
                                            val hasPending = uiState.pendingApprovals.any { it.botId == bot.id }
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(MausDimens.RadiusItem))
                                                    .fingerLongPressClickable(
                                                        onClick = { onOpenBot(bot) },
                                                        onLongPress = { anchor ->
                                                            longPressAnchor = anchor
                                                            longPressedBot = bot
                                                        }
                                                    )
                                                    .padding(vertical = 4.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                BotMascotAvatar(
                                                    bot = bot,
                                                    size = 74.dp,
                                                    baseUrl = uiState.activeConnection?.baseUrl,
                                                    authToken = uiState.activeConnection?.token,
                                                    showStarBadge = isChief && index == 0,
                                                    showUnreadDot = (hasPending || bot.unread == true) && !isChief,
                                                    isAlerting = hasPending,
                                                    isNotifying = bot.unread == true && !hasPending
                                                )
                                                Spacer(modifier = Modifier.height(8.dp))
                                                Text(
                                                    text = bot.name,
                                                    color = secondaryText,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Normal,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                        }
                                        repeat(3 - rowBots.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                    }

                    // Clean Borderless Conversation List with Finger-Anchored Context Menu
                    items(listBots, key = { it.id }) { bot ->
                        val threadMsgs = uiState.messagesByThread[bot.effectiveThreadId()].orEmpty()
                        val previewMsg = resolvePreviewMessage(threadMsgs, uiState.hideToolLogs)
                        val previewText = buildPreviewText(bot, previewMsg)
                        val timestamp = previewMsg?.at ?: bot.latestTimestamp()
                        val hasPending = uiState.pendingApprovals.any { it.botId == bot.id }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem()
                                .fingerLongPressClickable(
                                    onClick = { onOpenBot(bot) },
                                    onLongPress = { anchor ->
                                        longPressAnchor = anchor
                                        longPressedBot = bot
                                    }
                                )
                                .padding(horizontal = MausDimens.ScreenHorizontal, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BotMascotAvatar(
                                bot = bot,
                                size = 48.dp,
                                baseUrl = uiState.activeConnection?.baseUrl,
                                authToken = uiState.activeConnection?.token,
                                showUnreadDot = hasPending || bot.unread == true,
                                isAlerting = hasPending,
                                isNotifying = bot.unread == true && !hasPending
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = bot.name,
                                        color = primaryText,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = formatListTime(timestamp),
                                        color = secondaryText,
                                        fontSize = 12.5.sp
                                    )
                                }
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = previewText,
                                    color = if (hasPending) primaryText else secondaryText,
                                    fontWeight = if (hasPending) FontWeight.Medium else FontWeight.Normal,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Finger-following vertical popup menu (no dark overlay, soft shadow)
    val targetBot = longPressedBot
    if (targetBot != null) {
        val isPinned = targetBot.pinned == true
        AnchoredActionMenu(
            anchorOffset = longPressAnchor,
            onDismiss = { longPressedBot = null },
            headerTitle = targetBot.name,
            headerSubtitle = targetBot.title?.takeIf { it.isNotBlank() },
            menuWidth = 192.dp,
            actions = listOf(
                FloatingMenuAction(
                    icon = Icons.Outlined.PushPin,
                    label = if (isPinned) "取消置顶" else "置顶到首页",
                    onClick = {
                        onTogglePin(targetBot)
                        Toast.makeText(
                            context,
                            if (isPinned) "已取消置顶 ${targetBot.name}" else "已置顶 ${targetBot.name}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                ),
                FloatingMenuAction(
                    icon = Icons.Outlined.DoneAll,
                    label = "标为已读",
                    onClick = {
                        onMarkRead(targetBot)
                        Toast.makeText(context, "已标为已读", Toast.LENGTH_SHORT).show()
                    }
                ),
                FloatingMenuAction(
                    icon = Icons.Outlined.Tune,
                    label = "机器人设置",
                    onClick = { onOpenBotSettings(targetBot) }
                )
            )
        )
    }
}

@Composable
private fun EmptyWelcomeState(onOpenPairing: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "连接你的 OpenMausBot",
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "极简对话界面 + 后台常驻守护 + 通知栏直接审批",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(22.dp))
        MausPrimaryButton(
            label = "去配对或体验 Demo",
            onClick = onOpenPairing,
            modifier = Modifier.width(220.dp)
        )
    }
}

private fun resolvePreviewMessage(messages: List<WireMessage>, hideToolLogs: Boolean): WireMessage? {
    return messages.lastOrNull { msg ->
        if (hideToolLogs && msg.kind == "activity") false
        else msg.kind != "screen" && msg.kind != "compaction"
    }
}

private fun buildPreviewText(bot: WireBot, msg: WireMessage?): String {
    if (bot.isRunning()) return "正在处理中..."
    if (msg == null) return bot.description?.takeIf { it.isNotBlank() } ?: "点击开始对话"
    if (msg.card != null) {
        val card = msg.card
        return if (card.isPending()) {
            "等待审批：${stripMarkdownForPreview(card.title ?: card.subtitle ?: "请确认")}"
        } else {
            "已处理：${stripMarkdownForPreview(card.answered ?: card.answeredText ?: "完成")}"
        }
    }
    val txt = stripMarkdownForPreview(msg.text.orEmpty())
    if (txt.isNotBlank()) return txt
    val att = msg.attachments?.firstOrNull()
    if (att != null) {
        val prefix = when (att.kind) {
            "image" -> "[图片]"
            "audio" -> "[语音]"
            else -> "[附件]"
        }
        return "$prefix ${att.name ?: "文件"}"
    }
    return bot.description?.takeIf { it.isNotBlank() } ?: "新动态"
}

private fun formatListTime(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = epochMs }
    val sameDay = now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
    if (sameDay) {
        return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMs))
    }
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    val isYesterday = yesterday.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        yesterday.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
    if (isYesterday) return "昨天"
    val diffDays = ((now.timeInMillis - epochMs) / 86_400_000L).toInt()
    if (diffDays in 2..6) {
        return SimpleDateFormat("EEEE", Locale.CHINA).format(Date(epochMs))
    }
    return SimpleDateFormat("MM/dd", Locale.getDefault()).format(Date(epochMs))
}
