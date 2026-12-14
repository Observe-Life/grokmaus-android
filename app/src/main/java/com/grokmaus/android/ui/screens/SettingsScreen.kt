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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.grokmaus.android.data.AppUiState
import com.grokmaus.android.data.ConnectionState
import com.grokmaus.android.notify.MausNotifier
import com.grokmaus.android.ui.components.MausSectionCard
import com.grokmaus.android.ui.components.MausSectionTitle
import com.grokmaus.android.ui.components.MausSettingNavRow
import com.grokmaus.android.ui.components.MausSettingSwitchRow
import com.grokmaus.android.ui.components.MausTopBar
import com.grokmaus.android.ui.theme.MausColors
import com.grokmaus.android.ui.theme.MausDimens

@Composable
fun SettingsScreen(
    uiState: AppUiState,
    onBack: () -> Unit,
    onAddPairing: () -> Unit,
    onSwitchConnection: (String) -> Unit,
    onRemoveConnection: (String) -> Unit,
    onToggleKeepAlive: (Boolean) -> Unit,
    onToggleHideTools: (Boolean) -> Unit,
    onTogglePreferComputerVoice: (Boolean) -> Unit,
    onToggleAutoSpeakReplies: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onOpenDiagnostics: () -> Unit
) {
    val context = LocalContext.current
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
            .verticalScroll(rememberScrollState())
            .padding(horizontal = MausDimens.ScreenHorizontal)
    ) {
        MausTopBar(title = "设置", onBack = onBack)

        Spacer(modifier = Modifier.height(6.dp))

        // Section 1: Connected Computers
        MausSectionTitle("已配对电脑")
        MausSectionCard {
            Row(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val dotColor = when (uiState.connectionState) {
                    ConnectionState.CONNECTED -> MausColors.AccentGreen
                    ConnectionState.ERROR -> MausColors.AccentRed
                    else -> secondaryText
                }
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = uiState.statusMessage,
                    color = secondaryText,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            uiState.connections.forEach { conn ->
                val isActive = uiState.activeConnection?.id == conn.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(MausDimens.RadiusItem))
                        .background(if (isActive) cardElevatedColor else Color.Transparent)
                        .clickable { onSwitchConnection(conn.id) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = conn.name,
                            color = primaryText,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (conn.isDemo) "本地模拟体验" else conn.baseUrl,
                            color = secondaryText,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isActive) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "当前连接",
                            tint = MausColors.AccentGreen,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable { onRemoveConnection(conn.id) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "移除此连接",
                            tint = secondaryText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            MausSettingNavRow(
                title = "配对新电脑",
                leadingIcon = Icons.Rounded.Add,
                onClick = onAddPairing
            )
        }

        Spacer(modifier = Modifier.height(MausDimens.SectionSpacing))

        // Section 2: OPPO Anti-Kill & Notification Permissions
        MausSectionTitle("后台与通知")
        MausSectionCard {
            MausSettingSwitchRow(
                title = "后台长连接守护",
                subtitle = "单条静默 SSE 保活，无轮询低耗电",
                checked = uiState.keepAliveEnabled,
                onCheckedChange = onToggleKeepAlive
            )

            MausSettingNavRow(
                title = "系统通知权限",
                value = if (notifGranted) "已开启" else "去开启",
                valueColor = if (notifGranted) MausColors.AccentGreen else MausColors.AccentRed,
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

            MausSettingNavRow(
                title = "隐藏保活常驻通知",
                subtitle = "仅关闭保活状态通道，审批与回复通知照常弹出",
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

            MausSettingNavRow(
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

            MausSettingNavRow(
                title = "OPPO 后台保活指南",
                subtitle = "允许完全后台行为、自启动并在多任务锁定",
                value = "去设置",
                onClick = {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                    context.startActivity(intent)
                }
            )
        }

        Spacer(modifier = Modifier.height(MausDimens.SectionSpacing))

        // Section 3: Interaction, Chat & Voice Preferences
        MausSectionTitle("交互与语音")
        MausSectionCard {
            MausSettingSwitchRow(
                title = "触感震动反馈",
                subtitle = "长按菜单与关键点击时提供轻微震动",
                checked = uiState.hapticsEnabled,
                onCheckedChange = onToggleHaptics
            )

            MausSettingSwitchRow(
                title = "隐藏工具调用日志",
                subtitle = "只保留对话回复与审批卡片",
                checked = uiState.hideToolLogs,
                onCheckedChange = onToggleHideTools
            )

            MausSettingSwitchRow(
                title = "优先电脑端语音",
                subtitle = "未配置时自动降级本地 TTS",
                checked = uiState.preferComputerVoice,
                onCheckedChange = onTogglePreferComputerVoice
            )

            MausSettingSwitchRow(
                title = "自动朗读新回复",
                subtitle = "回复完成后自动语音播报",
                checked = uiState.autoSpeakReplies,
                onCheckedChange = onToggleAutoSpeakReplies
            )
        }

        Spacer(modifier = Modifier.height(MausDimens.SectionSpacing))

        // Section 4: More -> Diagnostics & Testing
        MausSectionTitle("更多")
        MausSectionCard {
            MausSettingNavRow(
                title = "测试与实验室",
                subtitle = "通知审批测试、Demo 预览与连接诊断",
                onClick = onOpenDiagnostics
            )
        }

        Spacer(modifier = Modifier.height(28.dp))
    }
}
