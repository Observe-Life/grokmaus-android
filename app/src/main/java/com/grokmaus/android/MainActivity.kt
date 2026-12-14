package com.grokmaus.android

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.grokmaus.android.data.ConnectionState
import com.grokmaus.android.notify.MausNotifier
import com.grokmaus.android.service.MausKeepAliveService
import com.grokmaus.android.ui.components.LocalMausHapticsEnabled
import com.grokmaus.android.ui.screens.BotSettingsScreen
import com.grokmaus.android.ui.screens.ChatScreen
import com.grokmaus.android.ui.screens.DiagnosticsScreen
import com.grokmaus.android.ui.screens.HomeScreen
import com.grokmaus.android.ui.screens.PairingScreen
import com.grokmaus.android.ui.screens.SettingsScreen
import com.grokmaus.android.ui.theme.GrokMausTheme
import com.grokmaus.android.ui.theme.MausMotion
import kotlinx.coroutines.launch

private sealed interface AppRoute {
    data object Home : AppRoute
    data class Chat(val botId: String) : AppRoute
    data class BotSettings(val botId: String, val fromChat: Boolean = true) : AppRoute
    data class Pairing(val initialLink: String? = null, val fromSettings: Boolean = false) : AppRoute
    data object Settings : AppRoute
    data class Diagnostics(val fromHome: Boolean = false) : AppRoute
}

class MainActivity : ComponentActivity() {

    private var deepLinkBotId by mutableStateOf<String?>(null)
    private var deepLinkPairUrl by mutableStateOf<String?>(null)

    private val notificationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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

            var route by remember {
                val initial = when {
                    deepLinkPairUrl != null -> AppRoute.Pairing(deepLinkPairUrl)
                    deepLinkBotId != null -> AppRoute.Chat(deepLinkBotId!!)
                    uiState.activeConnection == null -> AppRoute.Pairing(null)
                    else -> AppRoute.Home
                }
                mutableStateOf(initial)
            }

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
                    route = AppRoute.Chat(targetBot)
                    deepLinkBotId = null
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
                        route = AppRoute.Home
                    }
                    is AppRoute.BotSettings -> {
                        route = if (cur.fromChat) AppRoute.Chat(cur.botId) else AppRoute.Home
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
                CompositionLocalProvider(LocalMausHapticsEnabled provides uiState.hapticsEnabled) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                AnimatedContent(
                    targetState = route,
                    contentKey = { r -> r::class.simpleName + "_" + (r as? AppRoute.Chat)?.botId + (r as? AppRoute.BotSettings)?.botId },
                    transitionSpec = {
                        val ease = MausMotion.PageTransitionEasing
                        val enterSpec = tween<IntOffset>(MausMotion.PageEnterDurationMs, easing = ease)
                        val exitSpec = tween<IntOffset>(MausMotion.PageExitDurationMs, easing = ease)
                        val forward = (initialState is AppRoute.Home && targetState !is AppRoute.Home) ||
                            (initialState is AppRoute.Chat && targetState is AppRoute.BotSettings) ||
                            (initialState is AppRoute.Settings && targetState is AppRoute.Pairing) ||
                            (initialState is AppRoute.Settings && targetState is AppRoute.Diagnostics)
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
                                    scope.launch { repo.markBotRead(bot.id, bot.effectiveThreadId()) }
                                    scope.launch { repo.loadThreadHistory(bot.effectiveThreadId()) }
                                    route = AppRoute.Chat(bot.id)
                                },
                                onOpenSettings = { route = AppRoute.Settings },
                                onOpenPairing = { route = AppRoute.Pairing(null) },
                                onRefresh = { scope.launch { repo.refreshFromServer(showIndicator = true) } },
                                onTogglePin = { bot ->
                                    scope.launch { repo.togglePinBot(bot.id, bot.pinned != true) }
                                },
                                onMarkRead = { bot ->
                                    scope.launch { repo.markBotRead(bot.id, bot.effectiveThreadId()) }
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
                            val bot = uiState.bots.firstOrNull { it.id == cur.botId }
                            if (bot == null) {
                                LaunchedEffect(Unit) { route = AppRoute.Home }
                            } else {
                                ChatScreen(
                                    bot = bot,
                                    uiState = uiState,
                                    voiceManager = voiceManager,
                                    buildAttachmentUrl = { path -> repo.buildAttachmentUrl(path) },
                                    onBack = {
                                        voiceManager.stopSpeaking()
                                        route = AppRoute.Home
                                    },
                                    onSendMessage = { text, atts ->
                                        repo.sendMessage(bot.id, bot.effectiveThreadId(), text, atts)
                                    },
                                    onUploadImage = { mime, bytes, name ->
                                        repo.uploadImage(mime, bytes, name)
                                    },
                                    onUploadFile = { mime, bytes, name ->
                                        repo.uploadFile(mime, bytes, name)
                                    },
                                    onApproveCard = { msg, allow, always ->
                                        repo.respondApproval(
                                            botId = bot.id,
                                            threadId = bot.effectiveThreadId(),
                                            messageId = msg.id,
                                            requestId = msg.card?.requestId.orEmpty(),
                                            allow = allow,
                                            alwaysAllow = always
                                        )
                                    },
                                    onAnswerQuestion = { msg, answer ->
                                        repo.respondQuestion(
                                            botId = bot.id,
                                            threadId = bot.effectiveThreadId(),
                                            messageId = msg.id,
                                            requestId = msg.card?.requestId.orEmpty(),
                                            answerText = answer
                                        )
                                    },
                                    onToggleReaction = { messageId, emoji ->
                                        repo.toggleMessageReaction(bot.effectiveThreadId(), messageId, emoji)
                                    },
                                    onInterrupt = {
                                        repo.interruptBot(bot.id, bot.effectiveThreadId())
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
                                        route = AppRoute.BotSettings(bot.id, fromChat = true)
                                    },
                                    onSelectModel = { model ->
                                        repo.setBotModel(bot.id, bot.effectiveThreadId(), model)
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
                                        route = if (cur.fromChat) AppRoute.Chat(cur.botId) else AppRoute.Home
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
                                onToggleKeepAlive = { enabled ->
                                    repo.setKeepAliveEnabled(enabled)
                                    if (enabled) {
                                        MausKeepAliveService.startIfNeeded(this@MainActivity)
                                    } else {
                                        MausKeepAliveService.stop(this@MainActivity)
                                    }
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
        if (data != null && data.scheme.equals("openmausbot", ignoreCase = true) && data.host.equals("pair", ignoreCase = true)) {
            deepLinkPairUrl = data.toString()
            return
        }
        val targetBot = intent.getStringExtra(MausNotifier.EXTRA_BOT_ID)
        if (!targetBot.isNullOrBlank()) {
            deepLinkBotId = targetBot
        }
    }
}
