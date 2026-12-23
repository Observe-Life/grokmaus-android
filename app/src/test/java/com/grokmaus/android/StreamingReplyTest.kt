package com.grokmaus.android

import com.grokmaus.android.data.MausJson
import com.grokmaus.android.data.MausRepository
import com.grokmaus.android.data.StreamingReply
import com.grokmaus.android.data.WireBot
import com.grokmaus.android.data.WireGroup
import com.grokmaus.android.data.WireMessage
import com.grokmaus.android.data.WireTask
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
        assertEquals("msg_1", state!!.messageId)

        state = MausRepository.applyContentDelta(state, "assistant_text", "，世界", "msg_1")
        assertEquals("你好，世界", state!!.text)
        assertEquals("msg_1", state!!.messageId)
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
    fun contentDelta_opensNewBufferWhenMessageIdChanges() {
        val stale = MausRepository.applyContentDelta(null, "assistant_text", "上一条的后半截", "msg_1")!!
        val next = MausRepository.applyContentDelta(stale, "assistant_text", "新回答开头", "msg_2")!!
        // S3：messageId 变了必须新开缓冲，不能把两条回答粘成一段。
        assertEquals("新回答开头", next.text)
        assertEquals("msg_2", next.messageId)
    }

    @Test
    fun clearStreamingReply_removesOnlyTargetThread() {
        val streaming = mapOf(
            "t1" to StreamingReply(messageId = "m1", text = "a"),
            "t2" to StreamingReply(messageId = "m2", text = "b")
        )
        // S1：重置点/打断/bot 帧不忙共用的清理函数，只清目标线程；
        // threadId 未知（null/空串/空白）一律不清，防止畸形帧误清全部线程的流式缓冲。
        assertEquals(mapOf("t2" to streaming["t2"]!!), MausRepository.clearStreamingReply(streaming, "t1"))
        assertEquals(mapOf("t1" to streaming["t1"]!!), MausRepository.clearStreamingReply(streaming, "t2"))
        assertEquals(streaming, MausRepository.clearStreamingReply(streaming, null))
        assertEquals(streaming, MausRepository.clearStreamingReply(streaming, ""))
        assertEquals(streaming, MausRepository.clearStreamingReply(streaming, "  "))
    }

    @Test
    fun authoritativeAssistantText_requiresBotRole() {
        // S2：role 必须是 bot；tool/system/回执类消息到达不能把流到一半的气泡清掉。
        assertFalse(MausRepository.isAuthoritativeAssistantText(botText("工具输出").copy(role = "tool")))
        assertFalse(MausRepository.isAuthoritativeAssistantText(botText("系统").copy(role = "system")))
        assertFalse(MausRepository.isAuthoritativeAssistantText(botText("hi").copy(role = "user")))
    }

    @Test
    fun authoritativeAssistantText_missingKindDecodesAsText() {
        // S2：服务端省略或传 null 的 kind 字段，按 text 处理（explicitNulls=false 落到默认值）。
        val nullKind = MausJson.decodeFromString<WireMessage>(
            "{\"id\":\"m_1\",\"role\":\"bot\",\"kind\":null,\"text\":\"完整回答\"}"
        )
        assertTrue(MausRepository.isAuthoritativeAssistantText(nullKind))
        val noKind = MausJson.decodeFromString<WireMessage>(
            "{\"id\":\"m_1\",\"role\":\"bot\",\"text\":\"完整回答\"}"
        )
        assertTrue(MausRepository.isAuthoritativeAssistantText(noKind))
        val digest = MausJson.decodeFromString<WireMessage>(
            "{\"id\":\"m_1\",\"role\":\"bot\",\"kind\":\"digest\",\"text\":\"回执\"}"
        )
        assertFalse(MausRepository.isAuthoritativeAssistantText(digest))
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

    @Test
    fun ownerBotIdOfThread_resolvesByBotIdMainAndSubThreads() {
        // M13：流式线程按 bot 记账，delta 到达时反查归属；反查不到就不记账（busy 帧不清它）。
        val bot = WireBot(
            id = "bot_a",
            threadId = "th_main",
            tasks = listOf(WireTask(threadId = "th_sub1"), WireTask(threadId = "th_sub2"))
        )
        assertEquals("bot_a", MausRepository.ownerBotIdOfThread(listOf(bot), emptyList(), "bot_a"))
        assertEquals("bot_a", MausRepository.ownerBotIdOfThread(listOf(bot), emptyList(), "th_main"))
        assertEquals("bot_a", MausRepository.ownerBotIdOfThread(listOf(bot), emptyList(), "th_sub2"))
        assertNull(MausRepository.ownerBotIdOfThread(listOf(bot), emptyList(), "th_other_bot"))
        assertNull(MausRepository.ownerBotIdOfThread(emptyList(), emptyList(), "th_main"))
    }

    @Test
    fun ownerBotIdOfThread_resolvesGroupThreads() {
        // M14：群聊线程不在 bots 里，MainActivity 合成的 WireBot id == group.id，须按 group 反查，
        // 否则群聊流式气泡失去 busy==false 兜底清理。
        val group = WireGroup(id = "grp_1", threadId = "th_grp")
        assertEquals("grp_1", MausRepository.ownerBotIdOfThread(emptyList(), listOf(group), "th_grp"))
        assertEquals("grp_1", MausRepository.ownerBotIdOfThread(emptyList(), listOf(group), "grp_1"))
        // bot 优先于 group：同一 threadId 两者都能匹配时归属 bot。
        val bot = WireBot(id = "bot_a", threadId = "th_grp")
        assertEquals("bot_a", MausRepository.ownerBotIdOfThread(listOf(bot), listOf(group), "th_grp"))
        assertNull(MausRepository.ownerBotIdOfThread(emptyList(), listOf(group), "th_unknown"))
    }
}
