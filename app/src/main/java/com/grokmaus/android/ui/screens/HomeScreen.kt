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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.rounded.AssignmentTurnedIn
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grokmaus.android.data.AppUiState
import com.grokmaus.android.data.ConnectionState
import com.grokmaus.android.data.WireBot
import com.grokmaus.android.data.WireGroup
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
    onOpenGroup: (WireGroup) -> Unit,
    onOpenTaskCenter: () -> Unit,
    onOpenGlobalSearch: () -> Unit,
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

    val listBots = remember(visibleBots, pinnedBots, uiState.messagesByThread, uiState.hideToolLogs) {
        val pinnedIds = pinnedBots.map { it.id }.toSet()
        visibleBots.filterNot { it.id in pinnedIds }
            .sortedByDescending { bot ->
                val threadMsgs = uiState.messagesByThread[bot.effectiveThreadId()].orEmpty()
                resolvePreviewMessage(threadMsgs, uiState.hideToolLogs)?.at ?: bot.latestTimestamp()
            }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(surfaceColor)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Minimal Grok-style Top Bar: User Settings (left) + Task Center & Search (right)
        val taskBadgeCount = uiState.pendingApprovals.size +
            uiState.routineRuns.count { it.isActive() }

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
                    contentDescription = "打开设置",
                    tint = primaryText,
                    modifier = Modifier.size(22.dp)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.size(MausDimens.TopFloatingBarHeight)) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pressScaleClickable(onClick = onOpenTaskCenter)
                            .clip(CircleShape)
                            .background(softSurface),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AssignmentTurnedIn,
                            contentDescription = "任务中心",
                            tint = primaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    if (taskBadgeCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = 2.dp, y = (-2).dp)
                                .clip(CircleShape)
                                .background(surfaceColor)
                                .padding(1.5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .height(16.dp)
                                    .defaultMinSize(minWidth = 16.dp)
                                    .clip(CircleShape)
                                    .background(primaryText)
                                    .padding(horizontal = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (taskBadgeCount > 9) "9+" else taskBadgeCount.toString(),
                                    color = surfaceColor,
                                    fontSize = 9.5.sp,
                                    lineHeight = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .size(MausDimens.TopFloatingBarHeight)
                        .pressScaleClickable(onClick = onOpenGlobalSearch)
                        .clip(CircleShape)
                        .background(softSurface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "全文搜索",
                        tint = primaryText,
                        modifier = Modifier.size(21.dp)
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
            } else if (uiState.bots.isEmpty() && uiState.groups.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (uiState.connectionState == ConnectionState.ERROR) {
                            Text(
                                text = uiState.statusMessage,
                                color = secondaryText,
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center
                            )
                            MausPrimaryButton(
                                label = "重新连接",
                                onClick = onRefresh,
                                modifier = Modifier.width(148.dp)
                            )
                        } else {
                            CircularProgressIndicator(
                                strokeWidth = 2.4.dp,
                                color = primaryText,
                                modifier = Modifier.size(26.dp)
                            )
                            Text(
                                text = if (uiState.isInitialLoading) "正在加载本地与云端会话..." else "正在同步电脑端会话...",
                                color = secondaryText,
                                fontSize = 13.5.sp
                            )
                        }
                    }
                }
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
                        val activeTid = uiState.activeThreadByBot[bot.id] ?: bot.effectiveThreadId()
                        val threadMsgs = uiState.messagesByThread[activeTid].orEmpty()
                        val previewMsg = resolvePreviewMessage(threadMsgs, uiState.hideToolLogs)
                        val draftText = uiState.draftsByThread[activeTid].orEmpty().trim()
                        val previewText = if (draftText.isNotBlank()) {
                            "[草稿] $draftText"
                        } else {
                            buildPreviewText(bot, previewMsg)
                        }
                        val timestamp = previewMsg?.at ?: bot.latestTimestamp()
                        val hasPending = uiState.pendingApprovals.any { it.botId == bot.id }
                        val hasTaskUnread = bot.tasks.orEmpty().any { it.unread == true }
                        val sessionCount = bot.allTasksSorted().size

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
                                showUnreadDot = hasPending || bot.unread == true || hasTaskUnread,
                                isAlerting = hasPending,
                                isNotifying = (bot.unread == true || hasTaskUnread) && !hasPending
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
                                    color = if (draftText.isNotBlank()) MausColors.AccentAmber else if (hasPending) primaryText else secondaryText,
                                    fontWeight = if (hasPending) FontWeight.Medium else FontWeight.Normal,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (sessionCount > 1 || hasTaskUnread) {
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = buildString {
                                            if (sessionCount > 1) append("${sessionCount} 个会话")
                                            if (hasTaskUnread) {
                                                if (isNotEmpty()) append(" · ")
                                                append("子会话有未读")
                                            }
                                        },
                                        color = if (hasTaskUnread) MausColors.AccentBlue else secondaryText.copy(alpha = 0.78f),
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.groups.isNotEmpty()) {
                        item(key = "groups_header") {
                            Text(
                                text = "频道与群聊",
                                color = secondaryText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(
                                    start = MausDimens.ScreenHorizontal,
                                    end = MausDimens.ScreenHorizontal,
                                    top = 12.dp,
                                    bottom = 4.dp
                                )
                            )
                        }
                        items(uiState.groups, key = { "grp_${it.id}" }) { group ->
                            val grpMsgs = uiState.messagesByThread[group.threadId].orEmpty()
                            val grpPreview = resolvePreviewMessage(grpMsgs, uiState.hideToolLogs)
                            val grpText = grpPreview?.let {
                                stripMarkdownForPreview(it.fallbackDisplayText()).ifBlank { "新动态" }
                            } ?: group.description?.takeIf { it.isNotBlank() } ?: "点击查看频道对话"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenGroup(group) }
                                    .padding(horizontal = MausDimens.ScreenHorizontal, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(softSurface),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Forum,
                                        contentDescription = null,
                                        tint = primaryText,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = group.name.ifBlank { "未命名频道" },
                                            color = primaryText,
                                            fontSize = 15.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        val ts = grpPreview?.at ?: group.updatedAt ?: group.createdAt ?: 0L
                                        if (ts > 0L) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = formatListTime(ts),
                                                color = secondaryText,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = grpText,
                                        color = if (group.unread == true) primaryText else secondaryText,
                                        fontSize = 13.5.sp,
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
    return messages.lastOrNull { !it.isHiddenFromPreview(hideToolLogs) }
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
    val txt = stripMarkdownForPreview(msg.fallbackDisplayText())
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
