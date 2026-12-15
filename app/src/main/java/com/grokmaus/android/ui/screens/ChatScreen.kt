package com.grokmaus.android.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.grokmaus.android.data.AppUiState
import com.grokmaus.android.data.ConnectionState
import com.grokmaus.android.data.MessageReaction
import com.grokmaus.android.data.ModelOption
import com.grokmaus.android.data.OptionCardData
import com.grokmaus.android.data.ServerConnection
import com.grokmaus.android.data.WireAttachment
import com.grokmaus.android.data.WireBot
import com.grokmaus.android.data.WireMessage
import com.grokmaus.android.data.orderModelsWithSelectedFirst
import com.grokmaus.android.ui.components.AnchorHorizontalAlign
import com.grokmaus.android.ui.components.AnchoredDropPopup
import com.grokmaus.android.ui.components.AnchoredMessageReactionMenu
import com.grokmaus.android.ui.components.BotMascotAvatar
import com.grokmaus.android.ui.components.ChatFeedItem
import com.grokmaus.android.ui.components.ExecutionTimelineCard
import com.grokmaus.android.ui.components.FloatingMenuAction
import com.grokmaus.android.ui.components.LocalMausHapticsEnabled
import com.grokmaus.android.ui.components.MausPrimaryButton
import com.grokmaus.android.ui.components.SimpleMarkdownText
import com.grokmaus.android.ui.components.buildChatFeedItems
import com.grokmaus.android.ui.components.buildLiveTimelineItem
import com.grokmaus.android.ui.components.extractDigestToolSummary
import com.grokmaus.android.ui.components.fingerLongPressClickable
import com.grokmaus.android.ui.components.performMausHaptic
import com.grokmaus.android.ui.components.pressScaleClickable
import com.grokmaus.android.ui.components.sanitizeMessageText
import com.grokmaus.android.ui.components.stripMarkdownForPreview
import com.grokmaus.android.ui.theme.MausColors
import com.grokmaus.android.ui.theme.MausDimens
import com.grokmaus.android.ui.theme.MausMotion
import com.grokmaus.android.ui.theme.isMausDarkTheme
import com.grokmaus.android.voice.MausVoiceManager
import com.grokmaus.android.voice.SpeechDictationController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
private fun ScrollToBottomFab(
    visible: Boolean,
    surfaceColor: Color,
    borderColor: Color,
    primaryText: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 0.85f),
        exit = fadeOut() + scaleOut(targetScale = 0.85f),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .shadow(
                    elevation = 4.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.14f),
                    spotColor = Color.Black.copy(alpha = 0.14f)
                )
                .clip(CircleShape)
                .background(surfaceColor.copy(alpha = 0.95f))
                .border(0.75.dp, borderColor.copy(alpha = 0.7f), CircleShape)
                .pressScaleClickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "回到底部",
                tint = primaryText,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

private enum class ComposerTrailingMode {
    STOP,
    SEND,
    LISTENING,
    MIC
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(
    bot: WireBot,
    threadId: String,
    focusMessageId: String? = null,
    incomingSharedText: String? = null,
    incomingSharedUris: List<Uri> = emptyList(),
    onConsumeIncomingShare: () -> Unit = {},
    uiState: AppUiState,
    voiceManager: MausVoiceManager,
    buildAttachmentUrl: (String) -> String?,
    onBack: () -> Unit,
    onSelectThread: (String) -> Unit,
    onCreateThread: suspend () -> Result<String?>,
    onLoadOlder: suspend () -> Result<Unit>,
    onSaveDraft: (String) -> Unit,
    onSendMessage: suspend (String, List<WireAttachment>) -> Result<Unit>,
    onRetryFailedMessage: suspend (WireMessage) -> Result<Unit>,
    onDeleteFailedMessage: (String) -> Unit,
    onUploadImage: suspend (String, ByteArray, String) -> Result<WireAttachment>,
    onUploadFile: suspend (String, ByteArray, String) -> Result<WireAttachment>,
    onApproveCard: suspend (WireMessage, Boolean, Boolean) -> Result<Unit>,
    onAnswerQuestion: suspend (WireMessage, String) -> Result<Unit>,
    onToggleReaction: suspend (messageId: String, emoji: String) -> Result<Unit>,
    onInterrupt: suspend () -> Result<Unit>,
    onTogglePin: () -> Unit,
    onToggleHideTools: () -> Unit,
    onToggleAutoSpeak: () -> Unit,
    onOpenBotSettings: () -> Unit,
    onOpenThreadSearch: () -> Unit,
    onReconnect: suspend () -> Result<Unit>,
    onSelectModel: suspend (ModelOption) -> Result<Unit>,
    onRefreshModels: suspend () -> List<ModelOption>
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val rawMessages = uiState.messagesByThread[threadId].orEmpty()
    val hasMoreHistory = uiState.hasMoreByThread[threadId] ?: false
    val isLoadingOlder = uiState.loadingOlderThreads.contains(threadId)
    val speakingMessageId by voiceManager.speakingMessageId.collectAsStateWithLifecycle()

    val screenWidthDp = LocalConfiguration.current.screenWidthDp.dp
    val maxBubbleWidth = (screenWidthDp * 0.78f).coerceAtMost(320.dp)

    val feedItems = remember(rawMessages, uiState.hideToolLogs) {
        buildChatFeedItems(rawMessages, uiState.hideToolLogs)
    }
    val reversedFeedItems = remember(feedItems) {
        feedItems.asReversed()
    }

    var inputText by remember(threadId) {
        mutableStateOf(uiState.draftsByThread[threadId].orEmpty())
    }
    var pendingAttachments by remember(threadId) { mutableStateOf<List<WireAttachment>>(emptyList()) }
    var isUploadingAttachment by remember { mutableStateOf(false) }
    var showAttachmentMenu by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showModelMenu by remember { mutableStateOf(false) }
    var showSessionMenu by remember { mutableStateOf(false) }
    var isLoadingModels by remember { mutableStateOf(false) }
    var attachmentButtonBounds by remember { mutableStateOf(IntRect.Zero) }
    var centerPillBounds by remember { mutableStateOf(IntRect.Zero) }
    var overflowButtonBounds by remember { mutableStateOf(IntRect.Zero) }
    var longPressedMessage by remember { mutableStateOf<WireMessage?>(null) }
    var longPressAnchor by remember { mutableStateOf(IntOffset.Zero) }
    var freeSelectMessageId by remember(bot.id, threadId) { mutableStateOf<String?>(null) }
    var selectionClearTick by remember { mutableIntStateOf(0) }
    var highlightedMessageId by remember(threadId) { mutableStateOf<String?>(null) }
    var loadOlderFailed by remember(threadId) { mutableStateOf(false) }
    var loadOlderErrorDetail by remember(threadId) { mutableStateOf<String?>(null) }
    val focusManager = LocalFocusManager.current
    val view = LocalView.current
    val hapticsEnabled = LocalMausHapticsEnabled.current

    fun updateDraftInput(next: String) {
        inputText = next
        onSaveDraft(next)
    }

    fun clearTextSelection() {
        focusManager.clearFocus(force = true)
        freeSelectMessageId = null
        selectionClearTick++
    }

    LaunchedEffect(showModelMenu) {
        if (showModelMenu && uiState.availableModels.isEmpty() && !isLoadingModels) {
            isLoadingModels = true
            runCatching { onRefreshModels() }
            isLoadingModels = false
        }
    }

    var isListening by remember { mutableStateOf(false) }
    var micRms by remember { mutableFloatStateOf(0f) }
    val dictation = remember(context) { SpeechDictationController(context) }

    DisposableEffect(Unit) {
        onDispose {
            dictation.stop()
        }
    }

    val listState = rememberLazyListState()
    val liveSteps = uiState.liveStepsByThread[threadId].orEmpty()
    val showScrollToBottom by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex >= 2 ||
                (listState.firstVisibleItemIndex == 1 && listState.firstVisibleItemScrollOffset > 120)
        }
    }
    LaunchedEffect(reversedFeedItems.size, bot.isRunning(), focusMessageId) {
        if (focusMessageId == null && reversedFeedItems.isNotEmpty() && listState.firstVisibleItemIndex <= 2) {
            listState.scrollToItem(0)
        }
    }

    LaunchedEffect(focusMessageId, reversedFeedItems) {
        if (!focusMessageId.isNullOrBlank()) {
            val targetIdx = reversedFeedItems.indexOfFirst {
                it is ChatFeedItem.SingleMessage && it.message.id == focusMessageId
            }
            if (targetIdx >= 0) {
                val offset = if (bot.isRunning()) 1 else 0
                listState.animateScrollToItem(targetIdx + offset)
                highlightedMessageId = focusMessageId
                delay(1800)
                highlightedMessageId = null
            }
        }
    }

    // Trigger older history pagination when scrolling near top of feed (end of reversed LazyColumn).
    // IMPORTANT: Never key LaunchedEffect on isLoadingOlder/hasMoreHistory/size or it cancels its own HTTP call!
    val latestHasMore by rememberUpdatedState(hasMoreHistory)
    val latestLoadingOlder by rememberUpdatedState(isLoadingOlder)
    val latestLoadFailed by rememberUpdatedState(loadOlderFailed)
    val latestOnLoadOlder by rememberUpdatedState(onLoadOlder)

    LaunchedEffect(listState, threadId) {
        snapshotFlow {
            val visible = listState.layoutInfo.visibleItemsInfo
            val lastVisible = visible.lastOrNull()?.index ?: 0
            val total = listState.layoutInfo.totalItemsCount
            total > 0 && lastVisible >= (total - 4).coerceAtLeast(0)
        }
            .distinctUntilChanged()
            .collect { nearOldest ->
                if (nearOldest && latestHasMore && !latestLoadingOlder && !latestLoadFailed) {
                    scope.launch {
                        val res = latestOnLoadOlder()
                        loadOlderFailed = res.isFailure
                        loadOlderErrorDetail = res.exceptionOrNull()?.message
                            ?.trim()
                            ?.takeIf { it.isNotBlank() }
                            ?.take(48)
                    }
                }
            }
    }

    fun handleSelectedUri(uri: Uri, asImage: Boolean) {
        scope.launch {
            isUploadingAttachment = true
            val readResult = withContext(Dispatchers.IO) {
                readUriPayload(context, uri, defaultName = if (asImage) "photo.jpg" else "file.bin", maxBytes = 20 * 1024 * 1024)
            }
            readResult.onSuccess { (name, mime, bytes) ->
                val resolvedAsImage = asImage || mime.startsWith("image/")
                val uploadRes = if (resolvedAsImage && mime.startsWith("image/")) {
                    onUploadImage(mime, bytes, name)
                } else {
                    onUploadFile(mime, bytes, name)
                }
                uploadRes.onSuccess { att ->
                    pendingAttachments = pendingAttachments + att
                    Toast.makeText(context, "已添加：$name", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(context, "上传失败：${err.message}", Toast.LENGTH_SHORT).show()
                }
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: "读取文件失败", Toast.LENGTH_SHORT).show()
            }
            isUploadingAttachment = false
        }
    }

    // Consume Android system share payload into composer draft & attachments
    LaunchedEffect(incomingSharedText, incomingSharedUris) {
        if (!incomingSharedText.isNullOrBlank() || incomingSharedUris.isNotEmpty()) {
            if (!incomingSharedText.isNullOrBlank()) {
                val merged = if (inputText.isBlank()) incomingSharedText else "${inputText.trimEnd()}\n$incomingSharedText"
                updateDraftInput(merged)
            }
            incomingSharedUris.forEach { uri ->
                val mime = context.contentResolver.getType(uri).orEmpty()
                handleSelectedUri(uri, asImage = mime.startsWith("image/"))
            }
            onConsumeIncomingShare()
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) handleSelectedUri(uri, asImage = true)
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) handleSelectedUri(uri, asImage = false)
    }

    val speechIntentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        isListening = false
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (spoken.isNotBlank()) {
                updateDraftInput(if (inputText.isBlank()) spoken else "${inputText.trimEnd()} $spoken")
            }
        }
    }

    fun beginDictation() {
        if (isListening) {
            dictation.stop()
            isListening = false
            return
        }
        val basePrefix = inputText.trim()
        if (dictation.isAvailable()) {
            isListening = true
            val started = dictation.start(
                onPartialOrFinal = { recognized, isFinal ->
                    if (recognized.isNotBlank()) {
                        updateDraftInput(if (basePrefix.isEmpty()) recognized else "$basePrefix $recognized")
                    }
                    if (isFinal) {
                        isListening = false
                        micRms = 0f
                    }
                },
                onRmsChanged = { rms -> micRms = rms },
                onError = { err ->
                    isListening = false
                    micRms = 0f
                    Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                }
            )
            if (!started) {
                isListening = false
            }
        } else {
            runCatching {
                speechIntentLauncher.launch(dictation.createFallbackIntent())
            }.onFailure {
                Toast.makeText(context, "当前系统未安装语音识别服务", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val audioPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            beginDictation()
        } else {
            Toast.makeText(context, "需要麦克风权限才能语音输入", Toast.LENGTH_SHORT).show()
        }
    }

    val surfaceColor = MaterialTheme.colorScheme.background
    val primaryText = MaterialTheme.colorScheme.onBackground
    val secondaryText = MaterialTheme.colorScheme.onSurfaceVariant
    val botBubbleColor = MaterialTheme.colorScheme.surfaceVariant
    val userBubbleColor = MaterialTheme.colorScheme.primary
    val userTextColor = MaterialTheme.colorScheme.onPrimary
    val borderColor = MaterialTheme.colorScheme.outline
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(surfaceColor)
            .navigationBarsPadding()
            .imePadding()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { clearTextSelection() })
            }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Message Feed: top = statusBarTop + 88.dp clears both status bar and floating header
            // even when only 1 message; reverseLayout=true opens directly at latest message.
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                LazyColumn(
                    state = listState,
                    reverseLayout = true,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = { clearTextSelection() })
                        },
                    contentPadding = PaddingValues(
                        start = MausDimens.ScreenHorizontal,
                        end = MausDimens.ScreenHorizontal,
                        top = statusBarTop + MausDimens.ChatListTopClearance,
                        bottom = MausDimens.ChatListBottomClearance
                    ),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    if (bot.isRunning()) {
                        item(key = "typing_indicator") {
                            TypingIndicatorBubble(
                                bot = bot,
                                baseUrl = uiState.activeConnection?.baseUrl,
                                authToken = uiState.activeConnection?.token,
                                botBubbleColor = botBubbleColor,
                                dotColor = secondaryText
                            )
                        }
                    }

                    if (liveSteps.isNotEmpty()) {
                        item(key = "live_steps_timeline") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                            ) {
                                ExecutionTimelineCard(
                                    item = buildLiveTimelineItem(threadId, liveSteps),
                                    containerColor = botBubbleColor,
                                    primaryText = primaryText,
                                    secondaryText = secondaryText
                                )
                            }
                        }
                    }

                itemsIndexed(reversedFeedItems, key = { index, item -> "${item.itemKey}_$index" }) { index, feedItem ->
                    val olderItem = reversedFeedItems.getOrNull(index + 1)
                    val newerItem = reversedFeedItems.getOrNull(index - 1)
                    val olderAt = olderItem?.timestamp ?: 0L
                    val curAt = feedItem.timestamp
                    val showDateHeader = curAt > 0L &&
                        (index == reversedFeedItems.lastIndex || curAt - olderAt > 15 * 60_000L)

                    when (feedItem) {
                        is ChatFeedItem.ExecutionTimelineItem -> {
                            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                if (showDateHeader) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = formatChatTimestamp(curAt),
                                            color = secondaryText,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                                ExecutionTimelineCard(
                                    item = feedItem,
                                    containerColor = botBubbleColor,
                                    primaryText = primaryText,
                                    secondaryText = secondaryText
                                )
                            }
                        }

                        is ChatFeedItem.SingleMessage -> {
                            val msg = feedItem.message
                            val olderMsg = (olderItem as? ChatFeedItem.SingleMessage)?.message
                            val newerMsg = (newerItem as? ChatFeedItem.SingleMessage)?.message

                            val groupWithPrev = !showDateHeader &&
                                olderMsg != null &&
                                olderMsg.role == msg.role &&
                                olderMsg.kind == "text" &&
                                msg.kind == "text" &&
                                (curAt - (olderMsg.at ?: 0L)) in 0L..120_000L

                            val groupWithNext = newerMsg != null &&
                                newerMsg.role == msg.role &&
                                newerMsg.kind == "text" &&
                                msg.kind == "text" &&
                                ((newerMsg.at ?: 0L) - curAt) in 0L..120_000L

                            val bottomTurnGap = if (!groupWithNext) 7.dp else 0.dp
                            val bubbleShape = resolveGroupedBubbleShape(
                                isUser = msg.role == "user",
                                groupWithPrev = groupWithPrev,
                                groupWithNext = groupWithNext
                            )

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = bottomTurnGap)
                            ) {
                                if (showDateHeader) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = formatChatTimestamp(curAt),
                                            color = secondaryText,
                                            fontSize = 12.sp
                                        )
                                    }
                                }

                                MessageItemRow(
                                    msg = msg,
                                    currentBotId = bot.id,
                                    isHighlighted = highlightedMessageId == msg.id,
                                    selectionClearTick = selectionClearTick,
                                    isFreeSelecting = freeSelectMessageId == msg.id,
                                    onExitFreeSelect = { clearTextSelection() },
                                    bubbleShape = bubbleShape,
                                    maxBubbleWidth = maxBubbleWidth,
                                    botBubbleColor = botBubbleColor,
                                    userBubbleColor = userBubbleColor,
                                    primaryText = primaryText,
                                    secondaryText = secondaryText,
                                    userTextColor = userTextColor,
                                    borderColor = borderColor,
                                    activeConnection = uiState.activeConnection,
                                    buildAttachmentUrl = buildAttachmentUrl,
                                    isSpeaking = speakingMessageId == msg.id,
                                    onStopSpeak = { voiceManager.stopSpeaking() },
                                    onRetryFailed = {
                                        performMausHaptic(view, hapticsEnabled, heavy = false)
                                        scope.launch {
                                            onRetryFailedMessage(msg).onFailure {
                                                Toast.makeText(context, "重发失败：${it.message}", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    onDeleteFailed = {
                                        performMausHaptic(view, hapticsEnabled, heavy = false)
                                        onDeleteFailedMessage(msg.id)
                                    },
                                    onOpenMessageMenu = { anchor ->
                                        clearTextSelection()
                                        if (msg.kind != "activity" && !msg.isDigestMessage() && msg.card == null) {
                                            longPressAnchor = anchor
                                            longPressedMessage = msg
                                        }
                                    },
                                    onTapReaction = { emoji ->
                                        performMausHaptic(view, hapticsEnabled, heavy = false)
                                        scope.launch {
                                            onToggleReaction(msg.id, emoji).onFailure {
                                                Toast.makeText(context, it.message ?: "表情失败", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    onApproveCard = { allow, always ->
                                        performMausHaptic(view, hapticsEnabled, heavy = false)
                                        scope.launch {
                                            onApproveCard(msg, allow, always).onFailure {
                                                Toast.makeText(context, "审批失败：${it.message}", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    onAnswerQuestion = { ans ->
                                        performMausHaptic(view, hapticsEnabled, heavy = false)
                                        scope.launch {
                                            onAnswerQuestion(msg, ans).onFailure {
                                                Toast.makeText(context, "提交回答失败：${it.message}", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                if (reversedFeedItems.isNotEmpty()) {
                    item(key = "history_loader_top") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                isLoadingOlder -> {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        CircularProgressIndicator(strokeWidth = 1.6.dp, color = secondaryText, modifier = Modifier.size(14.dp))
                                        Text("加载更早消息...", color = secondaryText, fontSize = 12.sp)
                                    }
                                }
                                loadOlderFailed -> {
                                    val detail = loadOlderErrorDetail
                                    Text(
                                        text = if (detail != null) {
                                            "加载失败（$detail），点此重试"
                                        } else {
                                            "加载更早消息失败，点此重试"
                                        },
                                        color = MausColors.AccentRed,
                                        fontSize = 12.sp,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(MausDimens.RadiusPill))
                                            .clickable {
                                                loadOlderFailed = false
                                                loadOlderErrorDetail = null
                                                scope.launch {
                                                    val res = onLoadOlder()
                                                    loadOlderFailed = res.isFailure
                                                    loadOlderErrorDetail = res.exceptionOrNull()?.message
                                                        ?.trim()
                                                        ?.takeIf { it.isNotBlank() }
                                                        ?.take(48)
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }
                                hasMoreHistory -> {
                                    Text(
                                        text = "上滑或点此加载更早消息",
                                        color = secondaryText,
                                        fontSize = 12.sp,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(MausDimens.RadiusPill))
                                            .clickable {
                                                loadOlderFailed = false
                                                loadOlderErrorDetail = null
                                                scope.launch {
                                                    val res = onLoadOlder()
                                                    loadOlderFailed = res.isFailure
                                                    loadOlderErrorDetail = res.exceptionOrNull()?.message
                                                        ?.trim()
                                                        ?.takeIf { it.isNotBlank() }
                                                        ?.take(48)
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }
                                else -> {
                                    Text("已加载全部历史消息", color = secondaryText.copy(alpha = 0.65f), fontSize = 11.5.sp)
                                }
                            }
                        }
                    }
                }
                }

                // Floating scroll-to-bottom button
                ScrollToBottomFab(
                    visible = showScrollToBottom,
                    surfaceColor = surfaceColor,
                    borderColor = borderColor,
                    primaryText = primaryText,
                    onClick = {
                        performMausHaptic(view, hapticsEnabled, heavy = false)
                        scope.launch { listState.animateScrollToItem(0) }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = MausDimens.ScreenHorizontal, bottom = 10.dp)
                )
            }

            // Pending attachment chips + uploading indicator
            AnimatedVisibility(visible = pendingAttachments.isNotEmpty() || isUploadingAttachment) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = MausDimens.ScreenHorizontal, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isUploadingAttachment) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(MausDimens.RadiusItem))
                                .background(botBubbleColor)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = primaryText,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("正在上传...", fontSize = 12.sp, color = secondaryText)
                        }
                    }
                    pendingAttachments.forEach { att ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(MausDimens.RadiusItem))
                                .background(botBubbleColor)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (att.kind == "image") Icons.Rounded.Image else Icons.Rounded.Description,
                                contentDescription = null,
                                tint = primaryText,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = att.name ?: if (att.kind == "image") "图片" else "文件",
                                fontSize = 12.sp,
                                color = primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 150.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "移除附件",
                                tint = secondaryText,
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable { pendingAttachments = pendingAttachments - att }
                            )
                        }
                    }
                }
            }

            // Bottom Floating Capsule Composer (Grok Bot style)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MausDimens.ScreenHorizontal, vertical = MausDimens.TopBarVerticalPadding),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .onGloballyPositioned { coords ->
                                val r = coords.boundsInWindow()
                                val rect = IntRect(r.left.roundToInt(), r.top.roundToInt(), r.right.roundToInt(), r.bottom.roundToInt())
                                if (rect != attachmentButtonBounds) attachmentButtonBounds = rect
                            }
                            .pressScaleClickable(enabled = !isUploadingAttachment) {
                                showAttachmentMenu = true
                            }
                            .clip(CircleShape)
                            .background(botBubbleColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "添加照片或文件",
                            tint = primaryText,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    if (showAttachmentMenu) {
                        AnchoredDropPopup(
                            anchorBounds = attachmentButtonBounds,
                            onDismiss = { showAttachmentMenu = false },
                            preferUpward = true,
                            horizontalAlign = AnchorHorizontalAlign.START,
                            menuWidth = 172.dp,
                            actions = listOf(
                                FloatingMenuAction(
                                    icon = Icons.Outlined.Image,
                                    label = "选择照片",
                                    onClick = {
                                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    }
                                ),
                                FloatingMenuAction(
                                    icon = Icons.Outlined.AttachFile,
                                    label = "选择文件",
                                    onClick = {
                                        filePicker.launch(arrayOf("*/*"))
                                    }
                                )
                            )
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(MausDimens.RadiusPill))
                        .background(botBubbleColor)
                        .then(
                            if (isListening) Modifier.border(1.dp, MausColors.AccentRed.copy(alpha = 0.7f), RoundedCornerShape(MausDimens.RadiusPill))
                            else Modifier
                        )
                        .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 6.dp)
                    ) {
                        if (inputText.isEmpty()) {
                            Text(
                                text = if (isListening) "正在听你说..." else "问问 ${bot.name}",
                                color = if (isListening) MausColors.AccentRed else secondaryText,
                                fontSize = 15.5.sp
                            )
                        }
                        BasicTextField(
                            value = inputText,
                            onValueChange = { updateDraftInput(it) },
                            maxLines = 5,
                            textStyle = TextStyle(
                                color = primaryText,
                                fontSize = 15.5.sp,
                                lineHeight = 20.sp
                            ),
                            cursorBrush = SolidColor(primaryText),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    val canSend = inputText.isNotBlank() || pendingAttachments.isNotEmpty()
                    val trailingMode = when {
                        bot.isRunning() && !canSend -> ComposerTrailingMode.STOP
                        canSend && !isListening -> ComposerTrailingMode.SEND
                        isListening -> ComposerTrailingMode.LISTENING
                        else -> ComposerTrailingMode.MIC
                    }

                    AnimatedContent(
                        targetState = trailingMode,
                        transitionSpec = {
                            (fadeIn(tween(180)) + scaleIn(initialScale = 0.78f, animationSpec = MausMotion.ButtonSpring))
                                .togetherWith(fadeOut(tween(130)) + scaleOut(targetScale = 0.78f, animationSpec = tween(130)))
                        },
                        label = "composer_trailing_btn"
                    ) { mode ->
                        when (mode) {
                            ComposerTrailingMode.STOP -> {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .pressScaleClickable {
                                            performMausHaptic(view, hapticsEnabled, heavy = false)
                                            scope.launch { onInterrupt() }
                                        }
                                        .clip(CircleShape)
                                        .background(primaryText),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Stop,
                                        contentDescription = "停止当前回复",
                                        tint = surfaceColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            ComposerTrailingMode.SEND -> {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .pressScaleClickable {
                                            val textToSend = inputText.trim()
                                            val atts = pendingAttachments
                                            if (textToSend.isEmpty() && atts.isEmpty()) return@pressScaleClickable
                                            performMausHaptic(view, hapticsEnabled, heavy = false)
                                            updateDraftInput("")
                                            pendingAttachments = emptyList()
                                            scope.launch {
                                                onSendMessage(textToSend, atts).onFailure {
                                                    Toast.makeText(context, "发送失败：${it.message}", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        }
                                        .clip(CircleShape)
                                        .background(primaryText),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowUpward,
                                        contentDescription = "发送消息",
                                        tint = surfaceColor,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                            ComposerTrailingMode.LISTENING -> {
                                val pulse = rememberInfiniteTransition(label = "mic_pulse")
                                val micScale by pulse.animateFloat(
                                    initialValue = 0.92f,
                                    targetValue = 1.08f,
                                    animationSpec = infiniteRepeatable(
                                        animation = tween(550, easing = FastOutSlowInEasing),
                                        repeatMode = RepeatMode.Reverse
                                    ),
                                    label = "mic_scale"
                                )
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .graphicsLayer {
                                            val boost = (micRms / 15f).coerceIn(0f, 0.14f)
                                            scaleX = micScale + boost
                                            scaleY = micScale + boost
                                        }
                                        .clip(CircleShape)
                                        .background(MausColors.AccentRed)
                                        .clickable { beginDictation() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Stop,
                                        contentDescription = "结束语音输入",
                                        tint = Color.White,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                            ComposerTrailingMode.MIC -> {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .pressScaleClickable {
                                            val granted = ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.RECORD_AUDIO
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (granted) {
                                                beginDictation()
                                            } else {
                                                audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            }
                                        }
                                        .clip(CircleShape)
                                        .background(botBubbleColor.copy(alpha = 0.7f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Mic,
                                        contentDescription = "语音输入",
                                        tint = secondaryText,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Translucent Flat Capsule Top Bar with seamless 6-stop smooth fade backdrop
        val isDarkHeader = isMausDarkTheme()
        val headerPillBg = if (isDarkHeader) Color(0xFF18181E).copy(alpha = 0.76f) else Color.White.copy(alpha = 0.78f)
        val headerPillBorder = if (isDarkHeader) Color(0x24FFFFFF) else Color(0x18000000)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to surfaceColor.copy(alpha = 0.96f),
                            0.32f to surfaceColor.copy(alpha = 0.86f),
                            0.56f to surfaceColor.copy(alpha = 0.56f),
                            0.76f to surfaceColor.copy(alpha = 0.24f),
                            0.90f to surfaceColor.copy(alpha = 0.06f),
                            1.00f to Color.Transparent
                        )
                    )
                )
                .statusBarsPadding()
                .padding(horizontal = MausDimens.ScreenHorizontal)
                .padding(top = MausDimens.TopBarVerticalPadding, bottom = 34.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = headerPillBg,
                    border = BorderStroke(0.5.dp, headerPillBorder),
                    shadowElevation = 0.dp,
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .size(MausDimens.TopFloatingBarHeight)
                        .pressScaleClickable {
                            clearTextSelection()
                            onBack()
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = "返回列表",
                            tint = primaryText,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                // Center Bot + Session Capsule (constrained with weight(1f) so right button never disappears)
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    val allTasks = remember(bot) { bot.allTasksSorted() }
                    val currentTask = allTasks.firstOrNull { it.threadId == threadId }
                    val sessionSubtitle = currentTask?.takeIf { allTasks.size > 1 }?.displayTitle()

                    Surface(
                        shape = CircleShape,
                        color = headerPillBg,
                        border = BorderStroke(0.5.dp, headerPillBorder),
                        shadowElevation = 0.dp,
                        tonalElevation = 0.dp,
                        modifier = Modifier
                            .height(MausDimens.TopFloatingBarHeight)
                            .onGloballyPositioned { coords ->
                                val r = coords.boundsInWindow()
                                val rect = IntRect(r.left.roundToInt(), r.top.roundToInt(), r.right.roundToInt(), r.bottom.roundToInt())
                                if (rect != centerPillBounds) centerPillBounds = rect
                            }
                            .pressScaleClickable {
                                clearTextSelection()
                                showSessionMenu = true
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BotMascotAvatar(
                                bot = bot,
                                size = 24.dp,
                                baseUrl = uiState.activeConnection?.baseUrl,
                                authToken = uiState.activeConnection?.token,
                                isAlerting = uiState.pendingApprovals.any { it.botId == bot.id }
                            )
                            Spacer(modifier = Modifier.width(7.dp))
                            Column(
                                modifier = Modifier.weight(1f, fill = false),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = bot.name,
                                    color = primaryText,
                                    fontSize = if (sessionSubtitle != null) 13.5.sp else 15.sp,
                                    lineHeight = if (sessionSubtitle != null) 16.sp else 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!sessionSubtitle.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(1.dp))
                                    Text(
                                        text = sessionSubtitle,
                                        color = secondaryText,
                                        fontSize = 11.sp,
                                        lineHeight = 13.sp,
                                        style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (bot.isRunning()) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(MausColors.AccentGreen)
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "切换会话",
                                tint = secondaryText,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }

                    if (showSessionMenu) {
                        val sessionActions = buildList {
                            allTasks.forEach { task ->
                                val tag = task.sourceTag()
                                val unreadNote = if (task.unread == true) "未读" else null
                                val sub = listOfNotNull(tag, unreadNote).joinToString(" · ").ifBlank { null }
                                add(
                                    FloatingMenuAction(
                                        icon = Icons.Outlined.Forum,
                                        label = task.displayTitle(),
                                        subtitle = sub,
                                        trailingChecked = task.threadId == threadId,
                                        onClick = {
                                            if (task.threadId != threadId) {
                                                onSelectThread(task.threadId)
                                            }
                                        }
                                    )
                                )
                            }
                            add(
                                FloatingMenuAction(
                                    icon = Icons.Outlined.AddComment,
                                    label = "新建独立会话",
                                    sectionHeader = "操作",
                                    onClick = {
                                        scope.launch {
                                            onCreateThread().onFailure {
                                                Toast.makeText(context, "新建会话失败：${it.message}", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                )
                            )
                        }
                        AnchoredDropPopup(
                            anchorBounds = centerPillBounds,
                            onDismiss = { showSessionMenu = false },
                            preferUpward = false,
                            horizontalAlign = AnchorHorizontalAlign.CENTER,
                            menuWidth = 240.dp,
                            maxMenuHeight = 340.dp,
                            headerTitle = "${bot.name} · 切换会话",
                            actions = sessionActions
                        )
                    }
                }

                // Right Overflow Menu & Model Switcher (now anchored cleanly at END)
                Box {
                    Surface(
                        shape = CircleShape,
                        color = headerPillBg,
                        border = BorderStroke(0.5.dp, headerPillBorder),
                        shadowElevation = 0.dp,
                        tonalElevation = 0.dp,
                        modifier = Modifier
                            .size(MausDimens.TopFloatingBarHeight)
                            .onGloballyPositioned { coords ->
                                val r = coords.boundsInWindow()
                                val rect = IntRect(r.left.roundToInt(), r.top.roundToInt(), r.right.roundToInt(), r.bottom.roundToInt())
                                if (rect != overflowButtonBounds) overflowButtonBounds = rect
                            }
                            .pressScaleClickable {
                                clearTextSelection()
                                showOverflowMenu = true
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.MoreHoriz,
                                contentDescription = "更多操作",
                                tint = primaryText,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    if (showOverflowMenu) {
                        val currentModelSel = bot.tasks?.firstOrNull { it.threadId == threadId }?.modelSelection
                            ?: bot.modelSelection
                        val currentModelName = uiState.availableModels.firstOrNull {
                            it.model == currentModelSel?.model &&
                                (currentModelSel.instanceId.isNullOrBlank() || it.instanceId == currentModelSel.instanceId)
                        }?.label ?: currentModelSel?.label ?: currentModelSel?.model

                        AnchoredDropPopup(
                            anchorBounds = overflowButtonBounds,
                            onDismiss = { showOverflowMenu = false },
                            preferUpward = false,
                            horizontalAlign = AnchorHorizontalAlign.END,
                            menuWidth = 208.dp,
                            actions = listOf(
                                FloatingMenuAction(
                                    icon = Icons.Outlined.AutoAwesome,
                                    label = "切换模型",
                                    subtitle = currentModelName?.takeIf { it.isNotBlank() },
                                    onClick = { showModelMenu = true }
                                ),
                                FloatingMenuAction(
                                    icon = Icons.Outlined.AddComment,
                                    label = "新建会话",
                                    onClick = {
                                        scope.launch {
                                            onCreateThread().onSuccess { newTid ->
                                                if (!newTid.isNullOrBlank()) {
                                                    Toast.makeText(context, "已创建并切换到新会话", Toast.LENGTH_SHORT).show()
                                                }
                                            }.onFailure {
                                                Toast.makeText(context, "新建会话失败：${it.message}", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                ),
                                FloatingMenuAction(
                                    icon = Icons.Outlined.Search,
                                    label = "搜索聊天记录",
                                    onClick = onOpenThreadSearch
                                ),
                                FloatingMenuAction(
                                    icon = Icons.Outlined.Tune,
                                    label = "机器人设置",
                                    onClick = onOpenBotSettings
                                ),
                                FloatingMenuAction(
                                    icon = Icons.Outlined.PushPin,
                                    label = if (bot.pinned == true) "取消置顶" else "置顶到首页",
                                    onClick = onTogglePin
                                ),
                                FloatingMenuAction(
                                    icon = if (uiState.hideToolLogs) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                                    label = if (uiState.hideToolLogs) "显示工具日志" else "隐藏工具日志",
                                    onClick = onToggleHideTools
                                ),
                                FloatingMenuAction(
                                    icon = if (uiState.autoSpeakReplies) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                                    label = if (uiState.autoSpeakReplies) "关闭自动朗读" else "开启自动朗读",
                                    onClick = onToggleAutoSpeak
                                )
                            )
                        )
                    }

                    if (showModelMenu) {
                        val currentThreadModel = bot.tasks?.firstOrNull { it.threadId == threadId }?.modelSelection
                            ?: bot.modelSelection
                        val (pinnedSelected, remainingModels) = orderModelsWithSelectedFirst(
                            uiState.availableModels,
                            currentThreadModel
                        )
                        val modelActions = when {
                            isLoadingModels -> listOf(
                                FloatingMenuAction(
                                    icon = Icons.Outlined.Refresh,
                                    label = "正在加载模型...",
                                    tint = secondaryText,
                                    onClick = {}
                                )
                            )
                            pinnedSelected == null && remainingModels.isEmpty() -> listOf(
                                FloatingMenuAction(
                                    icon = Icons.Outlined.Refresh,
                                    label = "暂无可选模型",
                                    subtitle = "点此重新拉取模型列表",
                                    tint = secondaryText,
                                    onClick = {
                                        scope.launch {
                                            isLoadingModels = true
                                            val loaded = runCatching { onRefreshModels() }.getOrDefault(emptyList())
                                            isLoadingModels = false
                                            if (loaded.isNotEmpty()) {
                                                showModelMenu = true
                                            } else {
                                                Toast.makeText(context, "服务端暂未返回可用模型", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                )
                            )
                            else -> buildList {
                                if (pinnedSelected != null) {
                                    add(
                                        FloatingMenuAction(
                                            icon = null,
                                            label = pinnedSelected.label.ifBlank { pinnedSelected.model },
                                            subtitle = pinnedSelected.effectiveCategory(),
                                            trailingChecked = true,
                                            sectionHeader = "当前使用",
                                            onClick = {
                                                scope.launch {
                                                    onSelectModel(pinnedSelected).onFailure {
                                                        Toast.makeText(context, "切换失败：${it.message}", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            }
                                        )
                                    )
                                }
                                var lastCategory: String? = null
                                remainingModels.forEach { option ->
                                    val category = option.effectiveCategory()
                                    val header = if (category != lastCategory) {
                                        lastCategory = category
                                        if (option.available) category else "$category（未就绪）"
                                    } else null
                                    add(
                                        FloatingMenuAction(
                                            icon = null,
                                            label = option.label.ifBlank { option.model },
                                            subtitle = if (!option.available) "当前引擎不可用" else if (option.isDefault) "默认推荐" else null,
                                            tint = if (option.available) null else secondaryText.copy(alpha = 0.65f),
                                            trailingChecked = false,
                                            sectionHeader = header,
                                            onClick = {
                                                scope.launch {
                                                    onSelectModel(option).onSuccess {
                                                        Toast.makeText(context, "已切换至 ${option.label.ifBlank { option.model }}", Toast.LENGTH_SHORT).show()
                                                    }.onFailure {
                                                        Toast.makeText(context, "切换失败：${it.message}", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            }
                                        )
                                    )
                                }
                            }
                        }
                        AnchoredDropPopup(
                            anchorBounds = overflowButtonBounds,
                            onDismiss = { showModelMenu = false },
                            preferUpward = false,
                            horizontalAlign = AnchorHorizontalAlign.END,
                            menuWidth = 246.dp,
                            maxMenuHeight = 360.dp,
                            headerTitle = "切换模型",
                            actions = modelActions
                        )
                    }
                }
            }

            // Offline / Disconnected Connection Banner right below top bar
            val showOfflineBanner = uiState.activeConnection != null &&
                !uiState.activeConnection.isDemo &&
                (uiState.connectionState == ConnectionState.DISCONNECTED ||
                    uiState.connectionState == ConnectionState.ERROR)
            AnimatedVisibility(visible = showOfflineBanner) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(MausDimens.RadiusPill))
                        .background(MausColors.AccentRed.copy(alpha = 0.14f))
                        .clickable {
                            scope.launch {
                                onReconnect().onFailure {
                                    Toast.makeText(context, "重连失败：${it.message}", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = uiState.statusMessage,
                        color = MausColors.AccentRed,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "点此重连",
                        color = MausColors.AccentRed,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }

    // Finger-following Message Reaction & Vertical Action Menu (in-place SelectionContainer supported directly on bubble)
    val targetMsg = longPressedMessage
    if (targetMsg != null) {
        val myReaction = targetMsg.reactions?.firstOrNull { it.by == "user" }?.emoji
        val copyableText = sanitizeMessageText(targetMsg.fallbackDisplayText()).trim()
        AnchoredMessageReactionMenu(
            anchorOffset = longPressAnchor,
            myReaction = myReaction,
            copyableText = copyableText,
            isBotMessage = targetMsg.role == "bot",
            isSpeakingThis = speakingMessageId == targetMsg.id,
            onDismiss = { longPressedMessage = null },
            onSelectEmoji = { emoji ->
                scope.launch {
                    onToggleReaction(targetMsg.id, emoji).onFailure {
                        Toast.makeText(context, it.message ?: "表情失败", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onFreeCopy = {
                freeSelectMessageId = targetMsg.id
            },
            onCopy = {
                clipboard.setText(AnnotatedString(copyableText))
                Toast.makeText(context, "已复制全文", Toast.LENGTH_SHORT).show()
            },
            onQuoteReply = {
                val preview = stripMarkdownForPreview(copyableText)
                val snippet = preview.take(40)
                val suffix = if (preview.length > 40) "..." else ""
                val prefix = "> $snippet$suffix\n"
                updateDraftInput(if (inputText.isBlank()) prefix else "$prefix${inputText.trimStart()}")
            },
            onToggleSpeak = {
                voiceManager.speak(
                    messageId = targetMsg.id,
                    markdownText = copyableText,
                    botVoiceId = bot.voice,
                    connection = uiState.activeConnection,
                    preferComputerVoice = uiState.preferComputerVoice
                )
            }
        )
    }
}

@Composable
private fun TypingIndicatorBubble(
    bot: WireBot,
    baseUrl: String?,
    authToken: String?,
    botBubbleColor: Color,
    dotColor: Color
) {
    val transition = rememberInfiniteTransition(label = "typing_dots")
    Row(
        modifier = Modifier
            .padding(top = 6.dp, bottom = 6.dp)
            .clip(RoundedCornerShape(MausDimens.BubbleCorner))
            .background(botBubbleColor)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BotMascotAvatar(
            bot = bot,
            size = 22.dp,
            baseUrl = baseUrl,
            authToken = authToken,
            forceThinking = true
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(3) { idx ->
                val offsetY by transition.animateFloat(
                    initialValue = 0f,
                    targetValue = -4f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(420, delayMillis = idx * 120, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "dot_$idx"
                )
                Box(
                    modifier = Modifier
                        .size(6.5.dp)
                        .graphicsLayer { translationY = offsetY }
                        .clip(CircleShape)
                        .background(dotColor.copy(alpha = 0.72f))
                )
            }
        }
    }
}

@Composable
private fun MessageItemRow(
    msg: WireMessage,
    currentBotId: String,
    isHighlighted: Boolean,
    selectionClearTick: Int,
    isFreeSelecting: Boolean,
    onExitFreeSelect: () -> Unit,
    bubbleShape: Shape,
    maxBubbleWidth: Dp,
    botBubbleColor: Color,
    userBubbleColor: Color,
    primaryText: Color,
    secondaryText: Color,
    userTextColor: Color,
    borderColor: Color,
    activeConnection: ServerConnection?,
    buildAttachmentUrl: (String) -> String?,
    isSpeaking: Boolean,
    onStopSpeak: () -> Unit,
    onRetryFailed: () -> Unit,
    onDeleteFailed: () -> Unit,
    onOpenMessageMenu: (IntOffset) -> Unit,
    onTapReaction: (String) -> Unit,
    onApproveCard: (allow: Boolean, alwaysAllow: Boolean) -> Unit,
    onAnswerQuestion: (String) -> Unit
) {
    val context = LocalContext.current
    val isUser = msg.role == "user"

    if (msg.card != null) {
        ApprovalOrQuestionCard(
            card = msg.card,
            primaryText = primaryText,
            secondaryText = secondaryText,
            userBubbleColor = userBubbleColor,
            userTextColor = userTextColor,
            onApprove = onApproveCard,
            onAnswer = onAnswerQuestion
        )
        return
    }

    if (msg.kind == "activity") {
        val rawLabel = msg.tool?.label ?: msg.tool?.name ?: msg.text.orEmpty()
        val label = stripMarkdownForPreview(rawLabel)
        val detail = msg.tool?.detail?.let { stripMarkdownForPreview(it) }.orEmpty()
        val isRunningTool = msg.tool?.status.equals("running", ignoreCase = true) ||
            msg.tool?.state.equals("running", ignoreCase = true)
        if (label.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(MausDimens.RadiusItem))
                        .background(botBubbleColor.copy(alpha = 0.72f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isRunningTool) {
                        CircularProgressIndicator(
                            strokeWidth = 1.6.dp,
                            color = secondaryText,
                            modifier = Modifier.size(12.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Build,
                            contentDescription = null,
                            tint = secondaryText,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (detail.isNotBlank() && detail != label) "$label · $detail" else label,
                        color = secondaryText,
                        fontSize = 12.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        return
    }

    if (msg.isDigestMessage()) {
        val summary = extractDigestToolSummary(msg.text.orEmpty())
        if (summary.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(MausDimens.RadiusItem))
                        .background(botBubbleColor.copy(alpha = 0.72f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Build,
                        contentDescription = null,
                        tint = secondaryText,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = summary,
                        color = secondaryText,
                        fontSize = 12.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        return
    }

    val bodyText = sanitizeMessageText(msg.fallbackDisplayText()).trim()
    val attachments = msg.attachments.orEmpty()
    if (bodyText.isEmpty() && attachments.isEmpty()) return

    val senderBadge = if (!isUser && !msg.from?.name.isNullOrBlank() && msg.from?.botId != currentBotId) {
        msg.from?.name?.trim().orEmpty()
    } else ""

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Column(
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
            modifier = Modifier.widthIn(max = maxBubbleWidth)
        ) {
            if (senderBadge.isNotEmpty()) {
                Text(
                    text = senderBadge,
                    color = secondaryText,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 4.dp, bottom = 3.dp)
                )
            }

            if (attachments.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    attachments.forEach { att ->
                        val attachmentUrl = att.path?.takeIf { it.isNotBlank() }?.let { buildAttachmentUrl(it) }
                        val openAttachment: () -> Unit = {
                            val targetUrl = attachmentUrl ?: att.path?.takeIf {
                                it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
                            }
                            if (!targetUrl.isNullOrBlank()) {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
                                }.onFailure {
                                    Toast.makeText(context, "无法打开附件链接", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                Toast.makeText(context, att.name ?: "附件已保存", Toast.LENGTH_SHORT).show()
                            }
                        }

                        if (att.kind == "image" && attachmentUrl != null && activeConnection != null) {
                            val req = ImageRequest.Builder(context)
                                .data(attachmentUrl)
                                .addHeader("Authorization", "Bearer ${activeConnection.token}")
                                .crossfade(true)
                                .build()
                            AsyncImage(
                                model = req,
                                contentDescription = att.name ?: "图片附件",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .widthIn(max = 240.dp)
                                    .height(170.dp)
                                    .clip(RoundedCornerShape(MausDimens.RadiusContainer))
                                    .background(botBubbleColor)
                                    .fingerLongPressClickable(onClick = openAttachment, onLongPress = onOpenMessageMenu)
                            )
                        } else if (att.kind == "audio") {
                            val durLabel = att.durationMs?.takeIf { it > 0L }?.let { ms ->
                                val sec = ((ms + 500L) / 1000L).coerceAtLeast(1L)
                                if (sec >= 60L) "${sec / 60}m ${sec % 60}s" else "${sec}s"
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(MausDimens.RadiusItem))
                                    .background(if (isUser) userBubbleColor.copy(alpha = 0.88f) else botBubbleColor)
                                    .fingerLongPressClickable(onClick = openAttachment, onLongPress = onOpenMessageMenu)
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = if (isUser) userTextColor else primaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = att.name?.takeIf { it.isNotBlank() } ?: "语音消息",
                                    color = if (isUser) userTextColor else primaryText,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (!durLabel.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = durLabel,
                                        color = if (isUser) userTextColor.copy(alpha = 0.78f) else secondaryText,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        } else if (att.kind == "file") {
                            val parts = (att.name ?: "文档附件").split("·")
                            val titleText = parts.first().trim()
                            val subText = parts.getOrNull(1)?.trim()
                                ?: att.path?.takeIf { it.isNotBlank() }
                                ?: ""
                            Row(
                                modifier = Modifier
                                    .widthIn(max = maxBubbleWidth)
                                    .clip(RoundedCornerShape(MausDimens.CardCorner))
                                    .background(if (isUser) userBubbleColor.copy(alpha = 0.88f) else botBubbleColor)
                                    .fingerLongPressClickable(onClick = openAttachment, onLongPress = onOpenMessageMenu)
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(MausDimens.RadiusSmall))
                                        .background(
                                            if (isUser) userTextColor.copy(alpha = 0.14f)
                                            else Color(0xFFF5B700).copy(alpha = 0.16f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Description,
                                        contentDescription = null,
                                        tint = if (isUser) userTextColor else Color(0xFFD99B00),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = titleText,
                                        color = if (isUser) userTextColor else primaryText,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (subText.isNotBlank()) {
                                        Text(
                                            text = subText,
                                            color = if (isUser) userTextColor.copy(alpha = 0.75f) else secondaryText,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(MausDimens.RadiusItem))
                                    .background(if (isUser) userBubbleColor.copy(alpha = 0.88f) else botBubbleColor)
                                    .fingerLongPressClickable(onClick = openAttachment, onLongPress = onOpenMessageMenu)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (att.kind == "image") Icons.Rounded.Image else Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = if (isUser) userTextColor else primaryText,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = att.name ?: if (att.kind == "image") "图片附件" else "文件附件",
                                    color = if (isUser) userTextColor else primaryText,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                if (bodyText.isNotBlank()) Spacer(modifier = Modifier.height(6.dp))
            }

            if (bodyText.isNotBlank()) {
                val bubbleModifier = Modifier
                    .clip(bubbleShape)
                    .background(if (isUser) userBubbleColor else botBubbleColor)
                    .let { mod ->
                        if (isHighlighted) {
                            mod.border(
                                width = 1.6.dp,
                                color = MausColors.AccentBlue,
                                shape = bubbleShape
                            )
                        } else if (isFreeSelecting) {
                            mod.border(
                                width = 1.2.dp,
                                color = if (isUser) userTextColor.copy(alpha = 0.48f) else primaryText.copy(alpha = 0.30f),
                                shape = bubbleShape
                            )
                        } else {
                            mod.fingerLongPressClickable(
                                onClick = onExitFreeSelect,
                                onLongPress = onOpenMessageMenu
                            )
                        }
                    }
                    .padding(horizontal = 15.dp, vertical = 10.dp)

                Box(modifier = bubbleModifier) {
                    if (isFreeSelecting) {
                        key(selectionClearTick) {
                            SelectionContainer {
                                SimpleMarkdownText(
                                    markdown = bodyText,
                                    textColor = if (isUser) userTextColor else primaryText,
                                    isUserBubble = isUser
                                )
                            }
                        }
                    } else {
                        SimpleMarkdownText(
                            markdown = bodyText,
                            textColor = if (isUser) userTextColor else primaryText,
                            isUserBubble = isUser
                        )
                    }
                }

                if (isFreeSelecting) {
                    Text(
                        text = "自由复制模式 · 长按拖选片段，点空白处退出",
                        color = secondaryText,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .padding(top = 4.dp, start = 4.dp, end = 4.dp)
                            .clickable(onClick = onExitFreeSelect)
                    )
                }
            }

            if (!msg.reactions.isNullOrEmpty()) {
                ReactionPillsRow(
                    reactions = msg.reactions,
                    botBubbleColor = botBubbleColor,
                    borderColor = borderColor,
                    primaryText = primaryText,
                    onTapReaction = onTapReaction
                )
            }

            if (!isUser && isSpeaking) {
                Row(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clip(RoundedCornerShape(MausDimens.RadiusPill))
                        .background(MausColors.AccentGreen.copy(alpha = 0.12f))
                        .clickable(onClick = onStopSpeak)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = "停止朗读",
                        tint = MausColors.AccentGreen,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "朗读中 · 点此停止",
                        color = MausColors.AccentGreen,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            if (isUser && (msg.localPending || msg.localFailed)) {
                if (msg.localFailed) {
                    Row(
                        modifier = Modifier.padding(top = 4.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(MausDimens.RadiusPill))
                                .background(MausColors.AccentRed.copy(alpha = 0.12f))
                                .clickable(onClick = onRetryFailed)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MausColors.AccentRed,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "发送失败 · 点此重发",
                                color = MausColors.AccentRed,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(MausDimens.RadiusPill))
                                .background(botBubbleColor)
                                .clickable(onClick = onDeleteFailed)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "删除",
                                color = secondaryText,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                } else {
                    Text(
                        text = "发送中...",
                        color = secondaryText,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 3.dp, end = 6.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReactionPillsRow(
    reactions: List<MessageReaction>,
    botBubbleColor: Color,
    borderColor: Color,
    primaryText: Color,
    onTapReaction: (String) -> Unit
) {
    val grouped = remember(reactions) {
        reactions.groupBy { it.emoji }.map { (emoji, list) ->
            Triple(emoji, list.size, list.any { it.by == "user" })
        }
    }
    FlowRow(
        modifier = Modifier.padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        grouped.forEach { (emoji, count, byMe) ->
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(MausDimens.RadiusPill))
                    .background(if (byMe) botBubbleColor else MaterialTheme.colorScheme.surface)
                    .border(
                        width = 0.8.dp,
                        color = if (byMe) primaryText.copy(alpha = 0.28f) else borderColor,
                        shape = RoundedCornerShape(MausDimens.RadiusPill)
                    )
                    .clickable { onTapReaction(emoji) }
                    .padding(horizontal = 7.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = emoji, fontSize = 12.5.sp)
                if (count > 1) {
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = count.toString(),
                        color = primaryText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun ApprovalOrQuestionCard(
    card: OptionCardData,
    primaryText: Color,
    secondaryText: Color,
    userBubbleColor: Color,
    userTextColor: Color,
    onApprove: (allow: Boolean, alwaysAllow: Boolean) -> Unit,
    onAnswer: (String) -> Unit
) {
    val isPending = card.isPending()
    val isDark = isMausDarkTheme()
    val cardBg = MausColors.sectionBackground(isDark)
    val itemElevatedBg = MaterialTheme.colorScheme.surface
    val cleanTitle = stripMarkdownForPreview(
        card.title?.takeIf { it.isNotBlank() }
            ?: if (card.isQuestion()) "Bot 提问" else "请求确认"
    )
    val rawSub = card.subtitle?.takeIf { it.isNotBlank() }
        ?: if (card.questionRequest?.questions?.size == 1) card.questionRequest.questions.first().question else null
    val cleanSub = rawSub?.let { sanitizeMessageText(it).trim() }?.takeIf { it.isNotBlank() }
    val cleanTool = card.tool?.let { stripMarkdownForPreview(it) }?.takeIf { it.isNotBlank() }
    val cleanHeld = card.held?.let { sanitizeMessageText(it).trim() }?.takeIf { it.isNotBlank() }

    val standardApprovalTokens = setOf(
        "allow", "deny", "allow always", "always allow", "allow_always", "allow_session",
        "允许", "拒绝", "始终允许"
    )
    val isStandardApproval = card.options.isNullOrEmpty() ||
        card.options.all { it.trim().lowercase() in standardApprovalTokens }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(MausDimens.CardCorner))
            .background(cardBg)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = cleanTitle,
                    color = primaryText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (cleanTool != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(MausDimens.RadiusSmall))
                            .background(itemElevatedBg)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = cleanTool,
                            color = secondaryText,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (cleanSub != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = cleanSub,
                    color = secondaryText,
                    fontSize = 14.sp,
                    lineHeight = 19.5.sp
                )
            }

            if (cleanHeld != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(MausDimens.RadiusItem))
                        .background(itemElevatedBg)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = cleanHeld,
                        color = primaryText,
                        fontSize = 12.5.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 17.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            AnimatedContent(
                targetState = isPending,
                transitionSpec = {
                    fadeIn(tween(220)).togetherWith(fadeOut(tween(180)))
                },
                label = "approval_card_state"
            ) { pendingNow ->
                if (!pendingNow) {
                    val isDenied = card.answered.equals("Denied", ignoreCase = true) ||
                        card.answered.equals("Deny", ignoreCase = true)
                    val isNeutral = card.expired == true || card.stopped == true || card.dismissed == true
                    val verdictText = when {
                        card.expired == true -> "已过期"
                        card.stopped == true -> "已停止"
                        card.dismissed == true -> "已忽略"
                        !card.answeredText.isNullOrBlank() -> "已回复：${stripMarkdownForPreview(card.answeredText)}"
                        isDenied -> "已拒绝"
                        !card.answered.isNullOrBlank() -> "已允许 (${stripMarkdownForPreview(card.answered)})"
                        else -> "已处理"
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(MausDimens.RadiusPill))
                            .background(itemElevatedBg)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!isNeutral) {
                            Icon(
                                imageVector = if (isDenied) Icons.Rounded.Close else Icons.Rounded.Check,
                                contentDescription = null,
                                tint = if (isDenied) MausColors.AccentRed else MausColors.AccentGreen,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                        }
                        Text(
                            text = verdictText,
                            color = secondaryText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                } else if (card.isQuestion()) {
                    val questionItems = card.questionRequest?.questions.orEmpty()
                    val selectedMap = remember(card.requestId) { mutableStateMapOf<Int, Set<String>>() }
                    val multiSelectOrMultiQuestion = questionItems.size > 1 || questionItems.any { it.multiple == true }
                    val allowCustomInput = card.fixedOptions != true &&
                        (questionItems.isEmpty() || questionItems.any { it.custom != false })
                    var customAnswer by remember(card.requestId) { mutableStateOf("") }

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (questionItems.isNotEmpty()) {
                            questionItems.forEachIndexed { qIdx, qItem ->
                                val curSelected = selectedMap[qIdx].orEmpty()
                                val isMulti = qItem.multiple == true
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    val headerText = qItem.header?.let { stripMarkdownForPreview(it) }?.takeIf { it.isNotBlank() }
                                    val qText = stripMarkdownForPreview(qItem.question)
                                    if (headerText != null || (questionItems.size > 1 && qText.isNotBlank())) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            if (headerText != null) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(MausDimens.RadiusSmall))
                                                        .background(itemElevatedBg)
                                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                                ) {
                                                    Text(
                                                        text = headerText,
                                                        color = primaryText,
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                            }
                                            if (questionItems.size > 1 && qText.isNotBlank()) {
                                                Text(
                                                    text = qText,
                                                    color = primaryText,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }
                                    }

                                    qItem.options.orEmpty().forEach { opt ->
                                        val isChosen = opt.label in curSelected
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .pressScaleClickable {
                                                    if (!multiSelectOrMultiQuestion) {
                                                        onAnswer(opt.label)
                                                    } else if (isMulti) {
                                                        val next = if (isChosen) curSelected - opt.label else curSelected + opt.label
                                                        selectedMap[qIdx] = next
                                                    } else {
                                                        selectedMap[qIdx] = setOf(opt.label)
                                                    }
                                                }
                                                .clip(RoundedCornerShape(MausDimens.RadiusItem))
                                                .background(if (isChosen) userBubbleColor else itemElevatedBg)
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = stripMarkdownForPreview(opt.label),
                                                    color = if (isChosen) userTextColor else primaryText,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                                val desc = opt.description?.let { stripMarkdownForPreview(it) }.orEmpty()
                                                if (desc.isNotBlank()) {
                                                    Text(
                                                        text = desc,
                                                        color = if (isChosen) userTextColor.copy(alpha = 0.78f) else secondaryText,
                                                        fontSize = 12.sp,
                                                        lineHeight = 16.sp
                                                    )
                                                }
                                            }
                                            if (isChosen) {
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = userTextColor,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (!card.options.isNullOrEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                card.options.forEach { opt ->
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .pressScaleClickable { onAnswer(opt) }
                                            .clip(RoundedCornerShape(MausDimens.RadiusItem))
                                            .background(itemElevatedBg)
                                            .padding(horizontal = 14.dp, vertical = 10.dp)
                                    ) {
                                        Text(
                                            text = stripMarkdownForPreview(opt),
                                            color = primaryText,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }

                        if (multiSelectOrMultiQuestion && selectedMap.values.any { it.isNotEmpty() }) {
                            MausPrimaryButton(
                                label = "提交所选内容",
                                onClick = {
                                    val summary = if (questionItems.size == 1) {
                                        selectedMap[0].orEmpty().joinToString(", ")
                                    } else {
                                        questionItems.mapIndexedNotNull { idx, q ->
                                            val chosen = selectedMap[idx].orEmpty()
                                            if (chosen.isEmpty()) null
                                            else {
                                                val tag = q.header?.takeIf { it.isNotBlank() } ?: "Q${idx + 1}"
                                                "$tag: ${chosen.joinToString(", ")}"
                                            }
                                        }.joinToString("；")
                                    }
                                    if (summary.isNotBlank()) onAnswer(summary)
                                }
                            )
                        }

                        if (allowCustomInput) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(MausDimens.RadiusItem))
                                    .background(itemElevatedBg)
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    if (customAnswer.isEmpty()) {
                                        Text("输入你的回答...", color = secondaryText, fontSize = 14.sp)
                                    }
                                    BasicTextField(
                                        value = customAnswer,
                                        onValueChange = { customAnswer = it },
                                        textStyle = TextStyle(color = primaryText, fontSize = 14.sp),
                                        cursorBrush = SolidColor(primaryText),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(MausDimens.RadiusSmall))
                                        .background(userBubbleColor)
                                        .clickable(enabled = customAnswer.isNotBlank()) {
                                            val ans = customAnswer.trim()
                                            customAnswer = ""
                                            onAnswer(ans)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text("发送", color = userTextColor, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                } else if (!isStandardApproval) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        card.options.orEmpty().forEach { opt ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .pressScaleClickable { onAnswer(opt) }
                                    .clip(RoundedCornerShape(MausDimens.RadiusItem))
                                    .background(itemElevatedBg)
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = stripMarkdownForPreview(opt),
                                    color = primaryText,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                } else {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .pressScaleClickable { onApprove(true, false) }
                                    .clip(RoundedCornerShape(MausDimens.RadiusPill))
                                    .background(userBubbleColor)
                                    .padding(vertical = 11.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("允许", color = userTextColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .pressScaleClickable { onApprove(false, false) }
                                    .clip(RoundedCornerShape(MausDimens.RadiusPill))
                                    .background(itemElevatedBg)
                                    .padding(vertical = 11.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("拒绝", color = primaryText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                        if (card.canAlwaysAllow()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .pressScaleClickable { onApprove(true, true) }
                                    .clip(RoundedCornerShape(MausDimens.RadiusPill))
                                    .background(itemElevatedBg)
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("始终允许该工具", color = secondaryText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun resolveGroupedBubbleShape(
    isUser: Boolean,
    groupWithPrev: Boolean,
    groupWithNext: Boolean
): Shape {
    val big = MausDimens.BubbleCorner
    val small = MausDimens.BubbleGroupedCorner
    return if (isUser) {
        RoundedCornerShape(
            topStart = big,
            topEnd = if (groupWithPrev) small else big,
            bottomEnd = if (groupWithNext) small else big,
            bottomStart = big
        )
    } else {
        RoundedCornerShape(
            topStart = if (groupWithPrev) small else big,
            topEnd = big,
            bottomEnd = big,
            bottomStart = if (groupWithNext) small else big
        )
    }
}

private fun readUriPayload(
    context: Context,
    uri: Uri,
    defaultName: String,
    maxBytes: Int
): Result<Triple<String, String, ByteArray>> {
    return runCatching {
        val resolver = context.contentResolver
        var displayName = defaultName
        var size = -1L
        resolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0) {
                    cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                }
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    size = cursor.getLong(sizeIdx)
                }
            }
        }
        if (size > maxBytes) {
            throw IllegalArgumentException("文件超过 20MB 上限，请压缩后再传")
        }
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("无法读取所选文件")
        if (bytes.size > maxBytes) {
            throw IllegalArgumentException("文件超过 20MB 上限，请压缩后再传")
        }
        Triple(displayName, mime, bytes)
    }
}

private fun formatChatTimestamp(epochMs: Long): String {
    return SimpleDateFormat("MM月dd日 HH:mm", Locale.CHINA).format(Date(epochMs))
}
