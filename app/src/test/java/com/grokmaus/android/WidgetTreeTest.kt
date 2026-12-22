package com.grokmaus.android

import com.grokmaus.android.ui.components.WidgetTree
import com.grokmaus.android.ui.components.widgetFieldNodes
import com.grokmaus.android.ui.components.widgetFieldOptions
import com.grokmaus.android.ui.components.collectPressValues
import com.grokmaus.android.ui.components.widgetSafeLink
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** widget 组件树解析（按压点收集 / 初值 / 取值范围 / 已答复 / rev 语义相关纯函数）回归。 */
class WidgetTreeTest {

    private fun node(type: String, vararg pairs: Pair<String, Any>, children: List<JsonObject> = emptyList()): JsonObject =
        buildJsonObject {
            put("type", type)
            pairs.forEach { (k, v) ->
                when (v) {
                    is String -> put(k, v)
                    is Boolean -> put(k, v)
                    is Number -> put(k, v)
                    is JsonElement -> put(k, v)
                }
            }
            if (children.isNotEmpty()) put("children", JsonArray(children))
        }

    @Test
    fun presses_collectsButtonsSubmitAndConfirmCancelInOrder() {
        val form = node(
            "Form",
            children = listOf(
                node("Input", "name" to "topic", "label" to "主题"),
                node("Button", "id" to "btn_submit", "label" to "提交", "submit" to true),
                node("Button", "id" to "btn_disabled", "label" to "禁用", "disabled" to true)
            )
        )
        val root = buildJsonObject {
            put("type", "Col")
            put("children", JsonArray(listOf(form)))
            put("confirm", buildJsonObject {
                put("label", "确认")
                put("action", buildJsonObject { put("type", "send_message") })
            })
            put("cancel", buildJsonObject {
                put("label", "取消")
                put("action", buildJsonObject { put("type", "dismiss") })
            })
        }

        val presses = WidgetTree.presses(root)
        // 禁用按钮不收集；submit 按钮取 Form.onSubmitAction（此处 submit 按钮无 onSubmitAction，Form 上也没有 → 不收集）
        assertEquals(2, presses.size)
        assertEquals("confirm", presses[0].ref)
        assertEquals("确认", presses[0].label)
        assertEquals("confirm", presses[0].tone)
        assertEquals("cancel", presses[1].ref)
        assertEquals("cancel", presses[1].tone)
    }

    @Test
    fun presses_formSubmitButtonTakesFormActionAndDisabledSkipped() {
        val formAction = buildJsonObject { put("type", "send_message") }
        val form = buildJsonObject {
            put("type", "Form")
            put("onSubmitAction", formAction)
            put("children", JsonArray(listOf(
                node("Button", "id" to "go", "label" to "发送", "submit" to true),
                node("Button", "id" to "off", "label" to "停用", "disabled" to true)
            )))
        }
        val root = node("Col", children = listOf(form))
        val presses = WidgetTree.presses(root)
        assertEquals(1, presses.size)
        assertEquals("go", presses[0].ref)
        assertEquals("发送", presses[0].label)
        assertEquals("submit", presses[0].tone)
        assertEquals(formAction, presses[0].action)
    }

    @Test
    fun presses_duplicateLabelsGetRowContextSuffix() {
        val row1 = node("Row", children = listOf(
            node("Text", "value" to "项目一"),
            node("Button", "id" to "open_1", "label" to "打开", "onClickAction" to buildJsonObject { put("type", "open_url") })
        ))
        val row2 = node("Row", children = listOf(
            node("Text", "value" to "项目二"),
            node("Button", "id" to "open_2", "label" to "打开", "onClickAction" to buildJsonObject { put("type", "open_url") })
        ))
        val root = node("Col", children = listOf(row1, row2))
        val presses = WidgetTree.presses(root)
        assertEquals("打开: 项目一", presses[0].label)
        assertEquals("打开: 项目二", presses[1].label)
    }

    @Test
    fun initialValues_defaultsForCheckboxAndTextFields() {
        val scope = node(
            "Form",
            children = listOf(
                node("Checkbox", "name" to "agree", "defaultChecked" to true),
                node("Input", "name" to "name", "defaultValue" to "小明"),
                node("Select", "name" to "city", "defaultValue" to "sh"),
                node("Text", "value" to "非字段不算")
            )
        )
        val values = WidgetTree.initialValues(scope)
        assertEquals(true, values["agree"])
        assertEquals("小明", values["name"])
        assertEquals("sh", values["city"])
        assertEquals(3, values.size)
    }

    @Test
    fun scopeFor_prefersNearestForm() {
        val innerForm = node("Form", children = listOf(node("Input", "name" to "inner")))
        val button = node("Button", "id" to "btn_inner", "label" to "内")
        val inner = node("Form", children = listOf(innerForm, button))
        val outer = node("Col", children = listOf(inner, node("Button", "id" to "btn_outer", "label" to "外")))
        val root = node("Col", children = listOf(outer))

        assertEquals(inner, WidgetTree.scopeFor(root, "btn_inner"))
        assertEquals(root, WidgetTree.scopeFor(root, "btn_outer"))
    }

    @Test
    fun fieldOptions_mapsLabelValuePairs() {
        val select = buildJsonObject {
            put("type", "Select")
            put("options", buildJsonArray {
                add(buildJsonObject { put("label", "上海"); put("value", "sh") })
                add(buildJsonObject { put("value", "bj") })
            })
        }
        val options = widgetFieldOptions(select)
        assertEquals(2, options.size)
        assertEquals("上海" to "sh", options[0])
        assertEquals("bj" to "bj", options[1])
    }

    @Test
    fun fieldNodes_onlyCollectsInsideScope() {
        // 对照 MyMaus _press：Form 外的 root 字段不随 Form 提交（避免误伤其它 Form / required 拦截）。
        val form = node("Form", children = listOf(node("Input", "name" to "topic", "label" to "主题")))
        val rootField = node("Input", "name" to "global_note", "label" to "备注")
        val root = node("Col", children = listOf(form, rootField))
        assertEquals(listOf("topic"), widgetFieldNodes(form, root).map { WidgetTree.str(it, "name") })
        // scope === root 时自然覆盖全部字段
        assertEquals(listOf("topic", "global_note"), widgetFieldNodes(root, root).map { WidgetTree.str(it, "name") })
    }

    @Test
    fun collectPressValues_editsOverrideInitialAndBooleansStayBooleans() {
        val fields = listOf(
            node("Input", "name" to "topic", "label" to "主题"),
            node("Checkbox", "name" to "agree", "label" to "同意"),
            node("Select", "name" to "city", "label" to "城市")
        )
        val result = collectPressValues(
            fields = fields,
            edits = mapOf("topic" to "新话题"),
            initial = mapOf("city" to "sh"),
            requireFilled = false
        )
        assertNull(result.missing)
        val values = result.values!!
        assertEquals("新话题", (values["topic"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals(false, (values["agree"] as kotlinx.serialization.json.JsonPrimitive).boolean) // Checkbox 默认 false
        assertEquals("sh", (values["city"] as kotlinx.serialization.json.JsonPrimitive).content)
    }

    @Test
    fun collectPressValues_requiredEmptyBlocksAndReportsLabel() {
        val fields = listOf(
            node("Input", "name" to "a", "label" to "甲", "required" to true),
            node("Input", "name" to "b", "label" to "乙", "required" to true)
        )
        val result = collectPressValues(
            fields = fields,
            edits = emptyMap(),
            initial = emptyMap(),
            requireFilled = true // tone 按压
        )
        assertNull(result.values)
        assertEquals("甲", result.missing)
        // 勾选 required Checkbox 后不再拦截
        val ok = collectPressValues(
            fields = listOf(node("Checkbox", "name" to "agree", "label" to "同意", "required" to true)),
            edits = mapOf("agree" to true),
            initial = emptyMap(),
            requireFilled = true
        )
        assertNull(ok.missing)
    }

    @Test
    fun collectPressValues_notRequiredSkipsValidation() {
        val fields = listOf(node("Input", "name" to "a", "label" to "甲", "required" to true))
        val result = collectPressValues(
            fields = fields,
            edits = emptyMap(),
            initial = emptyMap(),
            requireFilled = false // 非 tone 按压（无 required 校验）
        )
        assertNull(result.missing)
        assertNotNull(result.values)
    }

    @Test
    fun safeLink_allowsHttpsDomainsOnly() {
        assertEquals("https://example.com/a.png", widgetSafeLink("https://example.com/a.png"))
        assertNull(widgetSafeLink("http://example.com/a.png"))
        assertNull(widgetSafeLink("https://192.168.1.1/a.png"))
        assertNull(widgetSafeLink("https://localhost/a.png"))
        assertNull(widgetSafeLink("ftp://example.com/a.png"))
        assertNull(widgetSafeLink(null))
        assertNull(widgetSafeLink("https://" + "a".repeat(3000) + ".com/x"))
        // N1：与 previewEligible 统一主机白名单后新增的拦截项
        assertNull(widgetSafeLink("https://user@example.com/a.png"))
        assertNull(widgetSafeLink("https://127.1/a.png"))
    }

    @Test
    fun pressLookupByRef_findsConfirmFromPresses() {
        val root = buildJsonObject {
            put("type", "Col")
            put("confirm", buildJsonObject {
                put("label", "好的")
                put("action", buildJsonObject { put("type", "send_message") })
            })
        }
        val presses = WidgetTree.presses(root).associateBy { it.ref }
        val confirm = presses["confirm"]
        assertNotNull(confirm)
        assertEquals("好的", confirm!!.label)
        assertFalse(WidgetTree.str(root, "title") != null)
    }
}
