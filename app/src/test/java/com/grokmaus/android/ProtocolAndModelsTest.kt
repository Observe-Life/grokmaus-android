package com.grokmaus.android

import com.grokmaus.android.data.DemoDataProvider
import com.grokmaus.android.data.MausApiClient
import com.grokmaus.android.data.MausJson
import com.grokmaus.android.data.MausRepository
import com.grokmaus.android.data.MessageReaction
import com.grokmaus.android.data.OFFICIAL_REACTIONS
import com.grokmaus.android.data.PairingParser
import com.grokmaus.android.data.ServerConnection
import com.grokmaus.android.data.ServerEventFrame
import com.grokmaus.android.data.VoiceOption
import com.grokmaus.android.data.WireBot
import com.grokmaus.android.data.WireMessage
import com.grokmaus.android.ui.components.AnchorHorizontalAlign
import com.grokmaus.android.ui.components.MascotAnimState
import com.grokmaus.android.ui.components.MascotShape
import com.grokmaus.android.ui.components.MdBlock
import com.grokmaus.android.ui.components.OFFICIAL_MASCOT_BODIES
import com.grokmaus.android.ui.components.buildOfficialFaceGeometry
import com.grokmaus.android.ui.components.computeAnchoredDropPlacement
import com.grokmaus.android.ui.components.computeFingerPopupPlacement
import com.grokmaus.android.ui.components.extractDigestToolSummary
import com.grokmaus.android.ui.components.parseMarkdownBlocks
import com.grokmaus.android.ui.components.resolveMascotAnimState
import com.grokmaus.android.ui.components.resolveMascotShape
import com.grokmaus.android.ui.components.sanitizeMessageText
import com.grokmaus.android.ui.components.stripMarkdownForPreview
import com.grokmaus.android.voice.MausVoiceManager
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.util.Base64

class ProtocolAndModelsTest {

    @Test
    fun parseAppPairLink_withAddressAndEndpoints() {
        val endpointsJson = """[{"url":"http://192.168.1.8:8810","kind":"lan","priority":1},{"url":"https://mac.tailnet.ts.net","kind":"tailnet","priority":2}]"""
        val b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(endpointsJson.toByteArray(StandardCharsets.UTF_8))
        val link = "openmausbot://pair?address=192.168.1.9&port=8810&token=omb_pair_abc123&name=My%20Mac&endpoints=$b64"

        val parsed = PairingParser.parse(link).getOrThrow()
        assertEquals("omb_pair_abc123", parsed.credential)
        assertEquals("My Mac", parsed.serverLabel)
        assertTrue(parsed.candidateUrls.contains("http://192.168.1.8:8810"))
        assertTrue(parsed.candidateUrls.contains("https://mac.tailnet.ts.net"))
        assertTrue(parsed.candidateUrls.contains("http://192.168.1.9:8810"))
    }

    @Test
    fun parseWebPairLink_extractsCodeFromHash() {
        val link = "https://maus.example.com/pair#code=7KQ2-M9XD-H4TP"
        val parsed = PairingParser.parse(link).getOrThrow()
        assertEquals("7KQ2-M9XD-H4TP", parsed.credential)
        assertEquals(listOf("https://maus.example.com"), parsed.candidateUrls)
    }

    @Test
    fun parseAppPairLink_relayOnlyGivesHelpfulError() {
        val e2eJson = """{"v":1,"k":"AAAA","h":"BBBB","r":["relay1.openmausbot.com"]}"""
        val b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(e2eJson.toByteArray(StandardCharsets.UTF_8))
        val link = "openmausbot://pair?token=omb_pair_xyz&e2e=$b64"

        val res = PairingParser.parse(link)
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull()?.message?.contains("Relay") == true)
    }

    @Test
    fun wireModels_lenientDeserializationIgnoresUnknownFields() {
        val rawBot = """
            {
              "id": "b1",
              "name": "Chief",
              "unknownFutureField": {"nested": 123},
              "pinned": true,
              "busy": true
            }
        """.trimIndent()
        val bot = MausJson.decodeFromString<WireBot>(rawBot)
        assertEquals("b1", bot.id)
        assertTrue(bot.isRunning())
        assertEquals("b1", bot.effectiveThreadId())

        val rawFrame = """
            {
              "kind": "message",
              "threadId": "t1",
              "message": {
                "id": "m1",
                "role": "bot",
                "kind": "options",
                "at": 1700000000000,
                "card": {
                  "title": "Allow Bash",
                  "subtitle": "Run ls -la",
                  "options": ["Allow", "Deny"],
                  "requestType": "permission",
                  "requestId": "req_1",
                  "allowKey": "bash"
                }
              }
            }
        """.trimIndent()
        val frame = MausJson.decodeFromString<ServerEventFrame>(rawFrame)
        assertEquals("message", frame.kind)
        val card = frame.message?.card!!
        assertTrue(card.isPending())
        assertTrue(card.canAlwaysAllow())
        assertFalse(card.isQuestion())
    }

    @Test
    fun demoData_computesPendingApprovalsCorrectly() {
        val bots = DemoDataProvider.createBots()
        val msgs = DemoDataProvider.createMessages()
        val pending = MausRepository.computePendingApprovals(bots, msgs)
        assertTrue(pending.any { it.botId == "bot_chief" && it.requestId == "demo_req_send_deck" })
        assertTrue(pending.any { it.botId == "bot_sales" && it.requestId == "demo_req_sales_queue" })
    }

    @Test
    fun voiceSanitizeAndAttachmentUrl_workCorrectly() {
        val md = """
            # 总结
            请查看 `report.pdf` 和 **重点内容**。
            ```kotlin
            val x = 1
            ```
            详情见 https://example.com/a/b
        """.trimIndent()
        val spoken = MausVoiceManager.sanitizeForSpeech(md)
        assertTrue(spoken.contains("总结"))
        assertTrue(spoken.contains("report.pdf"))
        assertTrue(spoken.contains("重点内容"))
        assertTrue(spoken.contains("此处包含一段代码"))
        assertFalse(spoken.contains("https://"))

        val voice = MausJson.decodeFromString<VoiceOption>("""{"id":"v1","label":"Vivian","description":"Warm"}""")
        assertEquals("v1", voice.id)
        assertEquals("Vivian", voice.label)

        val api = MausApiClient()
        val conn = ServerConnection(id = "1", name = "Mac", baseUrl = "http://192.168.1.8:8810/", token = "t")
        assertEquals("http://192.168.1.8:8810/api/attachments/img_1.png", api.buildAttachmentUrl(conn, "img_1.png"))
        assertEquals("http://192.168.1.8:8810/api/attachments/img_2.png", api.buildAttachmentUrl(conn, "/api/attachments/img_2.png"))
    }

    @Test
    fun richMarkdown_parsesTableCodeHeadingListAndQuote() {
        val md = """
            ## 周报汇总
            > 本周全部按期推进

            | 模块 | 状态 | 负责人 |
            | --- | --- | --- |
            | 富文本表格 | 已完成 | Chief |
            | R8 优化 | 进行中 | EA |

            - [x] 修复竖屏扫码
            - [ ] 发布体验包

            ```kotlin
            println("hello")
            ```
        """.trimIndent()

        val blocks = parseMarkdownBlocks(md)
        assertTrue(blocks.any { it is MdBlock.Heading && it.level == 2 && it.text == "周报汇总" })
        assertTrue(blocks.any { it is MdBlock.Blockquote && it.lines.first().contains("按期推进") })
        val table = blocks.filterIsInstance<MdBlock.Table>().first()
        assertEquals(listOf("模块", "状态", "负责人"), table.headers)
        assertEquals(2, table.rows.size)
        assertEquals("已完成", table.rows[0][1])

        val list = blocks.filterIsInstance<MdBlock.BulletList>().first()
        assertEquals(2, list.items.size)
        assertEquals(true, list.items[0].checked)
        assertEquals(false, list.items[1].checked)

        val code = blocks.filterIsInstance<MdBlock.CodeBlock>().first()
        assertEquals("kotlin", code.language)
        assertTrue(code.code.contains("hello"))
    }

    @Test
    fun mascotShape_mapsAllTenUpstreamBodies() {
        assertEquals(MascotShape.CURSOR, resolveMascotShape(null, "random_bot_1"))
        assertEquals(MascotShape.CURSOR, resolveMascotShape("", "random_bot_2"))
        assertEquals(MascotShape.CURSOR, resolveMascotShape("cursor", "1"))
        assertEquals(MascotShape.BLOB, resolveMascotShape("blob", "1"))
        assertEquals(MascotShape.CIRCLE, resolveMascotShape("circle", "1"))
        assertEquals(MascotShape.SQUIRCLE, resolveMascotShape("squircle", "1"))
        assertEquals(MascotShape.CAPSULE, resolveMascotShape("capsule", "1"))
        assertEquals(MascotShape.DROP, resolveMascotShape("drop", "1"))
        assertEquals(MascotShape.SHIELD, resolveMascotShape("shield", "1"))
        assertEquals(MascotShape.HEXAGON, resolveMascotShape("hexagon", "1"))
        assertEquals(MascotShape.DIAMOND, resolveMascotShape("diamond", "1"))
        assertEquals(MascotShape.STAR, resolveMascotShape("star", "1"))
    }

    @Test
    fun reactions_officialSetAndToggleBehavior() {
        assertEquals(listOf("👍", "👎", "❤️", "😂", "🎉", "👀"), OFFICIAL_REACTIONS)
        val initial = listOf(MessageReaction(emoji = "👀", by = "bot_chief", at = 100L))
        // Add user reaction
        val afterAdd = MausRepository.toggleReactionList(initial, "👍", nowMs = 200L)
        assertEquals(2, afterAdd.size)
        assertEquals("👍", afterAdd.first { it.by == "user" }.emoji)
        // Replace with another emoji
        val afterSwitch = MausRepository.toggleReactionList(afterAdd, "❤️", nowMs = 300L)
        assertEquals(2, afterSwitch.size)
        assertEquals("❤️", afterSwitch.first { it.by == "user" }.emoji)
        // Tapping same emoji removes user's reaction while preserving others
        val afterToggleOff = MausRepository.toggleReactionList(afterSwitch, "❤️", nowMs = 400L)
        assertEquals(1, afterToggleOff.size)
        assertEquals("bot_chief", afterToggleOff[0].by)
    }

    @Test
    fun fingerPopupPlacement_respectsBoundsAndFlipsUpwardNearBottom() {
        val win = IntSize(1080, 2400)
        val popup = IntSize(500, 420)
        val margin = 48
        val topInset = 120

        // Top-left finger tap: clamped inside left & top safe margin, expands downward
        val topLeft = computeFingerPopupPlacement(IntOffset(30, 150), win, popup, margin, topInset, gapPx = 24)
        assertFalse(topLeft.expandUpward)
        assertEquals(margin, topLeft.offset.x)
        assertTrue(topLeft.offset.y >= margin + topInset)

        // Bottom-right finger tap: flips upward and clamps inside right edge
        val bottomRight = computeFingerPopupPlacement(IntOffset(1050, 2250), win, popup, margin, topInset, gapPx = 24)
        assertTrue(bottomRight.expandUpward)
        assertEquals(1080 - 500 - margin, bottomRight.offset.x)
        assertTrue(bottomRight.offset.y + popup.height <= win.height - margin)

        // Shadow canvas padding compensation keeps visible card edge on safe margin while popup extends by shadowPad
        val shadowPad = 72
        val paddedPopup = IntSize(500 + shadowPad * 2, 420 + shadowPad * 2)
        val paddedPlacement = computeFingerPopupPlacement(
            anchor = IntOffset(30, 150),
            windowSize = win,
            popupSize = paddedPopup,
            safeMarginPx = margin,
            topInsetPx = topInset,
            gapPx = 24,
            shadowPaddingPx = shadowPad
        )
        assertEquals(margin - shadowPad, paddedPlacement.offset.x)
        assertEquals(margin, paddedPlacement.offset.x + shadowPad)
    }

    @Test
    fun anchoredDropPlacement_respectsGapShadowPaddingAndAlignment() {
        val win = IntSize(1080, 2400)
        val shadowPad = 72
        val cardW = 540
        val cardH = 400
        val popup = IntSize(cardW + shadowPad * 2, cardH + shadowPad * 2)
        val margin = 48
        val gap = 30

        // Overflow button near top-right: expands downward with gap and aligns right edge to button
        val overflowAnchor = IntRect(900, 120, 1032, 252)
        val overflowPlacement = computeAnchoredDropPlacement(
            anchorBounds = overflowAnchor,
            windowSize = win,
            popupSize = popup,
            safeMarginPx = margin,
            topInsetPx = 80,
            gapPx = gap,
            shadowPaddingPx = shadowPad,
            preferUpward = false,
            horizontalAlign = AnchorHorizontalAlign.END
        )
        assertFalse(overflowPlacement.expandUpward)
        val overflowCardX = overflowPlacement.offset.x + shadowPad
        val overflowCardY = overflowPlacement.offset.y + shadowPad
        assertEquals(overflowAnchor.right - cardW, overflowCardX)
        assertEquals(overflowAnchor.bottom + gap, overflowCardY)

        // Bottom-left attachment button: expands upward above button with gap
        val plusAnchor = IntRect(48, 2150, 186, 2288)
        val plusPlacement = computeAnchoredDropPlacement(
            anchorBounds = plusAnchor,
            windowSize = win,
            popupSize = popup,
            safeMarginPx = margin,
            topInsetPx = 80,
            gapPx = gap,
            shadowPaddingPx = shadowPad,
            preferUpward = true,
            horizontalAlign = AnchorHorizontalAlign.START
        )
        assertTrue(plusPlacement.expandUpward)
        assertEquals(plusAnchor.left - shadowPad, plusPlacement.offset.x)
        assertEquals(plusAnchor.top - gap - cardH - shadowPad, plusPlacement.offset.y)
    }

    @Test
    fun markdownSanitizer_stripsAnsiControlEntitiesAndPreviewSymbols() {
        val rawNoise = "\u001B[32mOK\u001B[0m &amp; Ready\uFFFD\u200B<details>hidden</details> line1<br/>line2"
        val sanitized = sanitizeMessageText(rawNoise)
        assertEquals("OK & Readyhidden line1\nline2", sanitized)

        val preview = stripMarkdownForPreview("### **周报** `v1.2` 已完成\n+ 查看 [文档](https://example.com) \\*正常\\*")
        assertEquals("周报 v1.2 已完成 查看 文档 *正常*", preview)

        val digestNoise = "[digest] · tools: shell ×2 (from tool previews) · reply: 在的，有什么事要处理直接说就行。"
        assertEquals("在的，有什么事要处理直接说就行。", sanitizeMessageText(digestNoise))
        assertEquals("在的，有什么事要处理直接说就行。", stripMarkdownForPreview(digestNoise))

        val mdWithTableBr = """
            #### 四级标题
            + 任务项一
            | 项目 | 说明 |
            | --- | --- |
            | 发布 | 第一行<br>第二行 |
        """.trimIndent()
        val blocks = parseMarkdownBlocks(mdWithTableBr)
        assertTrue(blocks.any { it is MdBlock.Heading && it.level == 4 && it.text == "四级标题" })
        assertTrue(blocks.any { it is MdBlock.BulletList && it.items.firstOrNull()?.text == "任务项一" })
        val table = blocks.filterIsInstance<MdBlock.Table>().firstOrNull()
        assertEquals("第一行\n第二行", table?.rows?.firstOrNull()?.getOrNull(1))
    }

    @Test
    fun parseModelOptions_handlesObjectsStringsAvailableModelsAndFallbacks() {
        val mixedPayload = """
            {
              "instances": [
                {
                  "id": "claude",
                  "provider": "Anthropic",
                  "availableModels": ["claude-sonnet-4-5", "claude-opus-4"]
                },
                {
                  "id": "codex",
                  "driver": "OpenAI",
                  "models": [
                    { "id": "gpt-5.4", "displayName": "GPT-5.4" },
                    { "model": "gpt-5.4-mini", "label": "GPT-5.4 Mini" }
                  ]
                },
                {
                  "id": "custom-local",
                  "type": "Ollama",
                  "defaultModel": "qwen2.5:32b"
                }
              ],
              "models": [
                { "instanceId": "claude", "model": "claude-sonnet-4-5", "label": "Duplicate Should Dedup" },
                { "instanceId": "gemini", "model": "gemini-2.5-pro", "label": "Gemini 2.5 Pro", "provider": "Google" }
              ]
            }
        """.trimIndent()

        val parsed = MausApiClient.parseModelOptions(mixedPayload)
        assertEquals(6, parsed.size)
        assertTrue(parsed.any { it.instanceId == "claude" && it.model == "claude-sonnet-4-5" && it.provider == "Anthropic" })
        assertTrue(parsed.any { it.instanceId == "claude" && it.model == "claude-opus-4" })
        assertTrue(parsed.any { it.instanceId == "codex" && it.model == "gpt-5.4" && it.label == "GPT-5.4" && it.provider == "OpenAI" })
        assertTrue(parsed.any { it.instanceId == "codex" && it.model == "gpt-5.4-mini" && it.label == "GPT-5.4 Mini" })
        assertTrue(parsed.any { it.instanceId == "custom-local" && it.model == "qwen2.5:32b" && it.provider == "Ollama" })
        assertTrue(parsed.any { it.instanceId == "gemini" && it.model == "gemini-2.5-pro" && it.provider == "Google" })
    }

    @Test
    fun wireBot_effectiveAvatarAndNestedMascotSyncCorrectly() {
        val syncedBot = WireBot(
            id = "bot_cloud",
            name = "CloudBot",
            avatarUrl = "/api/attachments/bot_avatar.png",
            avatarCrop = "mascot",
            mascot = buildJsonObject {
                put("body", "drop")
                put("bodyColor", "#007AFF")
                put("faceColor", "black")
                put("expression", "curious")
            }
        )
        assertEquals("/api/attachments/bot_avatar.png", syncedBot.effectiveAvatarUrl())
        assertEquals("drop", syncedBot.effectiveMascotBody())
        assertEquals("#007AFF", syncedBot.effectiveMascotColor())
        assertEquals("black", syncedBot.effectiveMascotFaceColor())
        assertEquals("curious", syncedBot.effectiveMascotExpression())
    }

    @Test
    fun officialMascotAssets_allTenBodiesAndAnimStatesValid() {
        assertEquals(10, OFFICIAL_MASCOT_BODIES.size)
        for (shape in MascotShape.entries) {
            val spec = OFFICIAL_MASCOT_BODIES[shape.wireId]
            assertNotNull("Missing official body spec for ${shape.wireId}", spec)
            assertTrue(spec!!.pathData.isNotBlank())
            assertTrue(spec.fitScale > 0f)
            assertTrue(spec.anchorScale > 0f)
        }

        val face21 = buildOfficialFaceGeometry(21)
        assertEquals(48, face21.leftEye.size)
        assertEquals(48, face21.rightEye.size)

        assertEquals(MascotAnimState.WORKING, resolveMascotAnimState(isRunning = true, isAlerting = true, isNotifying = true))
        assertEquals(MascotAnimState.ALERTING, resolveMascotAnimState(isRunning = false, isAlerting = true, isNotifying = true))
        assertEquals(MascotAnimState.NOTIFYING, resolveMascotAnimState(isRunning = false, isAlerting = false, isNotifying = true))
        assertEquals(MascotAnimState.IDLE, resolveMascotAnimState(isRunning = false, isAlerting = false, isNotifying = false))
    }

    @Test
    fun receiptFiltering_systemHarnessGuard_andRepositoryDeduplication() {
        val digestRow = WireMessage(
            id = "m_digest",
            role = "bot",
            kind = "digest",
            text = "[digest] · tools: shell ×2 (from tool previews) · reply: 在的，有什么事要处理直接说就行。",
            at = 200L
        )
        val fallbackDigestRow = WireMessage(
            id = "m_digest_text",
            role = "bot",
            kind = "text",
            text = "[digest] · reply: 好的，我先看一下。",
            at = 201L
        )
        val realReplyRow = WireMessage(
            id = "m_reply",
            role = "bot",
            kind = "text",
            text = "在的，有什么事要处理直接说就行。",
            at = 202L,
            turnTerminal = true
        )
        val subagentRow = WireMessage(id = "m_sub", role = "bot", kind = "subagent", text = "subagent done", at = 203L)
        val reactionOnly = WireMessage(id = "m_react", role = "bot", kind = "text", reaction = "👍", text = null, at = 204L)

        assertTrue(digestRow.isDigestMessage())
        assertTrue(digestRow.isReceiptMessage())
        assertTrue(fallbackDigestRow.isDigestMessage())
        assertFalse(realReplyRow.isDigestMessage())
        assertFalse(realReplyRow.isReceiptMessage())

        // Hidden from chat when hideToolLogs=true; digest shows compact summary only when hideToolLogs=false
        assertTrue(digestRow.isHiddenFromChat(hideToolLogs = true))
        assertFalse(digestRow.isHiddenFromChat(hideToolLogs = false))
        assertTrue(subagentRow.isHiddenFromChat(hideToolLogs = false))
        assertTrue(reactionOnly.isHiddenFromChat(hideToolLogs = false))
        assertFalse(realReplyRow.isHiddenFromChat(hideToolLogs = true))

        // Never shown as home list preview
        assertTrue(digestRow.isHiddenFromPreview(hideToolLogs = false))
        assertTrue(fallbackDigestRow.isHiddenFromPreview(hideToolLogs = false))
        assertTrue(subagentRow.isHiddenFromPreview(hideToolLogs = false))
        assertFalse(realReplyRow.isHiddenFromPreview(hideToolLogs = true))

        assertEquals("tools: shell ×2", extractDigestToolSummary(digestRow.text.orEmpty()))
        assertEquals("", extractDigestToolSummary(fallbackDigestRow.text.orEmpty()))

        // System harness leakage stripped cleanly
        val leaked = "The following is a <SYSTEM_MESSAGE>\ninternal task finished\n</SYSTEM_MESSAGE>\n实际回复内容"
        assertEquals("实际回复内容", sanitizeMessageText(leaked).trim())

        // Repository deduplication by id, sendId, and optimistic local fallback
        val localUser = WireMessage(
            id = "local_s1",
            role = "user",
            kind = "text",
            text = "你好",
            at = 1000L,
            sendId = "s1",
            clientId = "s1",
            localPending = true
        )
        val serverUserNoSendId = WireMessage(
            id = "srv_u1",
            role = "user",
            kind = "text",
            text = "你好",
            at = 1200L
        )
        val afterUserUpsert = MausRepository.mergeUpsertMessage(listOf(localUser), serverUserNoSendId)
        assertEquals(1, afterUserUpsert.size)
        assertEquals("srv_u1", afterUserUpsert[0].id)
        assertFalse(afterUserUpsert[0].localPending)

        val firstReply = realReplyRow.copy(text = "在的")
        val patchedReply = realReplyRow
        val afterReplyPatch = MausRepository.mergeUpsertMessage(afterUserUpsert + firstReply, patchedReply)
        assertEquals(2, afterReplyPatch.size)
        assertEquals("在的，有什么事要处理直接说就行。", afterReplyPatch[1].text)
    }
}
