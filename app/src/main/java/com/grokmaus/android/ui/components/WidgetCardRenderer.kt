package com.grokmaus.android.ui.components

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.grokmaus.android.ui.theme.MausColors
import com.grokmaus.android.ui.theme.MausDimens
import com.grokmaus.android.ui.theme.isMausDarkTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * 富媒体交互卡（kind == "widget"）渲染器。
 *
 * 协议：服务端消息 `widget = {v:1, root, rev?, settled?}`（官方 packages/phone-protocol/src/widget.ts）；
 * 组件树与按压行为对照 MyMaus `lib/chat/widget_card.dart`（只借结构与行为），皮肤全部取本 app
 * 设计系统（MaterialTheme.colorScheme + MausColors + MausDimens）。全部 TextStyle 不设 fontFamily，
 * 只设 fontSize/FontWeight，保留系统 sans 字重管线（字重纪律）。
 *
 * 回传：POST messages + widgetAction（bot-messages.ts:241,318），由 MausRepository.respondWidgetPress 完成。
 */

private val WIDGET_FIELD_TYPES = setOf(
    "Select", "DatePicker", "TimePicker", "DayPicker", "Checkbox", "RadioGroup", "Input", "Textarea"
)
private val WIDGET_CLIENT_ACTIONS = setOf("open_url", "open_thread", "open_phone_pairing")
private val WIDGET_ROW_TYPES = setOf("ListViewItem", "Table.Row", "Row")
private val WIDGET_TEXT_TYPES = setOf("Text", "Title", "Caption", "Label")

/** 一次按压：ref / 展示 label / 服务端 action / tone（confirm|cancel|submit|null）。 */
data class WidgetPressSpec(
    val ref: String,
    val label: String,
    val action: JsonObject,
    val tone: String?
)

object WidgetTree {

    fun str(node: JsonObject, key: String): String? =
        (node[key] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }

    fun plain(node: JsonObject, key: String): String? =
        (node[key] as? JsonPrimitive)?.content

    fun bool(node: JsonObject, key: String): Boolean? =
        (node[key] as? JsonPrimitive)?.booleanOrNull

    fun num(node: JsonObject, key: String): Double? =
        (node[key] as? JsonPrimitive)?.doubleOrNull

    fun int(node: JsonObject, key: String): Int? =
        (node[key] as? JsonPrimitive)?.intOrNull

    fun obj(value: JsonElement?): JsonObject? = value as? JsonObject

    fun children(node: JsonObject): List<JsonObject> =
        (node["children"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()

    fun typeOf(node: JsonObject): String? = plain(node, "type")

    /** 深度优先前序遍历，产出与节点文档顺序一致（presses/firstText/字段收集都依赖此顺序）。 */
    fun walk(node: JsonObject, visit: (JsonObject, List<JsonObject>) -> Unit) {
        val stack: ArrayDeque<Pair<JsonObject, List<JsonObject>>> = ArrayDeque()
        stack.addLast(node to emptyList())
        while (stack.isNotEmpty()) {
            val (current, ancestors) = stack.removeLast()
            visit(current, ancestors)
            children(current).asReversed().forEach { child ->
                stack.addLast(child to ancestors + current)
            }
        }
    }

    fun firstText(node: JsonObject): String? {
        var found: String? = null
        walk(node) { child, _ ->
            if (found == null && typeOf(child) in WIDGET_TEXT_TYPES) {
                found = str(child, "value")
            }
        }
        return found
    }

    /** 全部可按压点，文档顺序：按钮/列表行按节点 id，然后根上的 confirm 与 cancel（widget_card.dart:87-160）。 */
    fun presses(root: JsonObject): List<WidgetPressSpec> {
        val found = mutableListOf<Pair<WidgetPressSpec, String?>>()
        walk(root) { node, ancestors ->
            when (typeOf(node)) {
                "Button" -> {
                    if (bool(node, "disabled") == true) return@walk
                    val form = ancestors.lastOrNull { typeOf(it) == "Form" }
                    val own = obj(node["onClickAction"])
                    val submitted = if (bool(node, "submit") == true) obj(form?.get("onSubmitAction")) else null
                    val action = own ?: submitted ?: return@walk
                    val row = ancestors.lastOrNull { typeOf(it) in WIDGET_ROW_TYPES }
                    found.add(
                        WidgetPressSpec(
                            ref = str(node, "id").orEmpty(),
                            label = str(node, "label").orEmpty(),
                            action = action,
                            tone = if (bool(node, "submit") == true) "submit" else null
                        ) to row?.let { firstText(it) }
                    )
                }
                "ListViewItem" -> {
                    val action = obj(node["onClickAction"]) ?: return@walk
                    found.add(
                        WidgetPressSpec(str(node, "id").orEmpty(), firstText(node).orEmpty(), action, null) to null
                    )
                }
            }
        }
        for (key in listOf("confirm", "cancel")) {
            val spec = obj(root[key]) ?: continue
            val action = obj(spec["action"]) ?: continue
            found.add(WidgetPressSpec(key, str(spec, "label").orEmpty(), action, key) to null)
        }
        val counts = mutableMapOf<String, Int>()
        found.forEach { counts[it.first.label] = (counts[it.first.label] ?: 0) + 1 }
        return found.map { (press, row) ->
            if (row != null && press.label.isNotEmpty() && (counts[press.label] ?: 0) > 1) {
                press.copy(label = "${press.label}: $row")
            } else press
        }
    }

    /** scope 内每个具名字段的初值（widget_card.dart:160-174 / widget.ts widgetInitialValues）。 */
    fun initialValues(scope: JsonObject): Map<String, Any> {
        val values = mutableMapOf<String, Any>()
        walk(scope) { node, _ ->
            val name = str(node, "name") ?: return@walk
            when (typeOf(node)) {
                "Checkbox" -> values[name] = bool(node, "defaultChecked") == true
                in WIDGET_FIELD_TYPES, "ListView" -> values[name] = str(node, "defaultValue").orEmpty()
            }
        }
        return values
    }

    /** 按压取值范围：最近的 Form，否则整棵树（widget_card.dart:176-186）。 */
    fun scopeFor(root: JsonObject, ref: String): JsonObject {
        var scope: JsonObject = root
        walk(root) { node, ancestors ->
            if (str(node, "id") == ref) {
                scope = ancestors.lastOrNull { typeOf(it) == "Form" } ?: root
            }
        }
        return scope
    }
}

/** scope（含根兜底）内的表单字段节点，按 name 去重。 */
internal fun widgetFieldNodes(scope: JsonObject, root: JsonObject): List<JsonObject> {
    val byName = LinkedHashMap<String, JsonObject>()
    WidgetTree.walk(scope) { node, _ ->
        val name = WidgetTree.str(node, "name") ?: return@walk
        if (WidgetTree.typeOf(node) in WIDGET_FIELD_TYPES || WidgetTree.typeOf(node) == "ListView") {
            byName.putIfAbsent(name, node)
        }
    }
    // 对照 MyMaus _press：只收 scope 范围内的字段，不补扫 root（scope === root 时自然覆盖全部）。
    return byName.values.toList()
}

/** collectPressValues 的产物：values 为null 表示被 required 拦截，missing 是缺失字段 label。 */
internal class PressValues(val values: JsonObject?, val missing: String?)

/**
 * 按压取值收集（纯函数，widget_card.dart:300-345 的 Kotlin 版）：
 * 取值顺序 edits → initial → 字段默认值（Checkbox=false，其余空串）；
 * requireFilled（tone 按压）时 required 字段为空/未勾选即拦截，返回缺失字段 label。
 */
internal fun collectPressValues(
    fields: List<JsonObject>,
    edits: Map<String, Any>,
    initial: Map<String, Any>,
    requireFilled: Boolean
): PressValues {
    val collected = mutableMapOf<String, JsonElement>()
    for (field in fields) {
        val name = WidgetTree.str(field, "name") ?: continue
        val raw: Any = edits[name]
            ?: initial[name]
            ?: if (WidgetTree.typeOf(field) == "Checkbox") false else ""
        if (requireFilled && WidgetTree.bool(field, "required") == true &&
            (raw == "" || raw == false)
        ) {
            return PressValues(null, WidgetTree.str(field, "label") ?: name)
        }
        collected[name] = if (raw is Boolean) JsonPrimitive(raw) else JsonPrimitive(raw.toString())
    }
    return PressValues(JsonObject(collected), null)
}

internal fun widgetFieldOptions(node: JsonObject): List<Pair<String, String>> =
    (node["options"] as? JsonArray)?.mapNotNull { option ->
        (option as? JsonObject)?.let {
            val value = WidgetTree.str(it, "value") ?: WidgetTree.str(it, "label") ?: return@mapNotNull null
            (WidgetTree.str(it, "label") ?: value) to value
        }
    }.orEmpty()

/** 新组件字号统一乘 LocalChatFontScale：设置特大字号时卡片文字跟着放大（方案交互纪律 3）。 */
@Composable
internal fun wSp(size: Number): TextUnit = (size.toDouble() * LocalChatFontScale.current.scale.toDouble()).sp

/** widget 内外链一律 https 且像公网域名（对照 MyMaus safeLink 行为）。 */
// N1：外链校验统一走 LinkPreview.kt 的 isSafeExternalHost（同一包，无需 import），
// 规则与 previewEligible 的主机部分一致（https、无 userinfo、host 含点、非 IP 字面量）。
internal fun widgetSafeLink(url: String?): String? {
    if (url.isNullOrBlank()) return null
    return if (isSafeExternalHost(url)) url else null
}

/** 渲染期间共享的状态与回调。 */
private class WidgetRenderContext(
    val root: JsonObject,
    val presses: Map<String, WidgetPressSpec>,
    val edits: MutableMap<String, Any>,
    val live: Boolean,
    val pressedRef: String?,
    val onEdit: (String, Any) -> Unit,
    val onOpenUrl: (String) -> Unit,
    val onNotice: (String) -> Unit,
    val onPressRef: (String) -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetCardMessage(
    payload: JsonObject,
    primaryText: Color,
    secondaryText: Color,
    borderColor: Color,
    onOpenUrl: (String) -> Unit,
    onPress: suspend (ref: String, values: JsonObject, rev: Int) -> Result<Unit>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val root = WidgetTree.obj(payload["root"]) ?: JsonObject(emptyMap())
    val rev = WidgetTree.int(payload, "rev") ?: WidgetTree.num(payload, "rev")?.toInt() ?: 0
    val serverSettled = WidgetTree.obj(payload["settled"])
    val pressList = remember(root) { WidgetTree.presses(root) }

    // rev 更新会重新编号节点：旧编辑全部作废（widget_card.dart:236-245）。
    val edits = remember(rev, root) {
        mutableStateMapOf<String, Any>().apply { putAll(WidgetTree.initialValues(root)) }
    }
    var pressedRef by remember(rev, root) { mutableStateOf<String?>(null) }
    var localSettledRef by remember(rev, root) { mutableStateOf<String?>(null) }

    fun notice(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    val settledRef = serverSettled?.let { WidgetTree.str(it, "ref") } ?: localSettledRef
    val cardBg = MausColors.sectionBackground(isMausDarkTheme())
    val cardShape = RoundedCornerShape(MausDimens.RadiusContainer)

    if (settledRef != null) {
        // 已答复：折叠为一行（widget.ts:90）。
        val label = serverSettled?.let { WidgetTree.str(it, "label") }
            ?: pressList.firstOrNull { it.ref == settledRef }?.label
            ?: "已答复"
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(cardBg)
                .border(0.8.dp, borderColor, cardShape)
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            WidgetTree.str(root, "title")?.let {
                Text(it, color = primaryText, fontSize = wSp(15), fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(modifier = Modifier.height(6.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(label, color = secondaryText, fontSize = wSp(13.5), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        return
    }

    val pressMap = remember(pressList) { pressList.associateBy { it.ref } }
    val ctx = WidgetRenderContext(
        root = root,
        presses = pressMap,
        edits = edits,
        live = pressedRef == null,
        pressedRef = pressedRef,
        onEdit = { name, value -> edits[name] = value },
        onOpenUrl = onOpenUrl,
        onNotice = ::notice,
        onPressRef = { ref ->
            val press = pressMap[ref] ?: return@WidgetRenderContext
            val actionType = WidgetTree.str(press.action, "type")
            if (WIDGET_CLIENT_ACTIONS.contains(actionType)) {
                when (actionType) {
                    "open_url" -> {
                        val url = WidgetTree.str(WidgetTree.obj(press.action["payload"]) ?: JsonObject(emptyMap()), "url")
                        // 与 MyMaus _press 一致：open_url 先过 safeLink，非 https/裸 IP/自定义 scheme 一律拒。
                        val safe = widgetSafeLink(url)
                        if (safe != null) onOpenUrl(safe) else notice("链接不可用或非 https")
                    }
                    else -> notice("该动作需要在电脑端打开")
                }
                return@WidgetRenderContext
            }
            if (pressedRef != null) return@WidgetRenderContext
            // 表单收集：最近 Form，否则全部字段；tone 按压要求 required 字段非空（widget_card.dart:300-345）。
            var valuesJson: JsonObject? = null
            if (press.tone != "cancel") {
                val scopeNode = WidgetTree.scopeFor(root, ref)
                val fields = widgetFieldNodes(scopeNode, root)
                val result = collectPressValues(
                    fields = fields,
                    edits = edits,
                    initial = WidgetTree.initialValues(scopeNode),
                    requireFilled = press.tone != null
                )
                if (result.missing != null) {
                    notice("请先填写「${result.missing}」")
                    return@WidgetRenderContext
                }
                valuesJson = result.values
            }
            val revNow = rev
            val values = valuesJson
            pressedRef = ref
            scope.launch {
                val result = runCatching { onPress(ref, values ?: JsonObject(emptyMap()), revNow) }
                pressedRef = null
                result.fold(
                    onSuccess = { localSettledRef = ref },
                    onFailure = { notice(it.message ?: "提交失败") }
                )
            }
        }
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(cardBg)
            .border(0.8.dp, borderColor, cardShape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        WidgetTree.str(root, "title")?.let {
            Text(it, color = primaryText, fontSize = wSp(15.5), fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        WidgetTree.str(root, "caption")?.let {
            Text(it, color = secondaryText, fontSize = wSp(13), maxLines = 4, overflow = TextOverflow.Ellipsis)
        }

        if (WidgetTree.typeOf(root) == "ListView") {
            WidgetListView(root, ctx)
        } else {
            WidgetTree.children(root).forEach { child ->
                WidgetNodeView(child, ctx)
            }
        }

        val confirm = pressMap["confirm"]
        val cancel = pressMap["cancel"]
        if (confirm != null || cancel != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (cancel != null) {
                    WidgetPillButton(
                        label = cancel.label,
                        ref = cancel.ref,
                        pressedRef = ctx.pressedRef,
                        enabled = ctx.live,
                        look = "outline",
                        modifier = Modifier,
                        onClick = { ctx.onPressRef(cancel.ref) }
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                if (confirm != null) {
                    WidgetPillButton(
                        label = confirm.label,
                        ref = confirm.ref,
                        pressedRef = ctx.pressedRef,
                        enabled = ctx.live,
                        look = "primary",
                        modifier = Modifier,
                        onClick = { ctx.onPressRef(confirm.ref) }
                    )
                }
            }
        }
    }
}

@Composable
private fun WidgetNodeView(node: JsonObject, ctx: WidgetRenderContext) {
    when (WidgetTree.typeOf(node)) {
        "Box" -> if (WidgetTree.str(node, "direction") == "row") WidgetRow(node, ctx) else WidgetCol(node, ctx)
        "Row" -> WidgetRow(node, ctx)
        "Col", "Form", "Transition" -> WidgetCol(node, ctx)
        "Spacer" -> {
            val size = (WidgetTree.num(node, "minSize") ?: 8.0).dp
            Row { Spacer(modifier = Modifier.size(size)) }
        }
        "Divider" -> HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.padding(vertical = (((WidgetTree.num(node, "spacing") ?: 12.0) / 2)).dp)
        )
        "Table" -> WidgetTable(node, ctx)
        "Text", "Title", "Caption", "Label" -> WidgetText(node)
        "Markdown" -> {
            val value = WidgetTree.str(node, "value").orEmpty()
            if (value.isNotBlank()) SimpleMarkdownText(markdown = value, textColor = MaterialTheme.colorScheme.onBackground, isUserBubble = false)
        }
        "Image" -> WidgetImage(node)
        "Icon" -> Icon(
            imageVector = widgetIcon(WidgetTree.str(node, "name")),
            contentDescription = null,
            tint = widgetInk(WidgetTree.str(node, "color")) ?: MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(widgetIconSize(WidgetTree.str(node, "size")).dp)
        )
        "Chart" -> WidgetChart(node)
        "Badge" -> WidgetBadge(node)
        "Progress" -> Column {
            WidgetTree.str(node, "label")?.let {
                Text(it, color = MaterialTheme.colorScheme.onBackground, fontSize = wSp(13))
                Spacer(modifier = Modifier.height(4.dp))
            }
            LinearProgressIndicator(
                progress = { ((WidgetTree.num(node, "value") ?: 0.0).coerceIn(0.0, 1.0)).toFloat() },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        }
        "Button" -> WidgetButton(node, ctx)
        "Select" -> WidgetSelect(node, ctx)
        "RadioGroup" -> WidgetRadioGroup(node, ctx)
        "Checkbox" -> WidgetCheckbox(node, ctx)
        "Input", "Textarea" -> WidgetInput(node, ctx)
        "DatePicker" -> WidgetDatePicker(node, ctx)
        "TimePicker" -> WidgetTimePicker(node, ctx)
        "DayPicker" -> WidgetDayPicker(node, ctx)
        "ListView" -> WidgetListView(node, ctx)
        else -> Unit
    }
}

@Composable
private fun WidgetBoxed(node: JsonObject, content: @Composable () -> Unit) {
    val sides = (node["padding"] as? JsonArray)?.takeIf { it.size == 4 }
        ?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull }
    val fill = when (WidgetTree.str(node, "background")) {
        "secondary", "elevated" -> MaterialTheme.colorScheme.surfaceVariant
        "tertiary" -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        else -> null
    }
    val hasBorder = sides == null && WidgetTree.num(node, "border") != null
    if (sides == null && fill == null && !hasBorder) {
        content()
        return
    }
    val shape = RoundedCornerShape(((WidgetTree.num(node, "radius") ?: 8.0).coerceIn(0.0, 24.0)).dp)
    Column(
        modifier = Modifier
            .then(if (hasBorder) Modifier.border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, shape) else Modifier)
            .clip(shape)
            .then(if (fill != null) Modifier.background(fill) else Modifier)
            .then(
                if (sides != null) Modifier.padding(
                    start = sides[3].dp, top = sides[0].dp, end = sides[1].dp, bottom = sides[2].dp
                ) else Modifier
            )
    ) { content() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WidgetRow(node: JsonObject, ctx: WidgetRenderContext) {
    val kids = WidgetTree.children(node)
    val gap = ((WidgetTree.num(node, "gap") ?: 8.0)).dp
    val justify = when (WidgetTree.str(node, "justify")) {
        "center" -> Arrangement.Center
        "end" -> Arrangement.End
        "between" -> Arrangement.SpaceBetween
        "around" -> Arrangement.SpaceAround
        "evenly" -> Arrangement.SpaceEvenly
        else -> Arrangement.Start
    }
    WidgetBoxed(node) {
        if (WidgetTree.bool(node, "wrap") == true) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalArrangement = Arrangement.spacedBy(gap)
            ) { kids.forEach { WidgetNodeView(it, ctx) } }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                horizontalArrangement = justify,
                verticalAlignment = if (WidgetTree.str(node, "align") == "start") Alignment.Top else Alignment.CenterVertically
            ) {
                kids.forEachIndexed { index, child ->
                    if (index > 0) Spacer(modifier = Modifier.width(gap))
                    if (WidgetTree.typeOf(child) == "Spacer") {
                        Spacer(modifier = Modifier.weight(1f))
                    } else {
                        val flex = WidgetTree.num(child, "flex")?.toInt()
                            ?: if (WidgetTree.typeOf(child) in WIDGET_FIELD_TYPES) 4 else 0
                        if (flex > 0) {
                            Row(modifier = Modifier.weight(flex.toFloat())) { WidgetNodeView(child, ctx) }
                        } else {
                            Box { WidgetNodeView(child, ctx) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetCol(node: JsonObject, ctx: WidgetRenderContext) {
    val kids = WidgetTree.children(node)
    val gap = ((WidgetTree.num(node, "gap") ?: 8.0)).dp
    WidgetBoxed(node) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(gap),
            horizontalAlignment = when (WidgetTree.str(node, "align")) {
                "center" -> Alignment.CenterHorizontally
                "end" -> Alignment.End
                else -> Alignment.Start
            }
        ) {
            kids.forEach { WidgetNodeView(it, ctx) }
        }
    }
}

@Composable
private fun widgetInk(color: String?): Color? = when (color) {
    "secondary", "tertiary" -> MaterialTheme.colorScheme.onSurfaceVariant
    "success" -> MausColors.AccentGreen
    "warning" -> MausColors.AccentAmber
    "danger" -> MausColors.AccentRed
    else -> null
}

@Composable
private fun WidgetText(node: JsonObject) {
    val type = WidgetTree.typeOf(node)
    val size = WidgetTree.str(node, "size")
    val base = when (type) {
        "Title" -> Triple(wSp(16), FontWeight.SemiBold, MaterialTheme.colorScheme.onBackground)
        "Caption" -> Triple(wSp(12.5), FontWeight.Normal, MaterialTheme.colorScheme.onSurfaceVariant)
        "Label" -> Triple(wSp(13.5), FontWeight.Medium, MaterialTheme.colorScheme.onBackground)
        else -> when (size) {
            "xs", "sm" -> Triple(wSp(13), FontWeight.Normal, MaterialTheme.colorScheme.onBackground)
            "lg", "xl" -> Triple(wSp(15.5), FontWeight.Normal, MaterialTheme.colorScheme.onBackground)
            else -> Triple(wSp(14.5), FontWeight.Normal, MaterialTheme.colorScheme.onBackground)
        }
    }
    val weight = when (WidgetTree.str(node, "weight")) {
        "medium" -> FontWeight.Medium
        "semibold" -> FontWeight.SemiBold
        "bold" -> FontWeight.Bold
        else -> base.second
    }
    val lines = WidgetTree.int(node, "maxLines") ?: if (WidgetTree.bool(node, "truncate") == true) 1 else Int.MAX_VALUE
    Text(
        text = WidgetTree.str(node, "value").orEmpty(),
        color = widgetInk(WidgetTree.str(node, "color")) ?: base.third,
        fontSize = base.first,
        fontWeight = weight,
        fontStyle = if (WidgetTree.bool(node, "italic") == true) FontStyle.Italic else FontStyle.Normal,
        textAlign = when (WidgetTree.str(node, "textAlign")) {
            "center" -> TextAlign.Center
            "end" -> TextAlign.End
            else -> TextAlign.Start
        },
        maxLines = lines,
        overflow = if (lines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis
    )
}

@Composable
private fun WidgetBadge(node: JsonObject) {
    val tone = when (WidgetTree.str(node, "color")) {
        "success" -> MausColors.AccentGreen
        "danger" -> MausColors.AccentRed
        "warning" -> MausColors.AccentAmber
        "info" -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val solid = WidgetTree.str(node, "variant") == "solid"
    val shape = RoundedCornerShape(if (WidgetTree.bool(node, "pill") == false) 6.dp else 999.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (solid) tone else tone.copy(alpha = 0.12f))
            .then(
                if (WidgetTree.str(node, "variant") == "outline") {
                    Modifier.border(0.8.dp, tone, shape)
                } else Modifier
            )
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(
            text = WidgetTree.str(node, "label").orEmpty(),
            color = if (solid) Color.White else tone,
            fontSize = wSp(12),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun WidgetImage(node: JsonObject) {
    val url = widgetSafeLink(WidgetTree.str(node, "src")) ?: return
    val shape = RoundedCornerShape(((WidgetTree.num(node, "radius") ?: 8.0).coerceIn(0.0, 24.0)).dp)
    val height = WidgetTree.num(node, "height")?.dp
    var modifier = Modifier
        .clip(shape)
        .then(if (height != null) Modifier.height(height) else Modifier)
    WidgetTree.num(node, "aspectRatio")?.let { ratio -> modifier = modifier.aspectRatio(ratio.toFloat()) }
    AsyncImage(
        model = url,
        contentDescription = WidgetTree.str(node, "alt"),
        modifier = modifier.fillMaxWidth()
    )
}

private fun widgetIconSize(size: String?): Int = when (size) {
    "xs" -> 12
    "sm" -> 16
    "lg" -> 24
    "xl" -> 28
    "2xl" -> 32
    "3xl" -> 40
    else -> 20
}

private fun widgetIcon(name: String?): ImageVector = when (name) {
    "info" -> Icons.Outlined.Info
    "agent", "sparkle", "sparkle-double" -> Icons.Outlined.AutoAwesome
    "analytics", "chart" -> Icons.Outlined.BarChart
    "bolt" -> Icons.Outlined.Bolt
    "calendar" -> Icons.Outlined.CalendarToday
    "check", "check-circle", "check-circle-filled" -> Icons.Outlined.CheckCircle
    "chevron-right", "arrow-right" -> Icons.Outlined.ChevronRight
    "circle-question" -> Icons.Outlined.HelpOutline
    "document", "page-blank", "file", "square-text", "square-code", "pull-request" -> Icons.Outlined.Description
    "external-link" -> Icons.Outlined.ChevronRight
    "globe" -> Icons.Outlined.Search
    "keys", "lock" -> Icons.Outlined.Lock
    "mail" -> Icons.Outlined.Mail
    "map-pin", "maps" -> Icons.Outlined.Place
    "profile", "profile-card", "user", "name", "mobile", "phone" -> Icons.Outlined.Person
    "reload" -> Icons.Outlined.Refresh
    "star", "star-filled" -> Icons.Outlined.Star
    "search" -> Icons.Outlined.Search
    "settings-slider" -> Icons.Outlined.Settings
    "clock" -> Icons.Outlined.Schedule
    "warning" -> Icons.Outlined.Warning
    else -> Icons.Outlined.Info
}

@Composable
private fun LabelledField(node: JsonObject, content: @Composable () -> Unit) {
    val label = WidgetTree.str(node, "label")
    if (label == null || WidgetTree.typeOf(node) == "Checkbox") {
        content()
        return
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = if (WidgetTree.bool(node, "required") == true) "$label *" else label,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = wSp(13),
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(4.dp))
        content()
    }
}

private fun widgetEditable(ctx: WidgetRenderContext, node: JsonObject): Boolean =
    ctx.live && WidgetTree.bool(node, "disabled") != true

@Composable
private fun WidgetSelect(node: JsonObject, ctx: WidgetRenderContext) {
    val name = WidgetTree.str(node, "name").orEmpty()
    val current = (ctx.edits[name] as? String).orEmpty()
    val options = widgetFieldOptions(node)
    val currentLabel = options.firstOrNull { it.second == current }?.first
    var expanded by remember { mutableStateOf(false) }
    val editable = widgetEditable(ctx, node)
    LabelledField(node) {
        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { if (editable) expanded = true },
                enabled = editable,
                shape = RoundedCornerShape(MausDimens.RadiusItem),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = currentLabel ?: WidgetTree.str(node, "placeholder") ?: "请选择",
                    color = if (currentLabel == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    fontSize = wSp(14),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            DropdownMenu(expanded = expanded && editable, onDismissRequest = { expanded = false }) {
                options.forEach { (label, value) ->
                    DropdownMenuItem(
                        text = { Text(label, fontSize = wSp(14)) },
                        onClick = {
                            expanded = false
                            ctx.onEdit(name, value)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun WidgetRadioGroup(node: JsonObject, ctx: WidgetRenderContext) {
    val name = WidgetTree.str(node, "name").orEmpty()
    val current = (ctx.edits[name] as? String).orEmpty()
    val editable = widgetEditable(ctx, node)
    LabelledField(node) {
        if (WidgetTree.str(node, "direction") == "row") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                widgetFieldOptions(node).forEach { (label, value) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable(enabled = editable) { ctx.onEdit(name, value) }
                    ) {
                        RadioButton(selected = current == value, enabled = editable, onClick = { ctx.onEdit(name, value) })
                        Text(label, color = MaterialTheme.colorScheme.onBackground, fontSize = wSp(14))
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                widgetFieldOptions(node).forEach { (label, value) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = editable) { ctx.onEdit(name, value) }
                    ) {
                        RadioButton(selected = current == value, enabled = editable, onClick = { ctx.onEdit(name, value) })
                        Text(label, color = MaterialTheme.colorScheme.onBackground, fontSize = wSp(14))
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetCheckbox(node: JsonObject, ctx: WidgetRenderContext) {
    val name = WidgetTree.str(node, "name").orEmpty()
    val checked = (ctx.edits[name] as? Boolean) == true
    val editable = widgetEditable(ctx, node)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = editable) { ctx.onEdit(name, !checked) }
    ) {
        Checkbox(checked = checked, enabled = editable, onCheckedChange = { ctx.onEdit(name, it) })
        Text(
            text = WidgetTree.str(node, "label") ?: name,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = wSp(14)
        )
    }
}

@Composable
private fun WidgetInput(node: JsonObject, ctx: WidgetRenderContext) {
    val name = WidgetTree.str(node, "name").orEmpty()
    val area = WidgetTree.typeOf(node) == "Textarea"
    val value = (ctx.edits[name] as? String).orEmpty()
    val editable = widgetEditable(ctx, node)
    val keyboardType = when (WidgetTree.str(node, "inputType")) {
        "number" -> KeyboardType.Number
        "email" -> KeyboardType.Email
        "tel" -> KeyboardType.Phone
        "url" -> KeyboardType.Uri
        else -> KeyboardType.Text
    }
    LabelledField(node) {
        OutlinedTextField(
            value = value,
            onValueChange = { ctx.onEdit(name, it) },
            enabled = editable,
            placeholder = {
                WidgetTree.str(node, "placeholder")?.let {
                    Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = wSp(14))
                }
            },
            singleLine = !area,
            minLines = if (area) WidgetTree.int(node, "rows") ?: 3 else 1,
            maxLines = if (area) WidgetTree.int(node, "maxRows") ?: 8 else 1,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            shape = RoundedCornerShape(MausDimens.RadiusItem),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                cursorColor = MaterialTheme.colorScheme.primary
            ),
            textStyle = TextStyle(
                fontSize = wSp(14),
                color = MaterialTheme.colorScheme.onBackground
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WidgetDatePicker(node: JsonObject, ctx: WidgetRenderContext) {
    val name = WidgetTree.str(node, "name").orEmpty()
    val value = (ctx.edits[name] as? String).orEmpty()
    val editable = widgetEditable(ctx, node)
    var showDialog by remember { mutableStateOf(false) }
    LabelledField(node) {
        OutlinedButton(
            onClick = { if (editable) showDialog = true },
            enabled = editable,
            shape = RoundedCornerShape(MausDimens.RadiusItem),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Outlined.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = value.ifBlank { WidgetTree.str(node, "placeholder") ?: "选择日期" },
                fontSize = wSp(14),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
    if (showDialog) {
        val initialMillis = value.takeIf { Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(it) }?.let {
            runCatching {
                SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(it)?.time
            }.getOrNull()
        }
        val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDialog = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { millis ->
                        val cal = java.util.Calendar.getInstance()
                        cal.timeInMillis = millis
                        ctx.onEdit(
                            name,
                            "%04d-%02d-%02d".format(
                                Locale.ROOT,
                                cal.get(java.util.Calendar.YEAR),
                                cal.get(java.util.Calendar.MONTH) + 1,
                                cal.get(java.util.Calendar.DAY_OF_MONTH)
                            )
                        )
                    }
                    showDialog = false
                }) { Text("确定", fontSize = wSp(14)) }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("取消", fontSize = wSp(14)) }
            }
        ) {
            DatePicker(state = state)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WidgetTimePicker(node: JsonObject, ctx: WidgetRenderContext) {
    val name = WidgetTree.str(node, "name").orEmpty()
    val value = (ctx.edits[name] as? String).orEmpty()
    val editable = widgetEditable(ctx, node)
    var showDialog by remember { mutableStateOf(false) }
    LabelledField(node) {
        OutlinedButton(
            onClick = { if (editable) showDialog = true },
            enabled = editable,
            shape = RoundedCornerShape(MausDimens.RadiusItem),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = value.ifBlank { WidgetTree.str(node, "placeholder") ?: "选择时间" },
                fontSize = wSp(14),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
    if (showDialog) {
        val parts = value.split(":")
        val state = rememberTimePickerState(
            initialHour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 9,
            initialMinute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
        )
        AlertDialog(
            onDismissRequest = { showDialog = false },
            confirmButton = {
                TextButton(onClick = {
                    ctx.onEdit(name, "%02d:%02d".format(Locale.ROOT, state.hour, state.minute))
                    showDialog = false
                }) { Text("确定", fontSize = wSp(14)) }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("取消", fontSize = wSp(14)) }
            },
            text = { TimePicker(state = state) }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WidgetDayPicker(node: JsonObject, ctx: WidgetRenderContext) {
    val days = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")
    val labels = listOf("一", "二", "三", "四", "五", "六", "日")
    val name = WidgetTree.str(node, "name").orEmpty()
    val current = (ctx.edits[name] as? String).orEmpty()
    val picked = current.split(',').filter { it.isNotBlank() }.toSet()
    val editable = widgetEditable(ctx, node)
    LabelledField(node) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            days.forEachIndexed { index, day ->
                FilterChip(
                    selected = picked.contains(day),
                    onClick = {
                        val next = picked.toMutableSet()
                        if (next.contains(day)) next.remove(day) else next.add(day)
                        ctx.onEdit(name, days.filter(next::contains).joinToString(","))
                    },
                    enabled = editable,
                    label = { Text(labels[index], fontSize = wSp(12.5)) }
                )
            }
        }
    }
}

@Composable
private fun WidgetListView(node: JsonObject, ctx: WidgetRenderContext) {
    val name = WidgetTree.str(node, "name")
    val limit = WidgetTree.int(node, "limit")
    var rows = WidgetTree.children(node)
    if (limit != null && rows.size > limit) rows = rows.subList(0, limit)
    val chosen = name?.let { (ctx.edits[it] as? String).orEmpty() }
    Column(modifier = Modifier.fillMaxWidth()) {
        rows.forEachIndexed { index, row ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val rowValue = WidgetTree.str(row, "value")
            val hasAction = WidgetTree.obj(row["onClickAction"]) != null
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        when {
                            name != null && rowValue != null && ctx.live -> ctx.onEdit(name, rowValue)
                            hasAction -> ctx.onPressRef(WidgetTree.str(row, "id").orEmpty())
                        }
                    }
                    .padding(vertical = 8.dp)
            ) {
                if (name != null) {
                    Icon(
                        imageVector = if (chosen == rowValue) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = if (chosen == rowValue) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    WidgetTree.children(row).forEach { child -> WidgetNodeView(child, ctx) }
                }
                if (hasAction) {
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun WidgetTable(node: JsonObject, ctx: WidgetRenderContext) {
    val rows = WidgetTree.children(node)
    val columns = rows.maxOfOrNull { WidgetTree.children(it).size } ?: 0
    if (columns == 0) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 4.dp)
    ) {
        rows.forEach { row ->
            val header = WidgetTree.bool(row, "header") == true
            Row {
                val cells = WidgetTree.children(row)
                repeat(columns) { col ->
                    if (col < cells.size) {
                        Column(
                            modifier = Modifier
                                .widthIn(min = 64.dp, max = 220.dp)
                                .then(if (header) Modifier.background(MaterialTheme.colorScheme.surfaceVariant) else Modifier)
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            WidgetNodeView(cells[col], ctx)
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
        }
    }
}

@Composable
private fun WidgetButton(node: JsonObject, ctx: WidgetRenderContext) {
    val ref = WidgetTree.str(node, "id").orEmpty()
    val press = ctx.presses[ref]
    val enabled = press != null &&
        (WIDGET_CLIENT_ACTIONS.contains(WidgetTree.str(press.action, "type")) || ctx.live)
    val label = WidgetTree.str(node, "label").orEmpty()
    val look = WidgetTree.str(node, "style")
        ?: when (
            WidgetTree.str(WidgetTree.obj(node["style"]) ?: JsonObject(emptyMap()), "variant")
                ?: WidgetTree.str(node, "variant")
        ) {
            "solid" -> "primary"
            "ghost", "link" -> "quiet"
            null -> if (WidgetTree.bool(node, "submit") == true) "primary" else "secondary"
            else -> WidgetTree.str(WidgetTree.obj(node["style"]) ?: JsonObject(emptyMap()), "variant")
                ?: WidgetTree.str(node, "variant").orEmpty()
        }
    val onClick: () -> Unit = { if (press != null) ctx.onPressRef(ref) }
    val modifier = if (WidgetTree.bool(node, "block") == true) Modifier.fillMaxWidth() else Modifier
    WidgetPillButton(label, ref, ctx.pressedRef, enabled, look, modifier, onClick)
}

/**
 * Maus 风格胶囊按钮：复用 pressScaleClickable 按压模式 + performMausHaptic 触感（方案视觉与
 * 交互对齐纪律 3），替代 material3 Button/OutlinedButton/TextButton。
 */
@Composable
private fun WidgetPillButton(
    label: String,
    ref: String,
    pressedRef: String?,
    enabled: Boolean,
    look: String,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val view = LocalView.current
    val hapticsEnabled = LocalMausHapticsEnabled.current
    val shape = RoundedCornerShape(MausDimens.RadiusPill)
    val (container, contentColor, bordered) = when (look) {
        "primary" -> Triple(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, false)
        "danger" -> Triple(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError, false)
        "outline" -> Triple(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onBackground, true)
        "quiet" -> Triple(Color.Transparent, MaterialTheme.colorScheme.onSurfaceVariant, false)
        else -> Triple(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f), MaterialTheme.colorScheme.onSurface, false)
    }
    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.5f)
            .pressScaleClickable(enabled = enabled) {
                performMausHaptic(view, hapticsEnabled)
                onClick()
            }
            .clip(shape)
            .background(container)
            .then(if (bordered) Modifier.border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, shape) else Modifier)
            .padding(vertical = 9.dp, horizontal = 16.dp)
    ) {
        if (pressedRef == ref) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
        } else {
            Text(
                label,
                color = contentColor,
                fontSize = wSp(13.5),
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
/**
 * Chart：柱/线/面积自绘（Compose Canvas），props 对齐 MyMaus widget_card.dart:1348-1424：
 * data[]、series[]{dataKey,label,type,stack}、xAxis.dataKey、height、showGrid、showYAxis、showLegend。
 * 配色取本 app 色板（MausColors accents），不引第三方图表库。
 */
@Composable
private fun WidgetChart(node: JsonObject) {
    val data = (node["data"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
    val series = (node["series"] as? JsonArray)
        ?.mapNotNull { it as? JsonObject }
        ?.filter { WidgetTree.str(it, "dataKey") != null }
        .orEmpty()
    if (data.isEmpty() || series.isEmpty()) return
    val xKey = WidgetTree.str(WidgetTree.obj(node["xAxis"]) ?: JsonObject(emptyMap()), "dataKey")
    // N3：夹住服务端可给的高度，防止 height: 100000 申请超大 Canvas。
    val height = ((WidgetTree.num(node, "height") ?: 180.0).coerceIn(80.0, 600.0)).dp
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val grid = if (WidgetTree.bool(node, "showGrid") == false) null else MaterialTheme.colorScheme.outlineVariant
    val showYAxis = WidgetTree.bool(node, "showYAxis") == true
    val palette = listOf(
        MausColors.AccentBlue,
        MausColors.AccentGreen,
        MausColors.AccentAmber,
        MausColors.AccentRed
    )

    Column {
        androidx.compose.foundation.Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
        ) {
            drawWidgetChart(
                data = data,
                series = series,
                xKey = xKey,
                palette = palette,
                ink = ink,
                grid = grid,
                yAxis = showYAxis,
                width = size.width,
                height = size.height
            )
        }
        if (WidgetTree.bool(node, "showLegend") != false && series.size > 1) {
            FlowRow(
                modifier = Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                series.forEachIndexed { index, item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(palette[index % palette.size])
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = WidgetTree.str(item, "label") ?: WidgetTree.str(item, "dataKey").orEmpty(),
                            color = ink,
                            fontSize = wSp(12)
                        )
                    }
                }
            }
        }
    }
}

private fun chartValue(row: JsonObject, key: String): Double =
    WidgetTree.num(row, key) ?: 0.0

private fun chartShortLabel(v: Double): String {
    val a = kotlin.math.abs(v)
    return when {
        a >= 1e9 -> "%.1fB".format(Locale.ROOT, v / 1e9)
        a >= 1e6 -> "%.1fM".format(Locale.ROOT, v / 1e6)
        a >= 1e3 -> "%.1fK".format(Locale.ROOT, v / 1e3)
        v == v.roundToInt().toDouble() -> "${v.roundToInt()}"
        else -> "%.1f".format(Locale.ROOT, v)
    }
}

// DrawScope 扩展：调用点在 Canvas{}（DrawScope 接收者）里，drawLine/drawRoundRect/drawPath/drawChartLabel 均依赖该作用域。
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawWidgetChart(
    data: List<JsonObject>,
    series: List<JsonObject>,
    xKey: String?,
    palette: List<Color>,
    ink: Color,
    grid: Color?,
    yAxis: Boolean,
    width: Float,
    height: Float
) {
    val labelHeight = 18f
    val left = if (yAxis) 36f else 0f
    val plotTop = 4f
    val plotBottom = height - labelHeight
    val plotRight = width

    var top = 0.0
    var bottom = 0.0
    val stacks = mutableMapOf<String, DoubleArray>()
    series.forEach { item ->
        val key = WidgetTree.str(item, "dataKey").orEmpty()
        val stack = WidgetTree.str(item, "stack")
        data.forEachIndexed { index, row ->
            val v = chartValue(row, key)
            if (stack != null) {
                val sums = stacks.getOrPut(stack) { DoubleArray(data.size) }
                sums[index] += v
                top = maxOf(top, sums[index])
            } else {
                top = maxOf(top, v)
            }
            bottom = minOf(bottom, v)
        }
    }
    if (top == bottom) top = bottom + 1.0

    fun yOf(v: Double): Float =
        (plotBottom - (v - bottom) / (top - bottom) * (plotBottom - plotTop)).toFloat()

    val slot = (plotRight - left) / data.size

    grid?.let {
        for (i in 0..4) {
            val at = plotTop + (plotBottom - plotTop) * i / 4f
            drawLine(grid, androidx.compose.ui.geometry.Offset(left, at), androidx.compose.ui.geometry.Offset(plotRight, at), strokeWidth = 0.5f)
        }
    }
    if (yAxis) {
        for (i in 0..4) {
            val v = top - (top - bottom) * i / 4.0
            drawChartLabel(chartShortLabel(v), 0f, plotTop + (plotBottom - plotTop) * i / 4f - 6f, 34f, ink, rightAligned = true)
        }
    }

    val groups = series
        .filter { (WidgetTree.str(it, "type") ?: "bar") == "bar" }
        .map { WidgetTree.str(it, "stack") ?: WidgetTree.str(it, "dataKey").orEmpty() }
        .distinct()
    val base = mutableMapOf<String, DoubleArray>()
    series.forEachIndexed { index, item ->
        val key = WidgetTree.str(item, "dataKey").orEmpty()
        val paintColor = palette[index % palette.size]
        val type = WidgetTree.str(item, "type") ?: "bar"
        if (type == "bar") {
            val group = WidgetTree.str(item, "stack") ?: key
            val g = groups.indexOf(group).coerceAtLeast(0)
            val barWidth = slot * 0.7f / groups.size.coerceAtLeast(1)
            val offsets = base.getOrPut(group) { DoubleArray(data.size) }
            data.forEachIndexed { i, row ->
                val v = chartValue(row, key)
                val x = left + slot * i + slot * 0.15f + barWidth * g
                val yTop = yOf(offsets[i] + v)
                val yBottom = yOf(offsets[i])
                drawRoundRect(
                    color = paintColor,
                    topLeft = androidx.compose.ui.geometry.Offset(x, yTop),
                    size = androidx.compose.ui.geometry.Size(barWidth - 1f, (yBottom - yTop).coerceAtLeast(1f)),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f, 2f)
                )
                offsets[i] += v
            }
        } else {
            val path = Path()
            data.forEachIndexed { i, row ->
                val point = androidx.compose.ui.geometry.Offset(
                    left + slot * (i + 0.5f),
                    yOf(chartValue(row, key))
                )
                if (i == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
            }
            if (type == "area") {
                val fill = Path().apply {
                    addPath(path)
                    lineTo(left + slot * (data.size - 0.5f), yOf(maxOf(bottom, 0.0)))
                    lineTo(left + slot * 0.5f, yOf(maxOf(bottom, 0.0)))
                    close()
                }
                drawPath(fill, paintColor.copy(alpha = 0.25f))
            }
            drawPath(path, paintColor, style = Stroke(width = 2f))
        }
    }
    if (xKey != null) {
        val every = maxOf(1, kotlin.math.ceil(data.size / maxOf(1.0, (plotRight - left) / 48.0)).toInt())
        data.forEachIndexed { i, row ->
            if (i % every != 0) return@forEachIndexed
            val label = (row[xKey] as? JsonPrimitive)?.content.orEmpty()
            drawChartLabel(label, left + slot * i, plotBottom + 3f, slot * every, ink, rightAligned = false)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawChartLabel(
    text: String,
    x: Float,
    y: Float,
    width: Float,
    ink: Color,
    rightAligned: Boolean
) {
    if (text.isEmpty()) return
    val textPaint = android.text.TextPaint().apply {
        color = ink.toArgb()
        textSize = 10.dp.toPx()
        isAntiAlias = true
        textAlign = if (rightAligned) android.graphics.Paint.Align.RIGHT else android.graphics.Paint.Align.CENTER
        isFilterBitmap = true
    }
    val ellipsized = android.text.TextUtils.ellipsize(text, textPaint, width, android.text.TextUtils.TruncateAt.END).toString()
    drawContext.canvas.nativeCanvas.drawText(ellipsized, x + if (rightAligned) 0f else width / 2f, y + 10.dp.toPx(), textPaint)
}
