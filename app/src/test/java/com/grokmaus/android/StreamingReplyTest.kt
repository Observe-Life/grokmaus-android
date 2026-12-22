package com.grokmaus.android

import com.grokmaus.android.data.MausRepository
import com.grokmaus.android.data.StreamingReply
import com.grokmaus.android.data.WireMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 流式输出（content.delta 增量累积 → 全量对账）纯函数回归。 */
class StreamingReplyTest {

    private fun botText(text: String?, pending: Boolean = false, kind: String = "text") = WireMessage(
        id = "m_1",
        role = "bot",
        kind = kind,
        text = text,
        localPending = pending
    )

    @Test
    fun contentDelta_accumulatesAssistantTextAcrossFrames() {
        var state: StreamingReply? = null
        state = MausRepository.applyContentDelta(state, "assistant_text", "你好", "msg_1")
        assertEquals("你好", state!!.text)
        assertEquals("msg_1", state.messageId)

        state = MausRepository.applyContentDelta(state, "assistant_text", "，世界", "msg_1")
        assertEquals("你好，世界", state.text)
        assertEquals("msg_1", state.messageId)
    }

    @Test
    fun contentDelta_ignoresReasoningAndEmptyDeltas() {
        assertNull(MausRepository.applyContentDelta(null, "reasoning_text", "思考中", "msg_1"))
        assertNull(MausRepository.applyContentDelta(null, "assistant_text", "", "msg_1"))
        assertNull(MausRepository.applyContentDelta(null, "assistant_text", null, "msg_1"))
        assertNull(MausRepository.applyContentDelta(null, null, "正文", "msg_1"))
    }

    @Test
    fun contentDelta_keepsFirstMessageIdWhenFrameOmitsIt() {
        val first = MausRepository.applyContentDelta(null, "assistant_text", "A", "msg_9")!!
        val second = MausRepository.applyContentDelta(first, "assistant_text", "B", null)!!
        assertEquals("msg_9", second.messageId)
        assertEquals("AB", second.text)
    }

    @Test
    fun contentDelta_appendsOntoExistingBuffer() {
        val buffer = StreamingReply(messageId = "msg_2", text = "第一段。")
        val next = MausRepository.applyContentDelta(buffer, "assistant_text", "第二段。", null)!!
        assertEquals("第一段。第二段。", next.text)
        assertEquals("msg_2", next.messageId)
    }

    @Test
    fun authoritativeAssistantText_clearsStreamingBuffer() {
        assertTrue(MausRepository.isAuthoritativeAssistantText(botText("完整回答")))
        // 用户消息、活动帧、空文本、本地乐观消息都不构成对账
        assertFalse(MausRepository.isAuthoritativeAssistantText(botText("hi").copy(role = "user")))
        assertFalse(MausRepository.isAuthoritativeAssistantText(botText("查询中").copy(kind = "activity")))
        assertFalse(MausRepository.isAuthoritativeAssistantText(botText("")))
        assertFalse(MausRepository.isAuthoritativeAssistantText(botText(null)))
        assertFalse(MausRepository.isAuthoritativeAssistantText(botText("本地", pending = true)))
    }
}
