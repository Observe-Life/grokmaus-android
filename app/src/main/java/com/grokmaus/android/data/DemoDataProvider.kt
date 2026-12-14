package com.grokmaus.android.data

object DemoDataProvider {

    const val DEMO_CONNECTION_ID = "demo-local-mac"

    fun demoConnection(): ServerConnection = ServerConnection(
        id = DEMO_CONNECTION_ID,
        name = "Demo Mac Studio",
        baseUrl = "http://demo.local:8810",
        token = "demo_token",
        deviceId = "demo_device",
        isDemo = true
    )

    fun createBots(): List<WireBot> {
        val now = System.currentTimeMillis()
        return listOf(
            WireBot(
                id = "bot_chief",
                name = "Chief of Staff",
                title = "统筹主管",
                description = "协调团队日程、汇报与文件审批",
                color = "#8057C8",
                mascotBody = "cursor",
                mascotExpression = "curious",
                threadId = "thread_chief",
                pinned = true,
                chiefOfStaff = true,
                unread = true,
                busy = false,
                notifications = true,
                modelSelection = ModelSelection(
                    instanceId = "claude",
                    model = "claude-sonnet-4-5",
                    label = "Claude Sonnet 4.5",
                    provider = "Anthropic"
                ),
                updatedAt = now - 180_000L
            ),
            WireBot(
                id = "bot_ea",
                name = "EA",
                title = "私人助理",
                description = "日程安排、会议纪要与差旅提醒",
                color = "#007AFF",
                mascotBody = "drop",
                threadId = "thread_ea",
                pinned = true,
                unread = false,
                notifications = true,
                modelSelection = ModelSelection(
                    instanceId = "codex",
                    model = "gpt-5.4",
                    label = "GPT-5.4",
                    provider = "OpenAI"
                ),
                updatedAt = now - 3_600_000L
            ),
            WireBot(
                id = "bot_inbox",
                name = "Inbox Manager",
                title = "收件箱管家",
                description = "自动分类重要邮件并草拟回复",
                color = "#19B85B",
                mascotBody = "cloud",
                threadId = "thread_inbox",
                pinned = true,
                unread = false,
                notifications = true,
                modelSelection = ModelSelection(
                    instanceId = "claude",
                    model = "claude-sonnet-4-5",
                    label = "Claude Sonnet 4.5",
                    provider = "Anthropic"
                ),
                updatedAt = now - 7_200_000L
            ),
            WireBot(
                id = "bot_sales",
                name = "Sales Outbound",
                title = "外呼开发",
                description = "外呼开发信与跟进草稿",
                color = "#0BB7A7",
                mascotBody = "diamond",
                threadId = "thread_sales",
                pinned = false,
                unread = true,
                notifications = true,
                updatedAt = now - 600_000L
            ),
            WireBot(
                id = "bot_talent",
                name = "Talent Scout",
                title = "人才寻访",
                description = "简历筛选与候选人跟进",
                color = "#8B5E3C",
                mascotBody = "drop",
                threadId = "thread_talent",
                pinned = false,
                unread = false,
                notifications = true,
                updatedAt = now - 1_800_000L
            ),
            WireBot(
                id = "bot_growth",
                name = "Growth Marketer",
                title = "增长营销",
                description = "A/B 文案测试与投放复盘",
                color = "#E78531",
                mascotBody = "cursor",
                mascotExpression = "focused",
                threadId = "thread_growth",
                pinned = false,
                unread = false,
                busy = true,
                notifications = true,
                updatedAt = now - 3_000_000L
            ),
            WireBot(
                id = "bot_support",
                name = "Customer Support",
                title = "客户支持",
                description = "工单自动分流与升级处理",
                color = "#F97316",
                mascotBody = "cloud",
                threadId = "thread_support",
                pinned = false,
                unread = false,
                notifications = true,
                updatedAt = now - 86_400_000L
            ),
            WireBot(
                id = "bot_expense",
                name = "Expense Manager",
                title = "报销管家",
                description = "发票识别、归档与报销核验",
                color = "#EC4899",
                mascotBody = "star4",
                threadId = "thread_expense",
                pinned = false,
                unread = true,
                notifications = true,
                updatedAt = now - 90_000_000L
            ),
            WireBot(
                id = "bot_invoice",
                name = "Invoice Collector",
                title = "票据收集",
                description = "从供应商门户定时拉取账单",
                color = "#7C828D",
                mascotBody = "cloud",
                threadId = "thread_invoice",
                pinned = false,
                unread = false,
                notifications = true,
                updatedAt = now - 172_800_000L
            ),
            WireBot(
                id = "bot_hunter",
                name = "Apartment Hunter",
                title = "房源追踪",
                description = "按条件筛选并推送新上架房源",
                color = "#10B981",
                mascotBody = "pill",
                threadId = "thread_hunter",
                pinned = false,
                unread = false,
                notifications = true,
                updatedAt = now - 180_000_000L
            )
        )
    }

    fun createMessages(): Map<String, List<WireMessage>> {
        val now = System.currentTimeMillis()
        return mapOf(
            "thread_chief" to listOf(
                WireMessage(
                    id = "m_c_1",
                    role = "bot",
                    kind = "text",
                    text = "早上好！下午 2 点的董事会材料复核，需要我先发给团队预审吗？",
                    at = now - 900_000L
                ),
                WireMessage(
                    id = "m_c_2",
                    role = "bot",
                    kind = "text",
                    text = "已根据今天从 Salesforce、Mercury、QuickBooks 和 Hex 拉取的最新数据更新全部数字。",
                    at = now - 880_000L
                ),
                WireMessage(
                    id = "m_c_tool_hidden",
                    role = "bot",
                    kind = "activity",
                    tool = WireTool(
                        name = "hex_query_metrics",
                        label = "已读取 Hex Q3 收入报表并生成图表",
                        status = "completed"
                    ),
                    at = now - 870_000L
                ),
                WireMessage(
                    id = "m_c_3",
                    role = "bot",
                    kind = "text",
                    text = "Q3 board deck v4",
                    attachments = listOf(
                        WireAttachment(
                            kind = "file",
                            path = "docs.google.com/presentation/q3-v4",
                            mime = "application/vnd.google-apps.presentation",
                            name = "Q3 board deck v4 · docs.google.com"
                        )
                    ),
                    at = now - 860_000L
                ),
                WireMessage(
                    id = "m_c_4",
                    role = "user",
                    kind = "text",
                    text = "帮我再加一页人员编制（Headcount）统计，数据从 Rippling 拉一下",
                    at = now - 700_000L
                ),
                WireMessage(
                    id = "m_c_5",
                    role = "bot",
                    kind = "text",
                    text = "已拉取并补充到最新一版",
                    at = now - 620_000L
                ),
                WireMessage(
                    id = "m_c_6",
                    role = "bot",
                    kind = "text",
                    text = "Q3 board deck v5",
                    attachments = listOf(
                        WireAttachment(
                            kind = "file",
                            path = "docs.google.com/presentation/q3-v5",
                            mime = "application/vnd.google-apps.presentation",
                            name = "Q3 board deck v5 · docs.google.com"
                        )
                    ),
                    reactions = listOf(MessageReaction(emoji = "👍", by = "user", at = now - 600_000L)),
                    at = now - 610_000L
                ),
                WireMessage(
                    id = "m_c_7",
                    role = "user",
                    kind = "text",
                    text = "不错，准备发给团队吧",
                    at = now - 400_000L
                ),
                WireMessage(
                    id = "m_c_8",
                    role = "bot",
                    kind = "options",
                    at = now - 180_000L,
                    card = OptionCardData(
                        title = "请求发送团队邮件",
                        subtitle = "准备通过 Gmail 向 core-team@company.com 发送《Q3 board deck v5》预览链接",
                        options = listOf("Allow", "Deny"),
                        requestType = "permission",
                        requestId = "demo_req_send_deck",
                        tool = "gmail_send_email",
                        held = "send_email(to='core-team@company.com', attachment='Q3_board_deck_v5')",
                        allowKey = "gmail_send_email",
                        allowSession = true
                    )
                )
            ),
            "thread_sales" to listOf(
                WireMessage(
                    id = "m_s_1",
                    role = "bot",
                    kind = "text",
                    text = "已准备好 8 封高意向客户外呼开发信草稿，等待你的最终审批。",
                    at = now - 600_000L
                ),
                WireMessage(
                    id = "m_s_2",
                    role = "bot",
                    kind = "options",
                    at = now - 590_000L,
                    card = OptionCardData(
                        title = "外呼草稿审批",
                        subtitle = "是否允许 Sales Outbound 将本周 8 封开发信放入发送队列？",
                        options = listOf("Allow", "Deny"),
                        requestType = "permission",
                        requestId = "demo_req_sales_queue",
                        tool = "outbound_email_queue",
                        held = "enqueue_campaign(batch_size=8, channel='outbound')"
                    )
                )
            ),
            "thread_ea" to listOf(
                WireMessage(
                    id = "m_ea_1",
                    role = "bot",
                    kind = "text",
                    text = "今天下午 14:00 董事会复盘，16:30 有 1v1 同步会。需要我帮你预留午休时段吗？",
                    at = now - 3_600_000L
                )
            ),
            "thread_inbox" to listOf(
                WireMessage(
                    id = "m_in_1",
                    role = "bot",
                    kind = "text",
                    text = "上午共整理 24 封新邮件：3 封需要你确认，其余账单与订阅通知已自动归档。",
                    at = now - 7_200_000L
                )
            ),
            "thread_talent" to listOf(
                WireMessage(
                    id = "m_ta_1",
                    role = "bot",
                    kind = "text",
                    text = "已完成后端工程师初筛，6 位候选人已整理进短名单。",
                    at = now - 1_800_000L
                )
            ),
            "thread_growth" to listOf(
                WireMessage(
                    id = "m_gr_1",
                    role = "bot",
                    kind = "text",
                    text = "落地页 A/B 测试文案变体已备好，点击率预估提升 14%。",
                    at = now - 3_000_000L
                )
            ),
            "thread_support" to listOf(
                WireMessage(
                    id = "m_su_1",
                    role = "bot",
                    kind = "text",
                    text = "昨日共处理 12 个客户工单，其中 2 个复杂账单问题已升级转交。",
                    at = now - 86_400_000L
                )
            ),
            "thread_expense" to listOf(
                WireMessage(
                    id = "m_ex_1",
                    role = "bot",
                    kind = "text",
                    text = "差旅票据已完成分类编码，有 1 张酒店水单金额异常需要你核对。",
                    at = now - 90_000_000L
                )
            ),
            "thread_invoice" to listOf(
                WireMessage(
                    id = "m_iv_1",
                    role = "bot",
                    kind = "text",
                    text = "已从各供应商门户拉取 9 张本月电子发票并存入财务目录。",
                    at = now - 172_800_000L
                )
            ),
            "thread_hunter" to listOf(
                WireMessage(
                    id = "m_hu_1",
                    role = "bot",
                    kind = "text",
                    text = "附近有 3 套新房源符合你的通勤和预算筛选条件。",
                    at = now - 180_000_000L
                )
            )
        )
    }

    fun demoModels(): List<ModelOption> = listOf(
        ModelOption("claude", "claude-sonnet-4-5", "Claude Sonnet 4.5", "Anthropic"),
        ModelOption("claude", "claude-opus-4-1", "Claude Opus 4.1", "Anthropic"),
        ModelOption("codex", "gpt-5.4", "GPT-5.4", "OpenAI"),
        ModelOption("grok", "grok-4", "Grok 4", "xAI")
    )
}
