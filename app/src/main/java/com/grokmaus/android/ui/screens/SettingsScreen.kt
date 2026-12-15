package com.grokmaus.android.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.grokmaus.android.BuildConfig
import com.grokmaus.android.data.AppUiState
import com.grokmaus.android.data.ChatFontScale
import com.grokmaus.android.data.ConnectionState
import com.grokmaus.android.data.NotificationPreferences
import com.grokmaus.android.notify.MausNotifier
import com.grokmaus.android.ui.components.MausSectionCard
import com.grokmaus.android.ui.components.MausSectionTitle
import com.grokmaus.android.ui.components.MausSegmentedControl
import com.grokmaus.android.ui.components.MausSettingNavRow
import com.grokmaus.android.ui.components.MausSettingSubPanel
import com.grokmaus.android.ui.components.MausSettingSubRow
import com.grokmaus.android.ui.components.MausSettingSwitchRow
import com.grokmaus.android.ui.components.MausTopBar
import com.grokmaus.android.ui.components.pressScaleClickable
import com.grokmaus.android.ui.theme.MausColors
import com.grokmaus.android.ui.theme.MausDimens
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    uiState: AppUiState,
    onBack: () -> Unit,
    onAddPairing: () -> Unit,
    onSwitchConnection: (String) -> Unit,
    onRemoveConnection: (String) -> Unit,
    onReconnect: suspend () -> Result<Unit>,
    onToggleKeepAlive: (Boolean) -> Unit,
    onUpdateNotificationPrefs: ((NotificationPreferences) -> NotificationPreferences) -> Unit,
    onSelectChatFontScale: (ChatFontScale) -> Unit,
    onToggleHideTools: (Boolean) -> Unit,
    onTogglePreferComputerVoice: (Boolean) -> Unit,
    onToggleAutoSpeakReplies: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onToggleLandscape: (Boolean) -> Unit,
    onMeasureCache: suspend () -> Long,
    onClearCache: suspend () -> Long,
    onOpenDiagnostics: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    val notifManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun readKeepAliveHidden(): Boolean {
        val ch = notifManager.getNotificationChannel(MausNotifier.CHANNEL_KEEPALIVE)
        return ch?.importance == NotificationManager.IMPORTANCE_NONE
    }

    var notifGranted by remember {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
    var ignoringBattery by remember {
        mutableStateOf(powerManager.isIgnoringBatteryOptimizations(context.packageName))
    }
    var keepAliveNotifHidden by remember {
        mutableStateOf(readKeepAliveHidden())
    }
    var showConnectionsPanel by remember { mutableStateOf(false) }
    var showKeepAlivePanel by remember { mutableStateOf(false) }
    var isReconnecting by remember { mutableStateOf(false) }
    var cacheBytes by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        cacheBytes = onMeasureCache()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notifGranted = NotificationManagerCompat.from(context).areNotificationsEnabled()
                ignoringBattery = powerManager.isIgnoringBatteryOptimizations(context.packageName)
                keepAliveNotifHidden = readKeepAliveHidden()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notifGranted = granted || NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    val surfaceColor = MaterialTheme.colorScheme.background
    val cardElevatedColor = MaterialTheme.colorScheme.surface
    val primaryText = MaterialTheme.colorScheme.onBackground
    val secondaryText = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(surfaceColor)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Box(modifier = Modifier.padding(horizontal = MausDimens.ScreenHorizontal)) {
            MausTopBar(title = "设置", onBack = onBack)
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = MausDimens.ScreenHorizontal)
        ) {
            Spacer(modifier = Modifier.height(6.dp))

        // 1. 当前连接主卡片（独立状态头部 + 双操作按钮 + 可展开设备列表，下方所有列表均以 16dp 基准线严格对齐）
        MausSectionTitle("当前连接")
        MausSectionCard {
            val active = uiState.activeConnection
            val statusDotColor = when (uiState.connectionState) {
                ConnectionState.CONNECTED -> MausColors.AccentGreen
                ConnectionState.DEMO -> MausColors.AccentBlue
                ConnectionState.CONNECTING -> MausColors.AccentAmber
                else -> MausColors.AccentRed
            }
            val statusLabel = when (uiState.connectionState) {
                ConnectionState.CONNECTED -> "在线"
                ConnectionState.DEMO -> "Demo"
                ConnectionState.CONNECTING -> "连接中"
                ConnectionState.ERROR -> "异常"
                ConnectionState.DISCONNECTED -> "离线"
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = active?.name ?: "尚未连接电脑端",
                        color = primaryText,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = when {
                            active == null -> "配对电脑端 OpenMausBot 后即可同步会话"
                            active.isDemo -> "本地模拟环境 · 免后端预览模式"
                            else -> active.baseUrl
                        },
                        color = secondaryText,
                        fontSize = 12.sp,
                        lineHeight = 16.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(MausDimens.RadiusPill))
                        .background(statusDotColor.copy(alpha = 0.13f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(statusDotColor)
                    )
                    Text(
                        text = statusLabel,
                        color = statusDotColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(MausDimens.RadiusPill))
                        .background(cardElevatedColor)
                        .pressScaleClickable {
                            if (uiState.connections.isEmpty()) onAddPairing() else showConnectionsPanel = !showConnectionsPanel
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = when {
                            uiState.connections.isEmpty() -> "配对电脑"
                            showConnectionsPanel -> "收起设备"
                            else -> "切换 / 配对 (${uiState.connections.size})"
                        },
                        color = primaryText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(MausDimens.RadiusPill))
                        .background(cardElevatedColor)
                        .pressScaleClickable(enabled = !isReconnecting && active != null) {
                            isReconnecting = true
                            scope.launch {
                                val res = onReconnect()
                                isReconnecting = false
                                res.onSuccess {
                                    Toast.makeText(context, "已重新连接并同步", Toast.LENGTH_SHORT).show()
                                }.onFailure {
                                    Toast.makeText(context, "重连失败：${it.message}", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isReconnecting) "连接中..." else "重新连接",
                        color = if (active == null) secondaryText else primaryText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                    )
                }
            }

            AnimatedVisibility(visible = showConnectionsPanel) {
                MausSettingSubPanel {
                    uiState.connections.forEach { conn ->
                        val isActive = uiState.activeConnection?.id == conn.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(MausDimens.RadiusSmall))
                                .background(if (isActive) cardElevatedColor else Color.Transparent)
                                .clickable { onSwitchConnection(conn.id) }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = conn.name,
                                    color = primaryText,
                                    fontSize = 13.5.sp,
                                    lineHeight = 18.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (conn.isDemo) "本地模拟体验" else conn.baseUrl,
                                    color = secondaryText,
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                                )
                            }
                            if (isActive) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "当前连接",
                                    tint = MausColors.AccentGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .clickable { onRemoveConnection(conn.id) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "移除此连接",
                                    tint = secondaryText,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    MausSettingSubRow(
                        title = "配对新电脑",
                        value = "扫码 / 配对码",
                        onClick = onAddPairing
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(MausDimens.SectionSpacing))

        // 2. 后台保活
        MausSectionTitle("后台保活")
        MausSectionCard {
            // 后台保活
            MausSettingSwitchRow(
                title = "后台长连接保活",
                subtitle = "单条静默 SSE 常驻守护，无轮询低功耗",
                checked = uiState.keepAliveEnabled,
                onCheckedChange = onToggleKeepAlive
            )

            MausSettingNavRow(
                title = "防杀后台与保活权限",
                subtitle = "电池优化、OPPO 自启动与隐藏保活通知",
                value = if (ignoringBattery) "已优化" else "建议配置",
                valueColor = if (ignoringBattery) MausColors.AccentGreen else MausColors.AccentAmber,
                onClick = { showKeepAlivePanel = !showKeepAlivePanel }
            )

            AnimatedVisibility(visible = showKeepAlivePanel) {
                MausSettingSubPanel {
                    MausSettingSubRow(
                        title = "忽略电池优化",
                        value = if (ignoringBattery) "已加入" else "去设置",
                        valueColor = if (ignoringBattery) MausColors.AccentGreen else secondaryText,
                        onClick = {
                            @SuppressLint("BatteryLife")
                            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                data = Uri.parse("package:${context.packageName}")
                            }
                            runCatching { context.startActivity(intent) }
                            ignoringBattery = powerManager.isIgnoringBatteryOptimizations(context.packageName)
                        }
                    )

                    MausSettingSubRow(
                        title = "隐藏保活常驻通知",
                        subtitle = "关闭保活通道显示，不影响审批与回复提醒",
                        value = if (keepAliveNotifHidden) "已隐藏" else "去关闭",
                        valueColor = if (keepAliveNotifHidden) MausColors.AccentGreen else secondaryText,
                        onClick = {
                            val channelIntent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                putExtra(Settings.EXTRA_CHANNEL_ID, MausNotifier.CHANNEL_KEEPALIVE)
                            }
                            runCatching { context.startActivity(channelIntent) }.onFailure {
                                val fallback = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                }
                                context.startActivity(fallback)
                            }
                        }
                    )

                    MausSettingSubRow(
                        title = "应用后台权限详情",
                        subtitle = "允许完全后台运行与关联自启动",
                        value = "去设置",
                        onClick = {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.parse("package:${context.packageName}")
                            }
                            context.startActivity(intent)
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(MausDimens.SectionSpacing))

        // 2. 通知：审批与提问、任务结果、普通回复、锁屏隐藏内容
        MausSectionTitle("通知")
        MausSectionCard {
            if (!notifGranted) {
                MausSettingNavRow(
                    title = "系统通知权限未开启",
                    subtitle = "开启后才能在锁屏与桌面接收审批与回复",
                    value = "去开启",
                    valueColor = MausColors.AccentRed,
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            }
                            context.startActivity(intent)
                        }
                    }
                )
            }

            MausSettingSwitchRow(
                title = "审批与提问",
                subtitle = "工具执行确认或 Bot 向你提问时高优先提醒",
                checked = uiState.notificationPrefs.approvalAndQuestion,
                onCheckedChange = { checked ->
                    onUpdateNotificationPrefs { it.copy(approvalAndQuestion = checked) }
                }
            )

            MausSettingSwitchRow(
                title = "任务结果",
                subtitle = "后台任务完成、定时任务失败或异常中断通知",
                checked = uiState.notificationPrefs.taskResults,
                onCheckedChange = { checked ->
                    onUpdateNotificationPrefs { it.copy(taskResults = checked) }
                }
            )

            MausSettingSwitchRow(
                title = "普通回复",
                subtitle = "日常会话与 @提及 新回复提醒",
                checked = uiState.notificationPrefs.regularReplies,
                onCheckedChange = { checked ->
                    onUpdateNotificationPrefs { it.copy(regularReplies = checked) }
                }
            )

            MausSettingSwitchRow(
                title = "锁屏隐藏内容",
                subtitle = "锁屏仅提示收到新消息，解锁后查看详情",
                checked = uiState.notificationPrefs.hideLockScreenContent,
                onCheckedChange = { checked ->
                    onUpdateNotificationPrefs { it.copy(hideLockScreenContent = checked) }
                }
            )
        }

        Spacer(modifier = Modifier.height(MausDimens.SectionSpacing))

        // 3. 聊天与语音：字号、触感、工具日志、自动朗读
        MausSectionTitle("聊天与语音")
        MausSectionCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "聊天气泡字号",
                        color = primaryText,
                        fontSize = 14.5.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium,
                        style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                    )
                    Text(
                        text = uiState.chatFontScale.label,
                        color = secondaryText,
                        fontSize = 12.5.sp,
                        style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                MausSegmentedControl(
                    options = ChatFontScale.entries.map { it to it.label },
                    selected = uiState.chatFontScale,
                    onSelect = onSelectChatFontScale
                )
            }

            MausSettingSwitchRow(
                title = "触感震动反馈",
                subtitle = "长按菜单与关键点击时提供轻微震动",
                checked = uiState.hapticsEnabled,
                onCheckedChange = onToggleHaptics
            )

            MausSettingSwitchRow(
                title = "允许横屏显示",
                subtitle = "开启后跟随手机方向自动切换横竖屏",
                checked = uiState.landscapeEnabled,
                onCheckedChange = onToggleLandscape
            )

            MausSettingSwitchRow(
                title = "隐藏工具调用日志",
                subtitle = "开启后仅展示执行结果与审批卡片，关闭可展开完整时间线",
                checked = uiState.hideToolLogs,
                onCheckedChange = onToggleHideTools
            )

            MausSettingSwitchRow(
                title = "自动朗读新回复",
                subtitle = "Bot 回复完成后自动语音播报",
                checked = uiState.autoSpeakReplies,
                onCheckedChange = onToggleAutoSpeakReplies
            )

            MausSettingSwitchRow(
                title = "优先电脑端语音",
                subtitle = "未配置电脑端音色时自动使用本地 TTS",
                checked = uiState.preferComputerVoice,
                onCheckedChange = onTogglePreferComputerVoice
            )
        }

        Spacer(modifier = Modifier.height(MausDimens.SectionSpacing))

        // 4. 更多：缓存、版本、测试与诊断
        MausSectionTitle("更多")
        MausSectionCard {
            MausSettingNavRow(
                title = "清理应用缓存",
                subtitle = "清除图片与临时文件缓存，不影响连接与对话记录",
                value = formatCacheBytes(cacheBytes),
                showChevron = false,
                onClick = {
                    scope.launch {
                        val freed = onClearCache()
                        cacheBytes = onMeasureCache()
                        Toast.makeText(
                            context,
                            if (freed > 0L) "已清理 ${formatCacheBytes(freed)} 缓存" else "当前暂无可清理缓存",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            )

            MausSettingNavRow(
                title = "当前版本",
                value = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                showChevron = false,
                onClick = {
                    Toast.makeText(context, "GrokMausBot v${BuildConfig.VERSION_NAME}", Toast.LENGTH_SHORT).show()
                }
            )

            MausSettingNavRow(
                title = "测试与诊断",
                subtitle = "通知审批测试、Demo 预览与连接诊断",
                onClick = onOpenDiagnostics
            )
        }

        Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

private fun formatCacheBytes(bytes: Long): String {
    if (bytes <= 1024L) return "0 KB"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "${kb.toInt()} KB"
    val mb = kb / 1024.0
    return String.format(java.util.Locale.getDefault(), "%.1f MB", mb)
}
