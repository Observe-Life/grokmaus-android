package com.grokmaus.android.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grokmaus.android.data.AppUiState
import com.grokmaus.android.data.ModelOption
import com.grokmaus.android.data.VoiceOption
import com.grokmaus.android.data.WireBot
import com.grokmaus.android.data.orderModelsWithSelectedFirst
import com.grokmaus.android.ui.components.BotMascotAvatar
import com.grokmaus.android.ui.components.MAUS_COLOR_PALETTE
import com.grokmaus.android.ui.components.MascotShape
import com.grokmaus.android.ui.components.MausSectionCard
import com.grokmaus.android.ui.components.MausSectionTitle
import com.grokmaus.android.ui.components.MausSettingNavRow
import com.grokmaus.android.ui.components.MausSettingSwitchRow
import com.grokmaus.android.ui.components.MausTextField
import com.grokmaus.android.ui.components.MausTopBar
import com.grokmaus.android.ui.components.pressScaleClickable
import com.grokmaus.android.ui.components.resolveMascotShape
import com.grokmaus.android.ui.theme.MausDimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BotSettingsScreen(
    bot: WireBot,
    uiState: AppUiState,
    onBack: () -> Unit,
    onFetchVoices: suspend () -> List<VoiceOption>,
    onSaveProfile: suspend (
        name: String,
        title: String,
        description: String,
        soul: String?,
        notifications: Boolean,
        speakReplies: Boolean,
        voice: String?
    ) -> Result<Unit>,
    onUpdateMascot: suspend (color: String, mascotBody: String, mascotFaceColor: String) -> Result<Unit>,
    onUploadPhotoAvatar: suspend (mime: String, bytes: ByteArray, fileName: String) -> Result<Unit>,
    onTogglePin: () -> Unit,
    onSelectModel: suspend (ModelOption) -> Result<Unit>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var name by remember(bot.id) { mutableStateOf(bot.name) }
    var title by remember(bot.id) { mutableStateOf(bot.title.orEmpty()) }
    var description by remember(bot.id) { mutableStateOf(bot.description.orEmpty()) }
    var soul by remember(bot.id) { mutableStateOf(bot.soul.orEmpty()) }
    var notifications by remember(bot.id) { mutableStateOf(bot.notifications != false) }
    var speakReplies by remember(bot.id) { mutableStateOf(bot.speakReplies == true) }
    var selectedVoice by remember(bot.id) { mutableStateOf(bot.voice.orEmpty()) }

    var selectedShape by remember(bot.id, bot.mascotBody, bot.mascot) {
        mutableStateOf(resolveMascotShape(bot.effectiveMascotBody(), bot.id))
    }
    var selectedColorName by remember(bot.id, bot.color, bot.mascotBodyColor, bot.mascot) {
        mutableStateOf(bot.effectiveMascotColor()?.takeIf { it.isNotBlank() } ?: "black")
    }
    var selectedEyeColor by remember(bot.id, bot.mascotFaceColor, bot.mascot) {
        mutableStateOf(if (bot.effectiveMascotFaceColor().equals("black", ignoreCase = true)) "black" else "white")
    }
    var previewAsMascot by remember(bot.id, bot.avatarUrl, bot.avatar) {
        mutableStateOf(bot.effectiveAvatarUrl() == null)
    }

    var voices by remember { mutableStateOf<List<VoiceOption>>(emptyList()) }
    var showModelSheet by remember { mutableStateOf(false) }
    var showVoiceSheet by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(bot.id) {
        voices = onFetchVoices()
    }

    val photoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                isSaving = true
                val readRes = withContext(Dispatchers.IO) {
                    runCatching {
                        val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: throw IllegalStateException("无法读取照片")
                        mime to bytes
                    }
                }
                readRes.onSuccess { (mime, bytes) ->
                    onUploadPhotoAvatar(mime, bytes, "avatar_${System.currentTimeMillis()}.jpg")
                        .onSuccess { Toast.makeText(context, "头像已同步到电脑端", Toast.LENGTH_SHORT).show() }
                        .onFailure { Toast.makeText(context, it.message ?: "上传头像失败", Toast.LENGTH_SHORT).show() }
                }.onFailure {
                    Toast.makeText(context, it.message ?: "读取照片失败", Toast.LENGTH_SHORT).show()
                }
                isSaving = false
            }
        }
    }

    val surfaceColor = MaterialTheme.colorScheme.background
    val cardElevatedColor = MaterialTheme.colorScheme.surface
    val primaryText = MaterialTheme.colorScheme.onBackground
    val secondaryText = MaterialTheme.colorScheme.onSurfaceVariant
    val softSurface = MaterialTheme.colorScheme.surfaceVariant
    val borderColor = MaterialTheme.colorScheme.outline

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(surfaceColor)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Box(modifier = Modifier.padding(horizontal = MausDimens.ScreenHorizontal)) {
            MausTopBar(
                title = "机器人设置",
                onBack = onBack,
                trailing = {
                    Box(
                        modifier = Modifier
                            .pressScaleClickable(enabled = !isSaving && name.isNotBlank()) {
                                scope.launch {
                                    isSaving = true
                                    onSaveProfile(
                                        name.trim(),
                                        title.trim(),
                                        description.trim(),
                                        soul.takeIf { it.isNotBlank() || bot.soul != null },
                                        notifications,
                                        speakReplies,
                                        selectedVoice.ifBlank { null }
                                    ).onSuccess {
                                        Toast.makeText(context, "已保存并同步", Toast.LENGTH_SHORT).show()
                                    }.onFailure {
                                        Toast.makeText(context, it.message ?: "保存失败", Toast.LENGTH_SHORT).show()
                                    }
                                    isSaving = false
                                }
                            }
                            .clip(RoundedCornerShape(MausDimens.RadiusPill))
                            .background(MaterialTheme.colorScheme.primary)
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Text(
                                text = "保存",
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = MausDimens.ScreenHorizontal, vertical = 6.dp)
        ) {
            // Section 1: Avatar & Appearance
            MausSectionTitle("外观与头像")
            MausSectionCard(verticalSpacing = 12.dp) {
                val previewBot = if (previewAsMascot) {
                    bot.copy(
                        avatarUrl = null,
                        avatar = null,
                        avatarCrop = "mascot",
                        color = selectedColorName,
                        mascotBody = selectedShape.wireId,
                        mascotBodyColor = selectedColorName,
                        mascotFaceColor = selectedEyeColor
                    )
                } else {
                    bot
                }
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    BotMascotAvatar(
                        bot = previewBot,
                        size = 84.dp,
                        baseUrl = uiState.activeConnection?.baseUrl,
                        authToken = uiState.activeConnection?.token
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(MausDimens.RadiusItem))
                            .background(cardElevatedColor)
                            .clickable(enabled = !isSaving) {
                                photoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, tint = primaryText, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("相册换头像", color = primaryText, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(MausDimens.RadiusItem))
                            .background(cardElevatedColor)
                            .clickable(enabled = !isSaving) {
                                previewAsMascot = true
                                scope.launch {
                                    isSaving = true
                                    onUpdateMascot(selectedColorName, selectedShape.wireId, selectedEyeColor)
                                        .onSuccess { Toast.makeText(context, "小怪兽外观已同步", Toast.LENGTH_SHORT).show() }
                                        .onFailure { Toast.makeText(context, it.message ?: "同步失败", Toast.LENGTH_SHORT).show() }
                                    isSaving = false
                                }
                            }
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Face, contentDescription = null, tint = primaryText, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("应用小怪兽", color = primaryText, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                    }
                }

                Text(
                    text = "小怪兽形态",
                    color = secondaryText,
                    fontSize = 12.5.sp
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MascotShape.entries.forEach { shape ->
                        val active = shape == selectedShape
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(MausDimens.RadiusItem))
                                .background(if (active) cardElevatedColor else Color.Transparent)
                                .border(
                                    width = if (active) 1.dp else 0.dp,
                                    color = if (active) primaryText.copy(alpha = 0.25f) else Color.Transparent,
                                    shape = RoundedCornerShape(MausDimens.RadiusItem)
                                )
                                .clickable {
                                    previewAsMascot = true
                                    selectedShape = shape
                                    scope.launch {
                                        onUpdateMascot(selectedColorName, shape.wireId, selectedEyeColor)
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            BotMascotAvatar(
                                bot = bot.copy(
                                    avatarUrl = null,
                                    avatar = null,
                                    avatarCrop = "mascot",
                                    color = selectedColorName,
                                    mascotBody = shape.wireId,
                                    mascotBodyColor = selectedColorName,
                                    mascotFaceColor = selectedEyeColor
                                ),
                                size = 34.dp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(shape.displayName, color = primaryText, fontSize = 11.sp)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("配色与眼睛", color = secondaryText, fontSize = 12.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("white" to "白眼", "black" to "黑眼").forEach { (id, label) ->
                            val active = selectedEyeColor == id
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(MausDimens.RadiusPill))
                                    .background(if (active) primaryText else cardElevatedColor)
                                    .clickable {
                                        previewAsMascot = true
                                        selectedEyeColor = id
                                        scope.launch {
                                            onUpdateMascot(selectedColorName, selectedShape.wireId, id)
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = if (active) surfaceColor else primaryText,
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MAUS_COLOR_PALETTE.forEach { (colorName, colorVal) ->
                        val active = selectedColorName.equals(colorName, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(colorVal)
                                .border(
                                    width = if (active) 2.5.dp else 0.8.dp,
                                    color = if (active) primaryText else borderColor,
                                    shape = CircleShape
                                )
                                .clickable {
                                    previewAsMascot = true
                                    selectedColorName = colorName
                                    scope.launch {
                                        onUpdateMascot(colorName, selectedShape.wireId, selectedEyeColor)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (active) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = colorName,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(MausDimens.SectionSpacing))

            // Section 2: Identity & Soul
            MausSectionTitle("身份与人设")
            MausSectionCard(verticalSpacing = 12.dp) {
                MausTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = "Bot 名称",
                    singleLine = true
                )
                MausTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = "职责头衔",
                    singleLine = true
                )
                MausTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = "简介",
                    maxLines = 3
                )
                MausTextField(
                    value = soul,
                    onValueChange = { soul = it },
                    label = "人设与工作指令（Soul / Instructions）",
                    placeholder = "告诉这个 Bot 它的角色定位、工作规范与汇报风格...",
                    minLines = 3,
                    maxLines = 8
                )
            }

            Spacer(modifier = Modifier.height(MausDimens.SectionSpacing))

            // Section 3: Model, Behavior & Voice
            MausSectionTitle("模型、通知与语音")
            MausSectionCard(verticalSpacing = 8.dp) {
                MausSettingNavRow(
                    title = "当前模型",
                    value = bot.modelSelection?.label ?: bot.modelSelection?.model ?: "默认模型",
                    onClick = { showModelSheet = true }
                )

                MausSettingNavRow(
                    title = "专属语音音色",
                    value = voices.firstOrNull { it.id == selectedVoice }?.label
                        ?: selectedVoice.ifBlank { "跟随系统默认音色" },
                    onClick = { showVoiceSheet = true }
                )

                MausSettingNavRow(
                    title = "审批模式",
                    value = when {
                        bot.approvalMode == "full" || bot.autoApprove == true -> "自动放行 (Auto)"
                        !bot.approvalMode.isNullOrBlank() -> bot.approvalMode
                        else -> "每次关键操作前询问我"
                    },
                    showChevron = false,
                    onClick = {}
                )

                MausSettingSwitchRow(
                    title = "置顶到首页顶部",
                    subtitle = "在首页三列大头像区优先显示",
                    checked = bot.pinned == true,
                    onCheckedChange = { onTogglePin() }
                )

                MausSettingSwitchRow(
                    title = "接收该 Bot 通知",
                    subtitle = "回复完成或请求审批时推送通知",
                    checked = notifications,
                    onCheckedChange = { notifications = it }
                )

                MausSettingSwitchRow(
                    title = "自动朗读该 Bot 回复",
                    subtitle = "收到完整回复后自动播放语音",
                    checked = speakReplies,
                    onCheckedChange = { speakReplies = it }
                )
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }

    if (showModelSheet) {
        ModalBottomSheet(
            onDismissRequest = { showModelSheet = false },
            containerColor = surfaceColor,
            shape = RoundedCornerShape(topStart = MausDimens.RadiusContainer, topEnd = MausDimens.RadiusContainer)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("切换 ${bot.name} 的模型", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = primaryText)
                Spacer(modifier = Modifier.height(4.dp))
                val (pinnedSelected, remainingModels) = orderModelsWithSelectedFirst(
                    uiState.availableModels,
                    bot.modelSelection
                )
                if (pinnedSelected != null) {
                    Text(
                        text = "当前使用",
                        color = secondaryText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 6.dp, top = 4.dp, bottom = 2.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(MausDimens.RadiusItem))
                            .background(softSurface)
                            .clickable {
                                showModelSheet = false
                                scope.launch {
                                    onSelectModel(pinnedSelected)
                                        .onSuccess { Toast.makeText(context, "模型已切换", Toast.LENGTH_SHORT).show() }
                                        .onFailure { Toast.makeText(context, it.message ?: "切换失败", Toast.LENGTH_SHORT).show() }
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pinnedSelected.label.ifBlank { pinnedSelected.model },
                                color = primaryText,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(pinnedSelected.effectiveCategory(), color = secondaryText, fontSize = 12.sp)
                        }
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = primaryText, modifier = Modifier.size(18.dp))
                    }
                }

                var lastCategory: String? = null
                remainingModels.forEach { option ->
                    val category = option.effectiveCategory()
                    if (category != lastCategory) {
                        lastCategory = category
                        Text(
                            text = if (option.available) category else "$category（未就绪）",
                            color = secondaryText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 2.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(MausDimens.RadiusItem))
                            .background(Color.Transparent)
                            .clickable {
                                showModelSheet = false
                                scope.launch {
                                    onSelectModel(option)
                                        .onSuccess { Toast.makeText(context, "模型已切换", Toast.LENGTH_SHORT).show() }
                                        .onFailure { Toast.makeText(context, it.message ?: "切换失败", Toast.LENGTH_SHORT).show() }
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = option.label.ifBlank { option.model },
                                color = if (option.available) primaryText else secondaryText,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                            if (!option.available) {
                                Text("当前引擎不可用", color = secondaryText, fontSize = 12.sp)
                            } else if (option.isDefault) {
                                Text("默认推荐", color = secondaryText, fontSize = 12.sp)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }

    if (showVoiceSheet) {
        ModalBottomSheet(
            onDismissRequest = { showVoiceSheet = false },
            containerColor = surfaceColor,
            shape = RoundedCornerShape(topStart = MausDimens.RadiusContainer, topEnd = MausDimens.RadiusContainer)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("选择专属音色", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = primaryText)
                Spacer(modifier = Modifier.height(4.dp))
                val list = listOf(VoiceOption("", "跟随系统默认音色", "使用全局或手机本地语音")) + voices
                list.forEach { v ->
                    val selected = selectedVoice == v.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(MausDimens.RadiusItem))
                            .background(if (selected) softSurface else Color.Transparent)
                            .clickable {
                                selectedVoice = v.id
                                showVoiceSheet = false
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(v.label, color = primaryText, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            if (!v.description.isNullOrBlank()) {
                                Text(v.description, color = secondaryText, fontSize = 12.5.sp)
                            }
                        }
                        if (selected) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = primaryText, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }
}
