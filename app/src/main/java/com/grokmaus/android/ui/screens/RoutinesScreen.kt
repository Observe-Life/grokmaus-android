package com.grokmaus.android.ui.screens

import android.widget.Toast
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grokmaus.android.data.AppUiState
import com.grokmaus.android.data.WireRoutine
import com.grokmaus.android.data.WireRoutineSchedule
import com.grokmaus.android.ui.components.BotMascotAvatar
import com.grokmaus.android.ui.components.MausEmptyState
import com.grokmaus.android.ui.components.MausPrimaryButton
import com.grokmaus.android.ui.components.MausSectionCard
import com.grokmaus.android.ui.components.MausSegmentedControl
import com.grokmaus.android.ui.components.MausSettingSwitchRow
import com.grokmaus.android.ui.components.MausSwitch
import com.grokmaus.android.ui.components.MausTextField
import com.grokmaus.android.ui.components.MausTopBar
import com.grokmaus.android.ui.components.pressScaleClickable
import com.grokmaus.android.ui.theme.MausColors
import com.grokmaus.android.ui.theme.MausDimens
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoutinesScreen(
    uiState: AppUiState,
    onBack: () -> Unit,
    onRefresh: suspend () -> Result<Unit>,
    onToggleEnabled: suspend (routineId: String, enabled: Boolean) -> Result<Unit>,
    onRunNow: suspend (routineId: String) -> Result<Unit>,
    onSaveRoutine: suspend (
        existingId: String?,
        name: String,
        prompt: String,
        botId: String,
        enabled: Boolean,
        schedule: WireRoutineSchedule
    ) -> Result<Unit>,
    onDeleteRoutine: suspend (routineId: String) -> Result<Unit>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }
    var editingRoutine by remember { mutableStateOf<WireRoutine?>(null) }
    var showEditorSheet by remember { mutableStateOf(false) }
    var deletingRoutine by remember { mutableStateOf<WireRoutine?>(null) }

    LaunchedEffect(Unit) {
        scope.launch { onRefresh() }
    }

    val surfaceColor = MaterialTheme.colorScheme.background
    val primaryText = MaterialTheme.colorScheme.onBackground
    val secondaryText = MaterialTheme.colorScheme.onSurfaceVariant
    val softSurface = MaterialTheme.colorScheme.surfaceVariant

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(surfaceColor)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = MausDimens.ScreenHorizontal)
    ) {
        MausTopBar(
            title = "定时任务",
            onBack = onBack,
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .pressScaleClickable {
                                if (isRefreshing) return@pressScaleClickable
                                isRefreshing = true
                                scope.launch {
                                    onRefresh()
                                    isRefreshing = false
                                }
                            }
                            .clip(CircleShape)
                            .background(softSurface),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(strokeWidth = 1.8.dp, color = primaryText, modifier = Modifier.size(16.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "刷新",
                                tint = primaryText,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .pressScaleClickable {
                                editingRoutine = null
                                showEditorSheet = true
                            }
                            .clip(CircleShape)
                            .background(primaryText),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "新建定时任务",
                            tint = surfaceColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        )

        Spacer(modifier = Modifier.height(6.dp))

        if (uiState.routines.isEmpty()) {
            MausEmptyState(
                title = "暂无定时任务",
                subtitle = "点击右上角 + 创建每日简报、定时巡检或周期任务"
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(uiState.routines, key = { it.id }) { routine ->
                    val bot = uiState.bots.firstOrNull { it.id == routine.botId }
                    MausSectionCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (bot != null) {
                                BotMascotAvatar(
                                    bot = bot,
                                    size = 36.dp,
                                    baseUrl = uiState.activeConnection?.baseUrl,
                                    authToken = uiState.activeConnection?.token
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = routine.name.ifBlank { "未命名定时任务" },
                                    color = primaryText,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${bot?.name ?: routine.botId} · ${routine.schedule.describeLabel()}",
                                    color = secondaryText,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            MausSwitch(
                                checked = routine.enabled,
                                onCheckedChange = { next ->
                                    scope.launch {
                                        onToggleEnabled(routine.id, next).onFailure {
                                            Toast.makeText(context, "切换失败：${it.message}", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            )
                        }

                        if (routine.prompt.isNotBlank()) {
                            Text(
                                text = routine.prompt,
                                color = secondaryText,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(MausDimens.RadiusPill))
                                    .background(softSurface)
                                    .pressScaleClickable {
                                        scope.launch {
                                            onRunNow(routine.id).onSuccess {
                                                Toast.makeText(context, "已触发立即执行", Toast.LENGTH_SHORT).show()
                                            }.onFailure {
                                                Toast.makeText(context, "执行失败：${it.message}", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = primaryText,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("立即运行", color = primaryText, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                            }

                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(MausDimens.RadiusPill))
                                    .background(softSurface)
                                    .pressScaleClickable {
                                        editingRoutine = routine
                                        showEditorSheet = true
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = null,
                                    tint = primaryText,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("编辑", color = primaryText, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                            }

                            Spacer(modifier = Modifier.weight(1f))

                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .clickable { deletingRoutine = routine },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "删除定时任务",
                                    tint = MausColors.AccentRed,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (deletingRoutine != null) {
        val target = deletingRoutine!!
        AlertDialog(
            onDismissRequest = { deletingRoutine = null },
            title = { Text("删除定时任务") },
            text = { Text("确定要删除「${target.name}」吗？此操作不可撤销。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        deletingRoutine = null
                        scope.launch {
                            onDeleteRoutine(target.id).onFailure {
                                Toast.makeText(context, "删除失败：${it.message}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                ) {
                    Text("删除", color = MausColors.AccentRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingRoutine = null }) {
                    Text("取消")
                }
            }
        )
    }

    if (showEditorSheet) {
        RoutineEditorSheet(
            initial = editingRoutine,
            uiState = uiState,
            onDismiss = { showEditorSheet = false },
            onSave = { name, prompt, botId, enabled, schedule ->
                scope.launch {
                    onSaveRoutine(editingRoutine?.id, name, prompt, botId, enabled, schedule)
                        .onSuccess {
                            showEditorSheet = false
                            Toast.makeText(context, "定时任务已保存", Toast.LENGTH_SHORT).show()
                        }
                        .onFailure {
                            Toast.makeText(context, "保存失败：${it.message}", Toast.LENGTH_SHORT).show()
                        }
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoutineEditorSheet(
    initial: WireRoutine?,
    uiState: AppUiState,
    onDismiss: () -> Unit,
    onSave: (name: String, prompt: String, botId: String, enabled: Boolean, schedule: WireRoutineSchedule) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var prompt by remember { mutableStateOf(initial?.prompt.orEmpty()) }
    var selectedBotId by remember {
        mutableStateOf(initial?.botId?.takeIf { it.isNotBlank() } ?: uiState.bots.firstOrNull()?.id.orEmpty())
    }
    var enabled by remember { mutableStateOf(initial?.enabled ?: true) }
    var scheduleType by remember {
        mutableStateOf(
            when (initial?.schedule?.type?.lowercase()) {
                "interval" -> "interval"
                "cron" -> "cron"
                else -> "daily"
            }
        )
    }
    var dailyTime by remember { mutableStateOf(initial?.schedule?.time ?: "09:00") }
    var intervalMinutesText by remember { mutableStateOf((initial?.schedule?.everyMinutes ?: 60).toString()) }
    var cronText by remember { mutableStateOf(initial?.schedule?.cron ?: initial?.schedule?.expression ?: "0 9 * * 1-5") }

    val primaryText = MaterialTheme.colorScheme.onBackground
    val secondaryText = MaterialTheme.colorScheme.onSurfaceVariant
    val softSurface = MaterialTheme.colorScheme.surfaceVariant

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = MausDimens.ScreenHorizontal)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (initial == null) "新建定时任务" else "编辑定时任务",
                color = primaryText,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )

            MausTextField(
                value = name,
                onValueChange = { name = it },
                label = "任务名称",
                placeholder = "例如：晨间工作简报",
                singleLine = true
            )

            MausTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = "执行指令 (Prompt)",
                placeholder = "到点后希望 Bot 自动执行什么任务？",
                minLines = 3,
                maxLines = 6
            )

            if (uiState.bots.isNotEmpty()) {
                Text("执行 Bot", color = secondaryText, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    uiState.bots.take(4).forEach { bot ->
                        val chosen = bot.id == selectedBotId
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(MausDimens.RadiusPill))
                                .background(if (chosen) primaryText else softSurface)
                                .clickable { selectedBotId = bot.id }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = bot.name,
                                color = if (chosen) MaterialTheme.colorScheme.onPrimary else primaryText,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Text("执行周期", color = secondaryText, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            MausSegmentedControl(
                options = listOf("daily" to "每天", "interval" to "按间隔", "cron" to "Cron"),
                selected = scheduleType,
                onSelect = { scheduleType = it }
            )

            when (scheduleType) {
                "daily" -> {
                    MausTextField(
                        value = dailyTime,
                        onValueChange = { dailyTime = it },
                        label = "执行时间 (HH:mm)",
                        placeholder = "09:00",
                        singleLine = true
                    )
                }
                "interval" -> {
                    MausTextField(
                        value = intervalMinutesText,
                        onValueChange = { intervalMinutesText = it.filter { ch -> ch.isDigit() } },
                        label = "间隔分钟数 (至少 5 分钟)",
                        placeholder = "60",
                        singleLine = true
                    )
                }
                "cron" -> {
                    MausTextField(
                        value = cronText,
                        onValueChange = { cronText = it },
                        label = "Cron 表达式 (5 段)",
                        placeholder = "0 9 * * 1-5",
                        singleLine = true
                    )
                }
            }

            MausSettingSwitchRow(
                title = "启用此定时任务",
                checked = enabled,
                onCheckedChange = { enabled = it }
            )

            MausPrimaryButton(
                label = "保存定时任务",
                onClick = {
                    val n = name.trim()
                    val p = prompt.trim()
                    if (n.isEmpty() || p.isEmpty() || selectedBotId.isBlank()) {
                        Toast.makeText(context, "请填写任务名称、指令并选择执行 Bot", Toast.LENGTH_SHORT).show()
                        return@MausPrimaryButton
                    }
                    val schedule = when (scheduleType) {
                        "interval" -> WireRoutineSchedule(
                            type = "interval",
                            everyMinutes = (intervalMinutesText.toIntOrNull() ?: 60).coerceAtLeast(5),
                            anchorAt = System.currentTimeMillis()
                        )
                        "cron" -> WireRoutineSchedule(
                            type = "cron",
                            cron = cronText.trim().ifBlank { "0 9 * * *" }
                        )
                        else -> WireRoutineSchedule(
                            type = "daily",
                            time = dailyTime.trim().ifBlank { "09:00" },
                            weekdays = listOf(0, 1, 2, 3, 4, 5, 6)
                        )
                    }
                    onSave(n, p, selectedBotId, enabled, schedule)
                }
            )
        }
    }
}
