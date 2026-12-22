package com.grokmaus.android

import com.grokmaus.android.data.buildWidgetActionPayload
import com.grokmaus.android.data.widgetMessagesPath
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** widget 回传协议：POST messages + widgetAction 请求体形状（bot-messages.ts:241,318 / widget_card.dart:352-360）。 */
class WidgetActionPayloadTest {

    @Test
    fun payload_shapeMatchesProtocol() {
        val values: JsonObject = buildJsonObject {
            put("topic", "天气")
            put("agree", true)
        }
        val body = Json.parseToJsonElement(
            buildWidgetActionPayload(
                threadId = "t_1",
                sendId = "s_1",
                messageId = "m_9",
                ref = "btn_ok",
                values = values,
                rev = 3
            )
        ) as JsonObject

        assertEquals("t_1", (body["threadId"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals("s_1", (body["sendId"] as kotlinx.serialization.json.JsonPrimitive).content)
        val action = body["widgetAction"] as JsonObject
        assertEquals("m_9", (action["messageId"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals("btn_ok", (action["ref"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals(3, (action["rev"] as kotlinx.serialization.json.JsonPrimitive).content.toInt())
        assertEquals(values, action["values"])
    }

    @Test
    fun payload_emptyOrMissingValuesOmitted() {
        val none = Json.parseToJsonElement(
            buildWidgetActionPayload("t", "s", "m", "r", values = null, rev = 0)
        ) as JsonObject
        assertTrue("values 缺省时不出现", none["widgetAction"]!!.let { (it as JsonObject)["values"] == null })

        val empty = Json.parseToJsonElement(
            buildWidgetActionPayload("t", "s", "m", "r", values = JsonObject(emptyMap()), rev = 0)
        ) as JsonObject
        assertTrue("空 values 同样省略", (empty["widgetAction"] as JsonObject)["values"] == null)
    }

    @Test
    fun path_botAndGroupVariants() {
        assertEquals("/api/bots/bot%201/messages", widgetMessagesPath("bot 1", isGroup = false))
        assertEquals("/api/groups/g_7/messages", widgetMessagesPath("g_7", isGroup = true))
    }
}
