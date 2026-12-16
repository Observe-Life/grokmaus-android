package com.grokmaus.android

import com.grokmaus.android.data.BotsResponse
import com.grokmaus.android.data.DemoDataProvider
import com.grokmaus.android.data.MausApiClient
import com.grokmaus.android.data.MausJson
import com.grokmaus.android.data.MausRepository
import com.grokmaus.android.data.MessageReaction
import com.grokmaus.android.data.ModelOption
import com.grokmaus.android.data.ModelSelection
import com.grokmaus.android.data.OFFICIAL_REACTIONS
import com.grokmaus.android.data.PairingParser
import com.grokmaus.android.data.RoutinesResponse
import com.grokmaus.android.data.SearchResponse
import com.grokmaus.android.data.ServerConnection
import com.grokmaus.android.data.ServerEventFrame
import com.grokmaus.android.data.StartupSnapshot
import com.grokmaus.android.data.VoiceOption
import com.grokmaus.android.data.WireAttachment
import com.grokmaus.android.data.WireBot
import com.grokmaus.android.data.WireMessage
import com.grokmaus.android.data.WireTool
import com.grokmaus.android.data.orderModelsWithSelectedFirst
import com.grokmaus.android.ui.screens.computeImageBubbleSizeDp
import com.grokmaus.android.ui.components.AnchorHorizontalAlign
import com.grokmaus.android.ui.components.ChatFeedItem
import com.grokmaus.android.ui.components.MascotAnimState
import com.grokmaus.android.ui.components.MascotShape
import com.grokmaus.android.ui.components.MdBlock
import com.grokmaus.android.ui.components.OFFICIAL_MASCOT_BODIES
import com.grokmaus.android.ui.components.TimelineStepStatus
import com.grokmaus.android.ui.components.buildChatFeedItems
import com.grokmaus.android.ui.components.buildOfficialFaceGeometry
import com.grokmaus.android.ui.components.computeAnchoredDropPlacement
import com.grokmaus.android.ui.components.computeFingerPopupPlacement
import com.grokmaus.android.ui.components.extractDigestToolSummary
import com.grokmaus.android.ui.components.extractTranscriptAttachments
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

    @Test
    fun upstreamNestedInstances_parseCategorizedAndSortedByAvailability() {
        val payload = """
            {
              "instances": [
                {
                  "instanceId": "codex",
                  "driverKind": "codex",
                  "displayName": "Codex",
                  "snapshot": { "state": "unavailable" },
                  "models": {
                    "default": "gpt-5.4",
                    "options": [
                      { "id": "gpt-5.4", "label": "GPT-5.4", "provider": "OpenAI" }
                    ]
                  }
                },
                {
                  "instanceId": "claude",
                  "driverKind": "claudeAgent",
                  "displayName": "Claude",
                  "snapshot": { "state": "available" },
                  "models": {
                    "default": "claude-sonnet-4-5",
                    "options": [
                      { "id": "claude-opus-4-1", "label": "Claude Opus 4.1", "provider": "Anthropic" },
                      { "id": "claude-sonnet-4-5", "label": "Claude Sonnet 4.5", "provider": "Anthropic" }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val options = MausApiClient.parseModelOptions(payload)
        assertEquals(3, options.size)
        // Available instance models sorted before unavailable ones
        assertTrue(options[0].available)
        assertEquals("Claude", options[0].effectiveCategory())
        assertTrue(options[0].isDefault)
        assertEquals("claude-sonnet-4-5", options[0].model)
        assertFalse(options[2].available)
        assertEquals("Codex", options[2].effectiveCategory())
    }

    @Test
    fun botsResponse_withEmbeddedMessagesTasksAndGroups_andRoutinesSearchDecodeCleanly() {
        val botsPayload = """
            {
              "bots": [
                {
                  "id": "b1",
                  "name": "Chief",
                  "threadId": "t_main",
                  "hasMore": true,
                  "tasks": [
                    { "threadId": "t_main", "title": "主对话", "sharedChat": true, "pinned": true },
                    { "threadId": "t_wx", "title": "微信消息", "botApi": true, "unread": true, "updatedAt": 5000 }
                  ],
                  "messages": [
                    { "id": "m1", "role": "bot", "kind": "text", "text": "hello", "at": 1000 }
                  ]
                }
              ],
              "groups": [
                {
                  "id": "g1",
                  "threadId": "tg_1",
                  "name": "项目同步频道",
                  "unread": true,
                  "messages": [
                    { "id": "gm1", "role": "bot", "kind": "text", "text": "频道消息", "at": 2000 }
                  ]
                }
              ]
            }
        """.trimIndent()

        val botsResp = MausJson.decodeFromString<BotsResponse>(botsPayload)
        val bot = botsResp.bots!!.first()
        assertEquals(1, bot.messages?.size)
        assertEquals(true, bot.hasMore)
        val tasks = bot.allTasksSorted()
        assertEquals(2, tasks.size)
        assertEquals("外部/API", tasks.first { it.threadId == "t_wx" }.sourceTag())
        assertEquals("主对话", tasks.first { it.threadId == "t_main" }.sourceTag())
        assertEquals("项目同步频道", botsResp.groups!!.first().name)

        val routinesPayload = """
            {
              "routines": [
                {
                  "id": "r1",
                  "name": "晨报",
                  "prompt": "总结日程",
                  "botId": "b1",
                  "enabled": true,
                  "schedule": { "type": "daily", "time": "09:00", "weekdays": [1,2,3,4,5] }
                }
              ],
              "runs": [
                {
                  "id": "run1",
                  "routineId": "r1",
                  "routineName": "晨报",
                  "botId": "b1",
                  "scheduledFor": 1000,
                  "status": "running",
                  "executionThreadId": "t_run1"
                }
              ]
            }
        """.trimIndent()
        val routinesResp = MausJson.decodeFromString<RoutinesResponse>(routinesPayload)
        assertEquals("工作日 09:00", routinesResp.routines!!.first().schedule.describeLabel())
        assertTrue(routinesResp.runs!!.first().isActive())

        val searchPayload = """
            {
              "hits": [
                {
                  "threadId": "t_wx",
                  "messageId": "m9",
                  "at": 3000,
                  "role": "user",
                  "kind": "text",
                  "snippet": "下午三点半开会",
                  "matchStart": 2,
                  "matchLength": 3,
                  "botId": "b1",
                  "name": "Chief",
                  "task": "微信消息",
                  "onActivePath": true
                }
              ]
            }
        """.trimIndent()
        val searchResp = MausJson.decodeFromString<SearchResponse>(searchPayload)
        assertEquals("微信消息", searchResp.hits!!.first().task)
    }

    @Test
    fun executionTimeline_groupsConsecutiveToolsAndRespectsHideToolLogs() {
        val raw = listOf(
            WireMessage(id = "u1", role = "user", kind = "text", text = "帮我查一下报表", at = 100L),
            WireMessage(
                id = "a1",
                role = "bot",
                kind = "activity",
                tool = WireTool(name = "query_db", label = "查询数据库", status = "completed"),
                at = 200L
            ),
            WireMessage(
                id = "a2",
                role = "bot",
                kind = "activity",
                tool = WireTool(name = "render_chart", label = "生成图表", status = "running"),
                at = 300L
            ),
            WireMessage(
                id = "d1",
                role = "bot",
                kind = "digest",
                text = "[digest] · tools: query_db ×1 · reply: 报表已生成。",
                at = 350L
            ),
            WireMessage(id = "b1", role = "bot", kind = "text", text = "报表已生成。", at = 400L)
        )

        // When running step exists, timeline stays visible even if hideToolLogs = true
        val feedWithHide = buildChatFeedItems(raw, hideToolLogs = true)
        assertEquals(3, feedWithHide.size)
        val timelineRunning = feedWithHide[1] as ChatFeedItem.ExecutionTimelineItem
        assertTrue(timelineRunning.isRunning)
        assertEquals(2, timelineRunning.steps.size)
        assertEquals(TimelineStepStatus.DONE, timelineRunning.steps[0].status)
        assertEquals(TimelineStepStatus.RUNNING, timelineRunning.steps[1].status)

        // Once completed, hideToolLogs = true hides completed timeline while hideToolLogs = false keeps it
        val completedRaw = raw.map { m ->
            if (m.id == "a2") m.copy(tool = m.tool?.copy(status = "completed")) else m
        }
        val completedHidden = buildChatFeedItems(completedRaw, hideToolLogs = true)
        assertEquals(2, completedHidden.size)
        val completedShown = buildChatFeedItems(completedRaw, hideToolLogs = false)
        assertEquals(3, completedShown.size)
        assertFalse((completedShown[1] as ChatFeedItem.ExecutionTimelineItem).isRunning)
    }

    @Test
    fun orderModelsWithSelectedFirst_pinsSelectedWithoutDuplicationAndHandlesFallback() {
        val models = listOf(
            ModelOption("claude", "claude-sonnet-4-5", "Claude Sonnet 4.5", "Anthropic", "Claude"),
            ModelOption("codex", "gpt-5.4", "GPT-5.4", "OpenAI", "Codex"),
            ModelOption("gemini", "gemini-2.5-pro", "Gemini 2.5 Pro", "Google", "Gemini")
        )
        val (pinned, rest) = orderModelsWithSelectedFirst(
            models,
            ModelSelection(instanceId = "codex", model = "gpt-5.4")
        )
        assertNotNull(pinned)
        assertEquals("gpt-5.4", pinned!!.model)
        assertEquals(2, rest.size)
        assertFalse(rest.any { it.model == "gpt-5.4" })

        val (fallbackPinned, allRest) = orderModelsWithSelectedFirst(
            models,
            ModelSelection(instanceId = "grok", model = "grok-4", label = "Grok 4", provider = "xAI")
        )
        assertNotNull(fallbackPinned)
        assertEquals("Grok 4", fallbackPinned!!.label)
        assertEquals(3, allRest.size)
    }

    @Test
    fun parseThreadMessagesResponse_handlesObjectStoppedByAndMalformedRowResiliently() {
        val payload = """
            {
              "messages": [
                {
                  "id": "m1",
                  "role": "bot",
                  "kind": "text",
                  "at": 1000,
                  "stoppedBy": { "name": "Alice", "id": "u1" },
                  "comm": { "withName": "Planner" },
                  "inbox": true
                },
                {
                  "id": "m2",
                  "role": "bot",
                  "kind": "options",
                  "text": "Fallback text",
                  "at": 2000,
                  "card": "invalid_not_an_object"
                },
                {
                  "id": "m3",
                  "role": "user",
                  "kind": "text",
                  "text": "Normal line",
                  "at": 3000
                }
              ],
              "hasMore": true,
              "activeLeafId": "m3"
            }
        """.trimIndent()

        val resp = MausApiClient.parseThreadMessagesResponse(payload)
        assertEquals(true, resp.hasMore)
        assertEquals("m3", resp.activeLeafId)
        val msgs = resp.messages
        assertNotNull(msgs)
        assertEquals(3, msgs!!.size)
        assertEquals("m1", msgs[0].id)
        assertEquals("协作消息 · Planner", msgs[0].fallbackDisplayText())
        assertEquals("m2", msgs[1].id)
        assertEquals("Fallback text", msgs[1].text)
        assertEquals("m3", msgs[2].id)
        assertEquals("Normal line", msgs[2].text)
    }

    @Test
    fun applyRuntimeEventToSteps_tracksLiveChecklistLifecycleCleanly() {
        var steps = MausRepository.applyRuntimeEventToSteps(
            existing = listOf(
                com.grokmaus.android.ui.components.TimelineStep("old", "旧步骤", "", TimelineStepStatus.DONE, 100L)
            ),
            event = buildJsonObject { put("type", "turn.started") }
        )!!
        assertTrue(steps.isEmpty())

        steps = MausRepository.applyRuntimeEventToSteps(
            existing = steps,
            event = buildJsonObject {
                put("type", "item.started")
                put("itemType", "tool")
                put("itemId", "call_1")
                put("title", "读取配置文件")
                put("summary", "config.json")
            },
            nowMs = 200L
        )!!
        assertEquals(1, steps.size)
        assertEquals(TimelineStepStatus.RUNNING, steps[0].status)
        assertEquals("读取配置文件", steps[0].title)

        steps = MausRepository.applyRuntimeEventToSteps(
            existing = steps,
            event = buildJsonObject {
                put("type", "turn.progress")
                put("activity", "read")
                put("itemId", "call_1")
                put("target", "读取 config.json")
                put("detail", "app/config.json")
            },
            nowMs = 250L
        )!!
        assertEquals(1, steps.size)
        assertEquals("读取 config.json", steps[0].title)
        assertEquals("app/config.json", steps[0].detail)

        steps = MausRepository.applyRuntimeEventToSteps(
            existing = steps,
            event = buildJsonObject {
                put("type", "item.completed")
                put("itemType", "tool")
                put("itemId", "call_1")
                put("ok", true)
            },
            nowMs = 300L
        )!!
        assertEquals(TimelineStepStatus.DONE, steps[0].status)

        steps = MausRepository.applyRuntimeEventToSteps(
            existing = steps + com.grokmaus.android.ui.components.TimelineStep("call_2", "执行构建", "", TimelineStepStatus.RUNNING, 350L),
            event = buildJsonObject {
                put("type", "turn.completed")
                put("ok", true)
            },
            nowMs = 400L
        )!!
        assertEquals(2, steps.size)
        assertTrue(steps.all { it.status == TimelineStepStatus.DONE })
    }

    @Test
    fun composeAndExtractAttachments_roundTripsImagesAndVideosCleanly() {
        val attachments = listOf(
            WireAttachment(kind = "image", path = "/api/attachments/pic-1.jpg", mime = "image/jpeg", name = "photo & \"1\".jpg"),
            WireAttachment(kind = "file", path = "/api/attachments/clip-1.mp4", mime = "video/mp4", name = "demo.mp4")
        )
        // Attachment-only message still produces valid non-empty upstream tag text
        val composedOnly = MausApiClient.composeMessageWithAttachments("", attachments)
        assertTrue(composedOnly.contains("<attached-image path=\"/api/attachments/pic-1.jpg\" name=\"photo &amp; &quot;1&quot;.jpg\" />"))
        assertTrue(composedOnly.contains("<attached-file path=\"/api/attachments/clip-1.mp4\" name=\"demo.mp4\" />"))

        val composedMixed = MausApiClient.composeMessageWithAttachments("请看下这个视频和截图", attachments)
        val parsed = extractTranscriptAttachments(composedMixed)
        assertEquals("请看下这个视频和截图", parsed.displayText)
        assertEquals(2, parsed.attachments.size)
        assertEquals("image", parsed.attachments[0].kind)
        assertEquals("/api/attachments/pic-1.jpg", parsed.attachments[0].path)
        assertEquals("photo & \"1\".jpg", parsed.attachments[0].name)
        assertEquals("file", parsed.attachments[1].kind)
        assertEquals("/api/attachments/clip-1.mp4", parsed.attachments[1].path)
        assertEquals("demo.mp4", parsed.attachments[1].name)

        // List/notification preview replaces raw tags cleanly
        assertEquals("请看下这个视频和截图 [图片] [文件]", stripMarkdownForPreview(composedMixed))
    }

    @Test
    fun mergeServerMessageList_preservesFailedMessagesAcrossRefresh() {
        val failedOlder = WireMessage(
            id = "local_s1",
            role = "user",
            kind = "text",
            text = "未发送成功的消息",
            at = 1_000L,
            sendId = "s1",
            localFailed = true
        )
        val serverList = listOf(
            WireMessage(id = "srv_1", role = "bot", kind = "text", text = "早安", at = 900L)
        )
        // Even well past 60s, failed messages remain visible after server refresh
        val afterRefresh = MausRepository.mergeServerMessageList(
            existing = listOf(failedOlder),
            fetched = serverList,
            keepOlderExisting = false,
            nowMs = 500_000L
        )
        assertEquals(2, afterRefresh.size)
        assertTrue(afterRefresh.any { it.id == "local_s1" && it.localFailed })

        // Once retried and confirmed by server with matching sendId, localFailed copy is replaced
        val serverAck = listOf(
            WireMessage(id = "srv_1", role = "bot", kind = "text", text = "早安", at = 900L),
            WireMessage(id = "srv_2", role = "user", kind = "text", text = "未发送成功的消息", at = 1_000L, sendId = "s1")
        )
        val afterAck = MausRepository.mergeServerMessageList(
            existing = afterRefresh,
            fetched = serverAck,
            keepOlderExisting = false,
            nowMs = 500_000L
        )
        assertEquals(2, afterAck.size)
        assertFalse(afterAck.any { it.localFailed })
        assertTrue(afterAck.any { it.id == "srv_2" })
    }

    @Test
    fun searchToChatForward_handlesInChatBackVsResultJump() {
        // Returning from in-chat Search back to the same Chat without selecting a hit must animate backward
        assertFalse(isSearchToChatForward(initialBotId = "bot_1", targetBotId = "bot_1", focusMessageId = null))

        // Jumping to a matched message inside the same Chat animates forward
        assertTrue(isSearchToChatForward(initialBotId = "bot_1", targetBotId = "bot_1", focusMessageId = "msg_42"))

        // Opening another Bot from global/in-chat Search or opening from Home Search animates forward
        assertTrue(isSearchToChatForward(initialBotId = "bot_1", targetBotId = "bot_2", focusMessageId = null))
        assertTrue(isSearchToChatForward(initialBotId = null, targetBotId = "bot_1", focusMessageId = null))
    }

    @Test
    fun computeImageBubbleSizeDp_adaptsToLandscapePortraitSquareAndExtremes() {
        val maxW = 244f

        // 16:9 landscape -> wide bubble (width > height)
        val (lw, lh) = computeImageBubbleSizeDp(1920, 1080, maxWidthDp = maxW)
        assertEquals(maxW, lw, 0.01f)
        assertTrue(lw > lh)
        assertEquals(maxW / (16f / 9f), lh, 0.5f)

        // 9:19.5 portrait -> tall bubble (height > width)
        val (pw, ph) = computeImageBubbleSizeDp(1080, 2340, maxWidthDp = maxW)
        assertTrue(ph > pw)
        assertEquals(300f, ph, 0.5f)
        assertEquals(300f * (1080f / 2340f), pw, 0.5f)

        // 1:1 square -> equal width and height
        val (sw, sh) = computeImageBubbleSizeDp(1000, 1000, maxWidthDp = maxW)
        assertEquals(sw, sh, 0.01f)

        // Extreme ratios stay clamped within bounds
        val (ewWide, ehWide) = computeImageBubbleSizeDp(5000, 500, maxWidthDp = maxW)
        assertEquals(maxW, ewWide, 0.01f)
        assertTrue(ehWide >= 96f && ehWide <= 300f)

        val (ewTall, ehTall) = computeImageBubbleSizeDp(200, 2000, maxWidthDp = maxW)
        assertTrue(ewTall >= 108f && ewTall <= maxW)
        assertEquals(300f, ehTall, 0.5f)
    }

    @Test
    fun startupSnapshot_roundTripsCleanly() {
        val snap = StartupSnapshot(
            connectionId = "conn_1",
            bots = listOf(WireBot(id = "bot_1", name = "Chief", threadId = "t_1")),
            messagesByThread = mapOf(
                "t_1" to listOf(WireMessage(id = "m_1", role = "bot", kind = "text", text = "Ready", at = 1234L))
            ),
            activeThreadByBot = mapOf("bot_1" to "t_1"),
            hasMoreByThread = mapOf("t_1" to true),
            savedAt = 9999L
        )
        val encoded = MausJson.encodeToString(StartupSnapshot.serializer(), snap)
        val decoded = MausJson.decodeFromString(StartupSnapshot.serializer(), encoded)
        assertEquals("conn_1", decoded.connectionId)
        assertEquals(1, decoded.bots.size)
        assertEquals("Ready", decoded.messagesByThread["t_1"]?.firstOrNull()?.text)
        assertEquals(true, decoded.hasMoreByThread["t_1"])
    }
}
