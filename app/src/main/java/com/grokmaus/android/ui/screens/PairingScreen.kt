package com.grokmaus.android.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grokmaus.android.data.ParsedPairingInvite
import com.grokmaus.android.data.PairingParser
import com.grokmaus.android.ui.components.MausPrimaryButton
import com.grokmaus.android.ui.components.MausSecondaryButton
import com.grokmaus.android.ui.components.MausSectionCard
import com.grokmaus.android.ui.components.MausTextField
import com.grokmaus.android.ui.components.MausTopBar
import com.grokmaus.android.ui.theme.MausColors
import com.grokmaus.android.ui.theme.MausDimens
import com.grokmaus.android.ui.theme.isMausDarkTheme
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.launch

@Composable
fun PairingScreen(
    canGoBack: Boolean,
    initialLink: String?,
    onBack: () -> Unit,
    onPairInvite: suspend (ParsedPairingInvite) -> Result<Unit>,
    onEnterDemo: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(if (initialLink.isNullOrBlank()) 0 else 1) }
    var linkInput by remember { mutableStateOf(initialLink.orEmpty()) }
    var manualAddress by remember { mutableStateOf("192.168.1.") }
    var manualCode by remember { mutableStateOf("") }
    var isPairing by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val qrLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (!contents.isNullOrBlank()) {
            linkInput = contents
            selectedTab = 1
            errorMsg = null
            PairingParser.parse(contents).onSuccess { invite ->
                isPairing = true
                scope.launch {
                    onPairInvite(invite)
                        .onFailure { err -> errorMsg = err.message }
                    isPairing = false
                }
            }.onFailure { err ->
                errorMsg = err.message
            }
        }
    }

    val surfaceColor = MaterialTheme.colorScheme.background
    val primaryText = MaterialTheme.colorScheme.onBackground
    val secondaryText = MaterialTheme.colorScheme.onSurfaceVariant
    val sectionBg = MausColors.sectionBackground(isMausDarkTheme())

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(surfaceColor)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Box(modifier = Modifier.padding(horizontal = MausDimens.ScreenHorizontal)) {
            MausTopBar(
                title = "连接电脑端 OpenMausBot",
                onBack = if (canGoBack) onBack else null
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = MausDimens.ScreenHorizontal)
        ) {
            Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "在电脑端 OpenMausBot 设置中打开手机配对二维码，或使用 Tailscale / 局域网地址连接。",
            color = secondaryText,
            fontSize = 13.5.sp,
            lineHeight = 19.sp
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Segmented Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(MausDimens.RadiusContainer))
                .background(sectionBg)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf("扫码配对", "粘贴链接", "手动连接").forEachIndexed { idx, label ->
                val active = selectedTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(MausDimens.RadiusItem))
                        .background(if (active) surfaceColor else Color.Transparent)
                        .clickable {
                            selectedTab = idx
                            errorMsg = null
                        }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (active) primaryText else secondaryText,
                        fontSize = 13.5.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        when (selectedTab) {
            0 -> {
                MausSectionCard(
                    contentPadding = PaddingValues(22.dp),
                    verticalSpacing = 0.dp
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCodeScanner,
                            contentDescription = null,
                            tint = primaryText,
                            modifier = Modifier.size(54.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "离线极速扫码",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryText
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "不依赖 Google 框架，直接扫描电脑端生成的 openmausbot://pair 二维码",
                            fontSize = 13.sp,
                            color = secondaryText,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        MausPrimaryButton(
                            label = "打开相机扫码",
                            loading = isPairing,
                            onClick = {
                                val opts = ScanOptions().apply {
                                    setCaptureActivity(PortraitCaptureActivity::class.java)
                                    setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                    setPrompt("对准电脑端 OpenMausBot 配对二维码")
                                    setBeepEnabled(false)
                                    setOrientationLocked(true)
                                }
                                qrLauncher.launch(opts)
                            }
                        )
                    }
                }
            }

            1 -> {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MausTextField(
                        value = linkInput,
                        onValueChange = {
                            linkInput = it
                            errorMsg = null
                        },
                        label = "配对链接",
                        placeholder = "openmausbot://pair?... 或 https://.../pair#code=...",
                        minLines = 3,
                        maxLines = 5
                    )
                    MausPrimaryButton(
                        label = "解析并连接",
                        loading = isPairing,
                        onClick = {
                            PairingParser.parse(linkInput).onSuccess { invite ->
                                isPairing = true
                                errorMsg = null
                                scope.launch {
                                    onPairInvite(invite)
                                        .onFailure { err -> errorMsg = err.message }
                                    isPairing = false
                                }
                            }.onFailure { err ->
                                errorMsg = err.message
                            }
                        }
                    )
                }
            }

            2 -> {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MausTextField(
                        value = manualAddress,
                        onValueChange = {
                            manualAddress = it
                            errorMsg = null
                        },
                        label = "电脑端地址 (IP:端口 或 HTTPS 域名)",
                        placeholder = "192.168.1.10:8810 或 https://mac.tailnet.ts.net",
                        singleLine = true
                    )
                    MausTextField(
                        value = manualCode,
                        onValueChange = {
                            manualCode = it
                            errorMsg = null
                        },
                        label = "6 位配对码或 Token",
                        placeholder = "例如 123456",
                        singleLine = true
                    )
                    MausPrimaryButton(
                        label = "测试并配对",
                        loading = isPairing,
                        onClick = {
                            PairingParser.parse(manualCode, manualAddress).onSuccess { invite ->
                                isPairing = true
                                errorMsg = null
                                scope.launch {
                                    onPairInvite(invite)
                                        .onFailure { err -> errorMsg = err.message }
                                    isPairing = false
                                }
                            }.onFailure { err ->
                                errorMsg = err.message
                            }
                        }
                    )
                }
            }
        }

        if (!errorMsg.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(MausDimens.RadiusItem))
                    .background(MausColors.AccentRed.copy(alpha = 0.1f))
                    .padding(14.dp)
            ) {
                Text(
                    text = errorMsg.orEmpty(),
                    color = MausColors.AccentRed,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        MausSecondaryButton(
            label = "先用 Demo 模式预览界面与通知审批",
            containerColor = sectionBg,
            onClick = {
                onEnterDemo()
                Toast.makeText(context, "已进入 Demo 体验模式", Toast.LENGTH_SHORT).show()
            }
        )

        Spacer(modifier = Modifier.height(28.dp))
        }
    }
}
