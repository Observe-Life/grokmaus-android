package com.grokmaus.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grokmaus.android.data.AppUiState
import com.grokmaus.android.data.SearchHit
import com.grokmaus.android.data.WireBot
import com.grokmaus.android.ui.components.BotMascotAvatar
import com.grokmaus.android.ui.components.LocalMausHapticsEnabled
import com.grokmaus.android.ui.components.MausEmptyState
import com.grokmaus.android.ui.components.MausSectionCard
import com.grokmaus.android.ui.components.performMausHaptic
import com.grokmaus.android.ui.components.pressScaleClickable
import com.grokmaus.android.ui.theme.MausColors
import com.grokmaus.android.ui.theme.MausDimens
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SearchScreen(
    uiState: AppUiState,
    initialThreadId: String?,
    onBack: () -> Unit,
    onSearchMessages: suspend (query: String, threadId: String?) -> List<SearchHit>,
    onOpenBot: (WireBot) -> Unit,
    onOpenHit: (botId: String?, threadId: String, messageId: String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var scopeCurrentThread by remember(initialThreadId) { mutableStateOf(!initialThreadId.isNullOrBlank()) }
    var hits by remember { mutableStateOf<List<SearchHit>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(query, scopeCurrentThread, initialThreadId) {
        val q = query.trim()
        if (q.isEmpty()) {
            hits = emptyList()
            isSearching = false
            return@LaunchedEffect
        }
        isSearching = true
        delay(220)
        val filterThread = if (scopeCurrentThread) initialThreadId else null
        hits = onSearchMessages(q, filterThread)
        isSearching = false
    }

    val matchedBots = remember(uiState.bots, query, scopeCurrentThread) {
        val q = query.trim()
        if (q.isEmpty() || scopeCurrentThread) emptyList()
        else uiState.bots.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.title.orEmpty().contains(q, ignoreCase = true) ||
                it.description.orEmpty().contains(q, ignoreCase = true)
        }
    }

    val surfaceColor = MaterialTheme.colorScheme.background
    val primaryText = MaterialTheme.colorScheme.onBackground
    val secondaryText = MaterialTheme.colorScheme.onSurfaceVariant
    val softSurface = MaterialTheme.colorScheme.surfaceVariant
    val view = LocalView.current
    val hapticsEnabled = LocalMausHapticsEnabled.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(surfaceColor)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = MausDimens.ScreenHorizontal)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = MausDimens.TopBarVerticalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(MausDimens.TopFloatingBarHeight)
                    .pressScaleClickable(onClick = onBack)
                    .clip(CircleShape)
                    .background(softSurface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = "返回",
                    tint = primaryText,
                    modifier = Modifier.size(24.dp)
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(MausDimens.TopFloatingBarHeight)
                    .clip(RoundedCornerShape(MausDimens.RadiusPill))
                    .background(softSurface)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = secondaryText,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = if (scopeCurrentThread) "在当前会话中搜索消息..." else "搜索全部会话内容或 Bot...",
                            color = secondaryText.copy(alpha = 0.68f),
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = primaryText,
                            fontSize = 14.5.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = false)
                        ),
                        cursorBrush = SolidColor(primaryText),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )
                }
                if (isSearching) {
                    CircularProgressIndicator(
                        strokeWidth = 1.6.dp,
                        color = secondaryText,
                        modifier = Modifier.size(16.dp)
                    )
                } else if (query.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "清空",
                        tint = secondaryText,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable { query = "" }
                    )
                }
            }
        }

        if (!initialThreadId.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val scopeOptions = listOf(true to "仅当前会话", false to "全部消息")
                    scopeOptions.forEach { (isCurrent, label) ->
                        val selected = scopeCurrentThread == isCurrent
                        val interaction = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .height(32.dp)
                                .clip(RoundedCornerShape(MausDimens.RadiusPill))
                                .background(if (selected) primaryText else softSurface)
                                .clickable(interactionSource = interaction, indication = null) {
                                    if (!selected) {
                                        performMausHaptic(view, hapticsEnabled, heavy = false)
                                        scopeCurrentThread = isCurrent
                                    }
                                }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (selected) surfaceColor else secondaryText,
                                fontSize = 12.5.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                            )
                        }
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (query.isBlank()) {
                item(key = "hint") {
                    MausEmptyState(
                        title = "输入关键词搜索",
                        subtitle = if (scopeCurrentThread) {
                            "检索当前会话内的历史消息，点击结果直达位置"
                        } else {
                            "检索电脑端全部聊天记录与 Bot，点击结果直达位置"
                        }
                    )
                }
            } else {
                if (matchedBots.isNotEmpty()) {
                    item(key = "bots_hdr") {
                        Text(
                            text = "匹配到的 Bot",
                            color = secondaryText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                        )
                    }
                    items(matchedBots, key = { "mb_${it.id}" }) { bot ->
                        MausSectionCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenBot(bot) },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BotMascotAvatar(
                                    bot = bot,
                                    size = 38.dp,
                                    baseUrl = uiState.activeConnection?.baseUrl,
                                    authToken = uiState.activeConnection?.token
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(bot.name, color = primaryText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    val sub = bot.title?.takeIf { it.isNotBlank() } ?: bot.description.orEmpty()
                                    if (sub.isNotBlank()) {
                                        Text(sub, color = secondaryText, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }

                if (hits.isNotEmpty()) {
                    item(key = "hits_hdr") {
                        Text(
                            text = "消息结果 (${hits.size})",
                            color = secondaryText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(start = 4.dp, top = 6.dp)
                        )
                    }
                    items(hits, key = { "${it.threadId}_${it.messageId}" }) { hit ->
                        val bot = uiState.bots.firstOrNull { it.id == hit.botId || it.effectiveThreadId() == hit.threadId }
                        val highlightBg = MausColors.AccentBlue.copy(alpha = 0.22f)
                        val annotatedSnippet = remember(hit.snippet, hit.matchStart, hit.matchLength) {
                            buildAnnotatedString {
                                append(hit.snippet)
                                val start = hit.matchStart.coerceIn(0, hit.snippet.length)
                                val end = (start + hit.matchLength.coerceAtLeast(0)).coerceIn(start, hit.snippet.length)
                                if (end > start) {
                                    addStyle(
                                        SpanStyle(
                                            fontWeight = FontWeight.Bold,
                                            color = primaryText,
                                            background = highlightBg
                                        ),
                                        start,
                                        end
                                    )
                                }
                            }
                        }
                        MausSectionCard {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onOpenHit(hit.botId ?: bot?.id, hit.threadId, hit.messageId)
                                    },
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = buildString {
                                            append(hit.name.ifBlank { bot?.name ?: "对话" })
                                            if (!hit.task.isNullOrBlank()) append(" · ${hit.task}")
                                        },
                                        color = primaryText,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (hit.at > 0L) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()).format(Date(hit.at)),
                                            color = secondaryText,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                }
                                Text(
                                    text = annotatedSnippet,
                                    color = secondaryText,
                                    fontSize = 13.5.sp,
                                    lineHeight = 19.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                } else if (!isSearching && matchedBots.isEmpty()) {
                    item(key = "no_result") {
                        MausEmptyState(
                            title = "未找到相关内容",
                            subtitle = if (scopeCurrentThread) {
                                "可尝试更换关键词，或切换为「全部消息」范围"
                            } else {
                                "试试更换更简短的关键词"
                            }
                        )
                    }
                }
            }
        }
    }
}
