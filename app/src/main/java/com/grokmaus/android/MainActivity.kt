package com.grokmaus.android

import android.Manifest
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.grokmaus.android.data.ConnectionState
import com.grokmaus.android.data.WireBot
import com.grokmaus.android.notify.MausNotifier
import com.grokmaus.android.service.MausKeepAliveService
import com.grokmaus.android.ui.components.BotMascotAvatar
import com.grokmaus.android.ui.components.LocalChatFontScale
import com.grokmaus.android.ui.components.LocalMausHapticsEnabled
import com.grokmaus.android.ui.screens.BotSettingsScreen
import com.grokmaus.android.ui.screens.ChatScreen
import com.grokmaus.android.ui.screens.DiagnosticsScreen
import com.grokmaus.android.ui.screens.HomeScreen
import com.grokmaus.android.ui.screens.PairingScreen
import com.grokmaus.android.ui.screens.RoutinesScreen
import com.grokmaus.android.ui.screens.SearchScreen
import com.grokmaus.android.ui.screens.SettingsScreen
import com.grokmaus.android.ui.screens.TaskCenterScreen
import com.grokmaus.android.ui.theme.GrokMausTheme
import com.grokmaus.android.ui.theme.MausDimens
import com.grokmaus.android.ui.theme.MausMotion
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private sealed interface AppRoute {
    data object Home : AppRoute
    data class Chat(
        val botId: String,
        val threadId: String? = null,
        val focusMessageId: String? = null,
        val returnToTaskCenter: Boolean = false
    ) : AppRoute
    data class BotSettings(
        val botId: String,
        val fromChat: Boolean = true,
        val returnToTaskCenter: Boolean = false
    ) : AppRoute
    data class Pairing(val initialLink: String? = null, val fromSettings: Boolean = false) : AppRoute
    data object Settings : AppRoute
    data class Diagnostics(val fromHome: Boolean = false) : AppRoute
    data object TaskCenter : AppRoute
    data class Routines(val fromTaskCenter: Boolean = true) : AppRoute
    data class Search(
        val initialThreadId: String? = null,
        val initialBotId: String? = null,
        val returnToTaskCenter: Boolean = false
    ) : AppRoute
}

internal fun isSearchToChatForward(
    initialBotId: String?,
    targetBotId: String,
    focusMessageId: String?
): Boolean = initialBotId.isNullOrBlank() || focusMessageId != null || targetBotId != initialBotId

private data class SharedPayload(
    val text: String? = null,
    val uris: List<Uri> = emptyList()
)

class MainActivity : ComponentActivity() {

    private var deepLinkBotId by mutableStateOf<String?>(null)
    private var deepLinkThreadId by mutableStateOf<String?>(null)
    private var deepLinkPairUrl by mutableStateOf<String?>(null)
    private var pendingShare by mutableStateOf<SharedPayload?>(null)

    private val notificationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION")
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        consumeIntent(intent)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val app = application as MausApplication
            if (!app.notifier.hasNotificationPermission()) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        val app = application as MausApplication
        val repo = app.repository
        val voiceManager = app.voiceManager

        setContent {
            val uiState by repo.state.collectAsStateWithLifecycle()
            val scope = rememberCoroutineScope()

            LaunchedEffect(uiState.landscapeEnabled) {
                requestedOrientation = if (uiState.landscapeEnabled) {
                    ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }
            }

            var route by remember {
                val initial = when {
                    deepLinkPairUrl != null -> AppRoute.Pairing(deepLinkPairUrl)
                    deepLinkBotId != null -> AppRoute.Chat(deepLinkBotId!!, deepLinkThreadId)
                    uiState.activeConnection == null -> AppRoute.Pairing(null)
                    else -> AppRoute.Home
                }
                mutableStateOf(initial)
            }

            var activeShareForChat by remember { mutableStateOf<SharedPayload?>(null) }
            var homeSearchOpen by remember { mutableStateOf(false) }
            var lastBackPressAt by remember { mutableLongStateOf(0L) }

            LaunchedEffect(deepLinkPairUrl) {
                val link = deepLinkPairUrl
                if (link != null) {
                    route = AppRoute.Pairing(link)
                    deepLinkPairUrl = null
                }
            }

            LaunchedEffect(deepLinkBotId) {
                val targetBot = deepLinkBotId
                if (!targetBot.isNullOrBlank()) {
                    val tid = deepLinkThreadId
                    if (!tid.isNullOrBlank()) {
                        repo.selectBotThread(targetBot, tid)
                    }
                    route = AppRoute.Chat(targetBot, tid)
                    deepLinkBotId = null
                    deepLinkThreadId = null
                }
            }

            LaunchedEffect(uiState.activeConnection?.id, uiState.keepAliveEnabled) {
                val conn = uiState.activeConnection
                if (conn != null && !conn.isDemo && uiState.keepAliveEnabled) {
                    MausKeepAliveService.startIfNeeded(this@MainActivity)
                }
            }

            BackHandler(enabled = true) {
                when (val cur = route) {
                    is AppRoute.Chat -> {
                        voiceManager.stopSpeaking()
                        route = if (cur.returnToTaskCenter) AppRoute.TaskCenter else AppRoute.Home
                    }
                    is AppRoute.BotSettings -> {
                        route = if (cur.fromChat) {
                            AppRoute.Chat(cur.botId, returnToTaskCenter = cur.returnToTaskCenter)
                        } else {
                            AppRoute.Home
                        }
                    }
                    is AppRoute.Settings -> {
                        route = if (uiState.activeConnection == null && uiState.bots.isEmpty()) {
                            AppRoute.Pairing(null)
                        } else {
                            AppRoute.Home
                        }
                    }
                    is AppRoute.Diagnostics -> {
                        route = if (cur.fromHome) AppRoute.Home else AppRoute.Settings
                    }
                    is AppRoute.TaskCenter -> {
                        route = AppRoute.Home
                    }
                    is AppRoute.Routines -> {
                        route = if (cur.fromTaskCenter) AppRoute.TaskCenter else AppRoute.Home
                    }
                    is AppRoute.Search -> {
                        route = if (!cur.initialBotId.isNullOrBlank()) {
                            AppRoute.Chat(
                                cur.initialBotId,
                                cur.initialThreadId,
                                returnToTaskCenter = cur.returnToTaskCenter
                            )
                        } else {
                            AppRoute.Home
                        }
                    }
                    is AppRoute.Pairing -> {
                        if (cur.fromSettings) {
                            route = AppRoute.Settings
                        } else if (uiState.activeConnection != null || uiState.bots.isNotEmpty()) {
                            route = AppRoute.Home
                        } else {
                            moveTaskToBack(true)
                        }
                    }
                    is AppRoute.Home -> {
                        if (homeSearchOpen) {
                            homeSearchOpen = false
                        } else {
                            val now = System.currentTimeMillis()
                            if (now - lastBackPressAt < 2000L) {
                                moveTaskToBack(true)
                            } else {
                                lastBackPressAt = now
                                Toast.makeText(
                                    this@MainActivity,
                                    "再返回一次退到后台继续守护消息",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                }
            }

            GrokMausTheme {
                CompositionLocalProvider(
                    LocalMausHapticsEnabled provides uiState.hapticsEnabled,
                    LocalChatFontScale provides uiState.chatFontScale
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        AnimatedContent(
                            targetState = route,
                            contentKey = { r ->
                                when (r) {
                                    is AppRoute.Chat -> "Chat_${r.botId}_${r.threadId}"
                                    is AppRoute.BotSettings -> "BotSettings_${r.botId}"
                                    else -> r::class.simpleName ?: "route"
                                }
                            },
                            transitionSpec = {
                                val ease = MausMotion.PageTransitionEasing
                                val enterSpec = tween<IntOffset>(MausMotion.PageEnterDurationMs, easing = ease)
                                val exitSpec = tween<IntOffset>(MausMotion.PageExitDurationMs, easing = ease)
                                val fromRoute = initialState
                                val toRoute = targetState
                                val forward = (fromRoute is AppRoute.Home && toRoute !is AppRoute.Home) ||
                                    (fromRoute is AppRoute.Chat && (toRoute is AppRoute.BotSettings || toRoute is AppRoute.Search)) ||
                                    (fromRoute is AppRoute.Settings && (toRoute is AppRoute.Pairing || toRoute is AppRoute.Diagnostics)) ||
                                    (fromRoute is AppRoute.TaskCenter && (toRoute is AppRoute.Routines || toRoute is AppRoute.Chat)) ||
                                    (fromRoute is AppRoute.Search && toRoute is AppRoute.Chat &&
                                        isSearchToChatForward(fromRoute.initialBotId, toRoute.botId, toRoute.focusMessageId))
                                if (forward) {
                                    ContentTransform(
                                        targetContentEnter = slideInHorizontally(enterSpec) { fullWidth -> fullWidth },
                                        initialContentExit = slideOutHorizontally(enterSpec) { fullWidth -> -(fullWidth * 0.25f).roundToInt() },
                                        targetContentZIndex = 1f
                                    )
                                } else {
                                    ContentTransform(
                                        targetContentEnter = slideInHorizontally(exitSpec) { fullWidth -> -(fullWidth * 0.25f).roundToInt() },
                                        initialContentExit = slideOutHorizontally(exitSpec) { fullWidth -> fullWidth },
                                        targetContentZIndex = 0f
                                    )
                                }
                            },
                            label = "root_navigation"
                        ) { cur ->
                            when (cur) {
                                is AppRoute.Home -> {
                                    HomeScreen(
                                        uiState = uiState,
                                        searchOpen = homeSearchOpen,
                                        onSearchOpenChange = { homeSearchOpen = it },
                                        onOpenBot = { bot ->
                                            val tid = uiState.activeThreadByBot[bot.id] ?: bot.effectiveThreadId()
                                            scope.launch { repo.markBotRead(bot.id, tid) }
                                            scope.launch { repo.loadThreadHistoryIfNeeded(tid) }
                                            route = AppRoute.Chat(bot.id, tid)
                                        },
                                        onOpenGroup = { group ->
                                            scope.launch { repo.loadThreadHistoryIfNeeded(group.threadId) }
                                            route = AppRoute.Chat(group.id, group.threadId)
                                        },
                                        onOpenTaskCenter = { route = AppRoute.TaskCenter },
                                        onOpenGlobalSearch = { route = AppRoute.Search() },
                                        onOpenSettings = { route = AppRoute.Settings },
                                        onOpenPairing = { route = AppRoute.Pairing(null) },
                                        onRefresh = { scope.launch { repo.refreshFromServer(showIndicator = true) } },
                                        onTogglePin = { bot ->
                                            scope.launch { repo.togglePinBot(bot.id, bot.pinned != true) }
                                        },
                                        onMarkRead = { bot ->
                                            val tid = uiState.activeThreadByBot[bot.id] ?: bot.effectiveThreadId()
                                            scope.launch { repo.markBotRead(bot.id, tid) }
                                        },
                                        onOpenBotSettings = { bot ->
                                            route = AppRoute.BotSettings(bot.id, fromChat = false)
                                        },
                                        onOpenDiagnostics = {
                                            route = AppRoute.Diagnostics(fromHome = true)
                                        }
                                    )
                                }

                                is AppRoute.Chat -> {
                                    val realBot = uiState.bots.firstOrNull { it.id == cur.botId }
                                    val groupAsBot = if (realBot == null) {
                                        uiState.groups.firstOrNull { it.id == cur.botId || it.threadId == cur.threadId }?.let { g ->
                                            WireBot(
                                                id = g.id,
                                                name = g.name.ifBlank { "频道对话" },
                                                description = g.description,
                                                color = "#007AFF",
                                                mascotBody = "cloud",
                                                threadId = g.threadId
                                            )
                                        }
                                    } else null
                                    val bot = realBot ?: groupAsBot
                                    if (bot == null) {
                                        LaunchedEffect(Unit) { route = AppRoute.Home }
                                    } else {
                                        val activeTid = cur.threadId?.takeIf { it.isNotBlank() }
                                            ?: uiState.activeThreadByBot[bot.id]
                                            ?: bot.effectiveThreadId()
                                        ChatScreen(
                                            bot = bot,
                                            threadId = activeTid,
                                            focusMessageId = cur.focusMessageId,
                                            incomingSharedText = activeShareForChat?.text,
                                            incomingSharedUris = activeShareForChat?.uris.orEmpty(),
                                            onConsumeIncomingShare = { activeShareForChat = null },
                                            uiState = uiState,
                                            streamingReplies = repo.streamingByThread,
                                            voiceManager = voiceManager,
                                            buildAttachmentUrl = { path -> repo.buildAttachmentUrl(path) },
                                            getCachedImageBitmap = { path -> repo.getCachedImageBitmap(path, activeTid, null) },
                                            onLoadAttachmentBitmap = { path, tid, msgId ->
                                                repo.loadAttachmentBitmap(path, tid ?: activeTid, msgId)
                                            },
                                            onBack = {
                                                voiceManager.stopSpeaking()
                                                route = if (cur.returnToTaskCenter) AppRoute.TaskCenter else AppRoute.Home
                                            },
                                            onSelectThread = { nextTid ->
                                                repo.selectBotThread(bot.id, nextTid)
                                                route = AppRoute.Chat(bot.id, nextTid)
                                            },
                                            onCreateThread = {
                                                val res = repo.createNewSession(bot.id)
                                                res.onSuccess { newTid ->
                                                    if (!newTid.isNullOrBlank()) {
                                                        route = AppRoute.Chat(bot.id, newTid)
                                                    }
                                                }
                                                res
                                            },
                                            onLoadOlder = {
                                                repo.loadThreadHistory(activeTid, loadOlder = true)
                                            },
                                            onSaveDraft = { draft ->
                                                repo.saveDraft(activeTid, draft)
                                            },
                                            onSendMessage = { text, atts ->
                                                repo.sendMessage(bot.id, activeTid, text, atts)
                                            },
                                            onRetryFailedMessage = { failedMsg ->
                                                repo.retryFailedMessage(bot.id, activeTid, failedMsg)
                                            },
                                            onDeleteFailedMessage = { msgId ->
                                                repo.deleteFailedMessage(activeTid, msgId)
                                            },
                                            onUploadImage = { mime, bytes, name ->
                                                repo.uploadImage(mime, bytes, name)
                                            },
                                            onUploadFile = { mime, bytes, name ->
                                                repo.uploadFile(mime, bytes, name)
                                            },
                                            onUploadMediaFile = { mime, file, name ->
                                                repo.uploadMediaFile(mime, file, name)
                                            },
                                            onApproveCard = { msg, allow, always ->
                                                repo.respondApproval(
                                                    botId = bot.id,
                                                    threadId = activeTid,
                                                    messageId = msg.id,
                                                    requestId = msg.card?.requestId.orEmpty(),
                                                    allow = allow,
                                                    alwaysAllow = always
                                                )
                                            },
                                            onAnswerQuestion = { msg, answer ->
                                                repo.respondQuestion(
                                                    botId = bot.id,
                                                    threadId = activeTid,
                                                    messageId = msg.id,
                                                    requestId = msg.card?.requestId.orEmpty(),
                                                    answerText = answer
                                                )
                                            },
                                            onWidgetAction = { messageId, ref, values, rev ->
                                                repo.respondWidgetPress(
                                                    botId = bot.id,
                                                    threadId = activeTid,
                                                    messageId = messageId,
                                                    ref = ref,
                                                    values = values,
                                                    rev = rev
                                                )
                                            },
                                            onToggleReaction = { messageId, emoji ->
                                                repo.toggleMessageReaction(activeTid, messageId, emoji)
                                            },
                                            onInterrupt = {
                                                repo.interruptBot(bot.id, activeTid)
                                            },
                                            onTogglePin = {
                                                scope.launch { repo.togglePinBot(bot.id, bot.pinned != true) }
                                            },
                                            onToggleHideTools = {
                                                repo.setHideToolLogs(!uiState.hideToolLogs)
                                            },
                                            onToggleAutoSpeak = {
                                                repo.setAutoSpeakReplies(!uiState.autoSpeakReplies)
                                            },
                                            onOpenBotSettings = {
                                                route = AppRoute.BotSettings(
                                                    bot.id,
                                                    fromChat = true,
                                                    returnToTaskCenter = cur.returnToTaskCenter
                                                )
                                            },
                                            onOpenThreadSearch = {
                                                route = AppRoute.Search(
                                                    initialThreadId = activeTid,
                                                    initialBotId = bot.id,
                                                    returnToTaskCenter = cur.returnToTaskCenter
                                                )
                                            },
                                            onReconnect = {
                                                repo.forceReconnect()
                                            },
                                            onSelectModel = { model ->
                                                repo.setBotModel(bot.id, activeTid, model)
                                            },
                                            onRefreshModels = {
                                                repo.refreshModels()
                                            }
                                        )
                                    }
                                }

                                is AppRoute.BotSettings -> {
                                    val bot = uiState.bots.firstOrNull { it.id == cur.botId }
                                    if (bot == null) {
                                        LaunchedEffect(Unit) { route = AppRoute.Home }
                                    } else {
                                        BotSettingsScreen(
                                            bot = bot,
                                            uiState = uiState,
                                            onBack = {
                                                route = if (cur.fromChat) {
                                                    AppRoute.Chat(cur.botId, returnToTaskCenter = cur.returnToTaskCenter)
                                                } else {
                                                    AppRoute.Home
                                                }
                                            },
                                            onFetchVoices = { repo.fetchAvailableVoices() },
                                            onSaveProfile = { n, t, d, s, notif, speak, v ->
                                                repo.updateBotProfile(bot.id, n, t, d, s, notif, speak, v)
                                            },
                                            onUpdateMascot = { color, body, faceColor ->
                                                repo.updateBotMascotAppearance(bot.id, color, body, faceColor)
                                            },
                                            onUploadPhotoAvatar = { mime, bytes, fileName ->
                                                repo.updateBotPhotoAvatar(bot.id, mime, bytes, fileName)
                                            },
                                            onTogglePin = {
                                                scope.launch { repo.togglePinBot(bot.id, bot.pinned != true) }
                                            },
                                            onSelectModel = { model ->
                                                repo.setBotModel(bot.id, bot.effectiveThreadId(), model)
                                            }
                                        )
                                    }
                                }

                                is AppRoute.Pairing -> {
                                    PairingScreen(
                                        canGoBack = cur.fromSettings || uiState.activeConnection != null || uiState.bots.isNotEmpty(),
                                        initialLink = cur.initialLink,
                                        onBack = {
                                            route = if (cur.fromSettings) AppRoute.Settings else AppRoute.Home
                                        },
                                        onPairInvite = { invite ->
                                            val res = repo.pairWithInvite(invite)
                                            if (res.isSuccess) {
                                                MausKeepAliveService.startIfNeeded(this@MainActivity)
                                                route = AppRoute.Home
                                            }
                                            res.map { }
                                        },
                                        onEnterDemo = {
                                            repo.enableDemoMode(persist = true)
                                            route = AppRoute.Home
                                        }
                                    )
                                }

                                is AppRoute.Settings -> {
                                    SettingsScreen(
                                        uiState = uiState,
                                        onBack = {
                                            route = if (uiState.activeConnection == null && uiState.connectionState == ConnectionState.DISCONNECTED) {
                                                AppRoute.Pairing(null)
                                            } else {
                                                AppRoute.Home
                                            }
                                        },
                                        onAddPairing = { route = AppRoute.Pairing(null, fromSettings = true) },
                                        onSwitchConnection = { id ->
                                            repo.switchConnection(id)
                                            route = AppRoute.Home
                                        },
                                        onRemoveConnection = { id ->
                                            repo.removeConnection(id)
                                        },
                                        onReconnect = {
                                            repo.forceReconnect()
                                        },
                                        onToggleKeepAlive = { enabled ->
                                            repo.setKeepAliveEnabled(enabled)
                                            if (enabled) {
                                                MausKeepAliveService.startIfNeeded(this@MainActivity)
                                            } else {
                                                MausKeepAliveService.stop(this@MainActivity)
                                            }
                                        },
                                        onUpdateNotificationPrefs = { transform ->
                                            repo.updateNotificationPrefs(transform)
                                        },
                                        onSelectChatFontScale = { scale ->
                                            repo.setChatFontScale(scale)
                                        },
                                        onToggleHideTools = { hide ->
                                            repo.setHideToolLogs(hide)
                                        },
                                        onTogglePreferComputerVoice = { prefer ->
                                            repo.setPreferComputerVoice(prefer)
                                        },
                                        onToggleAutoSpeakReplies = { autoSpeak ->
                                            repo.setAutoSpeakReplies(autoSpeak)
                                        },
                                        onToggleHaptics = { enabled ->
                                            repo.setHapticsEnabled(enabled)
                                        },
                                        onToggleLandscape = { enabled ->
                                            repo.setLandscapeEnabled(enabled)
                                        },
                                        onMeasureCache = {
                                            repo.computeAppCacheBytes()
                                        },
                                        onClearCache = {
                                            repo.clearAppCache()
                                        },
                                        onOpenDiagnostics = {
                                            route = AppRoute.Diagnostics(fromHome = false)
                                        }
                                    )
                                }

                                is AppRoute.Diagnostics -> {
                                    DiagnosticsScreen(
                                        uiState = uiState,
                                        onBack = {
                                            route = if (cur.fromHome) AppRoute.Home else AppRoute.Settings
                                        },
                                        onEnterDemo = {
                                            repo.enableDemoMode(persist = true)
                                            route = AppRoute.Home
                                        },
                                        onSendTestApprovalNotification = {
                                            repo.triggerTestApprovalNotification()
                                        },
                                        onSendTestQuestionNotification = {
                                            repo.triggerTestQuestionNotification()
                                        }
                                    )
                                }

                                is AppRoute.TaskCenter -> {
                                    TaskCenterScreen(
                                        uiState = uiState,
                                        onBack = { route = AppRoute.Home },
                                        onRefresh = {
                                            repo.refreshFromServer(showIndicator = false)
                                            repo.refreshRoutines()
                                        },
                                        onOpenRoutines = {
                                            route = AppRoute.Routines(fromTaskCenter = true)
                                        },
                                        onOpenThread = { botId, threadId, focusId ->
                                            if (botId.isNotBlank()) {
                                                repo.selectBotThread(botId, threadId)
                                                route = AppRoute.Chat(botId, threadId, focusId, returnToTaskCenter = true)
                                            }
                                        },
                                        onApprove = { item, allow, always ->
                                            repo.respondApproval(
                                                botId = item.botId,
                                                threadId = item.threadId,
                                                messageId = item.messageId,
                                                requestId = item.requestId,
                                                allow = allow,
                                                alwaysAllow = always
                                            )
                                        },
                                        onInterruptBot = { botId, threadId ->
                                            repo.interruptBot(botId, threadId)
                                        },
                                        onCancelRoutineRun = { runId ->
                                            repo.cancelRoutineRun(runId)
                                        }
                                    )
                                }

                                is AppRoute.Routines -> {
                                    RoutinesScreen(
                                        uiState = uiState,
                                        onBack = {
                                            route = if (cur.fromTaskCenter) AppRoute.TaskCenter else AppRoute.Home
                                        },
                                        onRefresh = { repo.refreshRoutines() },
                                        onToggleEnabled = { id, enabled ->
                                            repo.toggleRoutineEnabled(id, enabled)
                                        },
                                        onRunNow = { id ->
                                            repo.runRoutineNow(id)
                                        },
                                        onSaveRoutine = { existingId, name, prompt, botId, enabled, schedule ->
                                            repo.saveRoutine(existingId, name, prompt, botId, enabled, schedule)
                                        },
                                        onDeleteRoutine = { id ->
                                            repo.deleteRoutine(id)
                                        }
                                    )
                                }

                                is AppRoute.Search -> {
                                    SearchScreen(
                                        uiState = uiState,
                                        initialThreadId = cur.initialThreadId,
                                        onBack = {
                                            route = if (!cur.initialBotId.isNullOrBlank()) {
                                                AppRoute.Chat(
                                                    cur.initialBotId,
                                                    cur.initialThreadId,
                                                    returnToTaskCenter = cur.returnToTaskCenter
                                                )
                                            } else {
                                                AppRoute.Home
                                            }
                                        },
                                        onSearchMessages = { q, tid ->
                                            repo.searchAllMessages(q, tid)
                                        },
                                        onOpenBot = { bot ->
                                            val tid = uiState.activeThreadByBot[bot.id] ?: bot.effectiveThreadId()
                                            scope.launch { repo.loadThreadHistoryIfNeeded(tid) }
                                            route = AppRoute.Chat(
                                                bot.id,
                                                tid,
                                                returnToTaskCenter = cur.returnToTaskCenter
                                            )
                                        },
                                        onOpenHit = { hitBotId, tid, messageId ->
                                            val resolvedBotId = hitBotId?.takeIf { it.isNotBlank() }
                                                ?: uiState.bots.firstOrNull { b ->
                                                    b.effectiveThreadId() == tid || b.tasks.orEmpty().any { it.threadId == tid }
                                                }?.id
                                                ?: uiState.groups.firstOrNull { it.threadId == tid }?.id
                                            if (resolvedBotId != null) {
                                                repo.selectBotThread(resolvedBotId, tid)
                                                scope.launch { repo.loadThreadAround(tid, messageId) }
                                                route = AppRoute.Chat(
                                                    resolvedBotId,
                                                    tid,
                                                    messageId,
                                                    returnToTaskCenter = cur.returnToTaskCenter
                                                )
                                            } else {
                                                Toast.makeText(this@MainActivity, "未找到对应会话", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        // Android System Share Target Picker Sheet
                        val share = pendingShare
                        if (share != null) {
                            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                            ModalBottomSheet(
                                onDismissRequest = { pendingShare = null },
                                sheetState = sheetState,
                                containerColor = MaterialTheme.colorScheme.surface
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState())
                                        .padding(horizontal = MausDimens.ScreenHorizontal)
                                        .padding(bottom = 28.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "发送分享内容到 Bot",
                                        color = MaterialTheme.colorScheme.onBackground,
                                        fontSize = 17.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    val summary = buildString {
                                        if (!share.text.isNullOrBlank()) append(share.text.take(80))
                                        if (share.uris.isNotEmpty()) {
                                            if (isNotEmpty()) append(" · ")
                                            append("${share.uris.size} 个文件/图片")
                                        }
                                    }
                                    if (summary.isNotBlank()) {
                                        Text(
                                            text = summary,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 12.5.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    if (uiState.bots.isEmpty()) {
                                        Text(
                                            text = "当前尚未连接电脑端 Bot，请先配对或进入 Demo 模式。",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 13.5.sp
                                        )
                                    } else {
                                        uiState.bots.forEach { bot ->
                                            val tid = uiState.activeThreadByBot[bot.id] ?: bot.effectiveThreadId()
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(MausDimens.RadiusItem))
                                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                                    .clickable {
                                                        activeShareForChat = share
                                                        pendingShare = null
                                                        route = AppRoute.Chat(bot.id, tid)
                                                    }
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                BotMascotAvatar(
                                                    bot = bot,
                                                    size = 36.dp,
                                                    baseUrl = uiState.activeConnection?.baseUrl,
                                                    authToken = uiState.activeConnection?.token
                                                )
                                                Spacer(modifier = Modifier.width(12.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = bot.name,
                                                        color = MaterialTheme.colorScheme.onBackground,
                                                        fontSize = 15.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                    val sub = bot.title?.takeIf { it.isNotBlank() } ?: bot.description.orEmpty()
                                                    if (sub.isNotBlank()) {
                                                        Text(
                                                            text = sub,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            fontSize = 12.sp,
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
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?) {
        if (intent == null) return
        val data = intent.data
        if (data != null && (data.scheme.equals("testmausbot", ignoreCase = true) || data.scheme.equals("openmausbot", ignoreCase = true)) && data.host.equals("pair", ignoreCase = true)) {
            deepLinkPairUrl = data.toString()
            return
        }
        val action = intent.action
        if (action == Intent.ACTION_SEND || action == Intent.ACTION_SEND_MULTIPLE) {
            val sharedText = listOfNotNull(
                intent.getStringExtra(Intent.EXTRA_SUBJECT)?.takeIf { it.isNotBlank() },
                intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }
            ).distinct().joinToString("\n").takeIf { it.isNotBlank() }

            val uris = if (action == Intent.ACTION_SEND) {
                listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            } else {
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            }
            if (sharedText != null || uris.isNotEmpty()) {
                pendingShare = SharedPayload(text = sharedText, uris = uris)
                return
            }
        }
        val targetBot = intent.getStringExtra(MausNotifier.EXTRA_BOT_ID)
        val targetThread = intent.getStringExtra(MausNotifier.EXTRA_THREAD_ID)
        if (!targetBot.isNullOrBlank()) {
            deepLinkBotId = targetBot
            deepLinkThreadId = targetThread
        }
    }
}
