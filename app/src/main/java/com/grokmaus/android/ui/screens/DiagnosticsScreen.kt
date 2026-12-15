package com.grokmaus.android.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import com.grokmaus.android.BuildConfig
import com.grokmaus.android.data.AppUiState
import com.grokmaus.android.data.ConnectionState
import com.grokmaus.android.ui.components.MausPrimaryButton
import com.grokmaus.android.ui.components.MausSecondaryButton
import com.grokmaus.android.ui.components.MausSectionCard
import com.grokmaus.android.ui.components.MausSectionTitle
import com.grokmaus.android.ui.components.MausSettingNavRow
import com.grokmaus.android.ui.components.MausTopBar
import com.grokmaus.android.ui.theme.MausColors
import com.grokmaus.android.ui.theme.MausDimens

@Composable
fun DiagnosticsScreen(
    uiState: AppUiState,
    onBack: () -> Unit,
    onEnterDemo: () -> Unit,
    onSendTestApprovalNotification: () -> Unit,
    onSendTestQuestionNotification: () -> Unit
) {
    val context = LocalContext.current
    var notifGranted by remember {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notifGranted = granted || NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (notifGranted) {
            pendingAction?.invoke()
            Toast.makeText(context, "已发送，请下拉通知栏测试交互", Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(context, "请先开启系统通知权限", Toast.LENGTH_SHORT).show()
        }
        pendingAction = null
    }

    fun dispatchTestNotification(action: () -> Unit) {
        val enabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        notifGranted = enabled
        if (enabled) {
            action()
            Toast.makeText(context, "已发送，请下拉通知栏测试交互", Toast.LENGTH_LONG).show()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pendingAction = action
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            context.startActivity(intent)
        }
    }

    val surfaceColor = MaterialTheme.colorScheme.background
    val primaryText = MaterialTheme.colorScheme.onBackground
    val secondaryText = MaterialTheme.colorScheme.onSurfaceVariant
    val surfacePure = MaterialTheme.colorScheme.surface
    val isDemo = uiState.activeConnection?.isDemo == true

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(surfaceColor)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Box(modifier = Modifier.padding(horizontal = MausDimens.ScreenHorizontal)) {
            MausTopBar(title = "测试与实验室", onBack = onBack)
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = MausDimens.ScreenHorizontal)
        ) {
            Spacer(modifier = Modifier.height(6.dp))

        // Group 1: Notification approval & quick reply test
        MausSectionTitle("通知栏交互测试")
        MausSectionCard {
            MausSettingNavRow(
                title = "系统通知权限",
                subtitle = if (notifGranted) "已允许横幅与通知栏按钮审批" else "未开启，点击前往授权",
                value = if (notifGranted) "已开启" else "去开启",
                valueColor = if (notifGranted) MausColors.AccentGreen else MausColors.AccentRed,
                leadingIcon = Icons.Rounded.NotificationsActive,
                leadingTint = if (notifGranted) MausColors.AccentGreen else primaryText,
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MausPrimaryButton(
                    label = "测试审批通知",
                    onClick = { dispatchTestNotification(onSendTestApprovalNotification) },
                    modifier = Modifier.weight(1f)
                )
                MausSecondaryButton(
                    label = "测试提问通知",
                    onClick = { dispatchTestNotification(onSendTestQuestionNotification) },
                    containerColor = surfacePure,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(MausDimens.SectionSpacing))

        // Group 2: Demo Sandbox
        MausSectionTitle("Demo 预览模式")
        MausSectionCard {
            Text(
                text = if (isDemo) "当前已处于本地 Demo 模拟体验模式" else "离线预览机器人对话、长按菜单与通知审批流程",
                color = secondaryText,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
            MausSecondaryButton(
                label = if (isDemo) "刷新并返回 Demo 首页" else "切换到 Demo 预览模式",
                containerColor = surfacePure,
                onClick = {
                    onEnterDemo()
                    Toast.makeText(context, "已切换到 Demo 预览模式", Toast.LENGTH_SHORT).show()
                }
            )
        }

        Spacer(modifier = Modifier.height(MausDimens.SectionSpacing))

        // Group 3: Connection & Build Diagnostics
        MausSectionTitle("连接与版本诊断")
        MausSectionCard {
            DiagnosticInfoRow(
                label = "连接状态",
                value = uiState.statusMessage,
                valueColor = when (uiState.connectionState) {
                    ConnectionState.CONNECTED -> MausColors.AccentGreen
                    ConnectionState.ERROR -> MausColors.AccentRed
                    else -> secondaryText
                }
            )
            DiagnosticInfoRow(
                label = "当前主机",
                value = when {
                    uiState.activeConnection == null -> "未连接"
                    uiState.activeConnection.isDemo -> "Demo 本地沙盒"
                    else -> uiState.activeConnection.baseUrl
                }
            )
            DiagnosticInfoRow(
                label = "守护服务",
                value = if (uiState.keepAliveEnabled) "已启用后台长连接" else "已关闭"
            )
            DiagnosticInfoRow(
                label = "客户端版本",
                value = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
            )
        }

        Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
private fun DiagnosticInfoRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color? = null
) {
    val primaryText = MaterialTheme.colorScheme.onBackground
    val secondaryText = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = secondaryText,
            fontSize = 13.5.sp
        )
        Text(
            text = value,
            color = valueColor ?: primaryText,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium
        )
    }
}
