package com.grokmaus.android.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.grokmaus.android.MausApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ApprovalActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val notifId = intent.getIntExtra(MausNotifier.EXTRA_NOTIFICATION_ID, 0)
        val botId = intent.getStringExtra(MausNotifier.EXTRA_BOT_ID) ?: return
        val botName = intent.getStringExtra(MausNotifier.EXTRA_BOT_NAME) ?: "Bot"
        val threadId = intent.getStringExtra(MausNotifier.EXTRA_THREAD_ID) ?: return
        val messageId = intent.getStringExtra(MausNotifier.EXTRA_MESSAGE_ID).orEmpty()
        val requestId = intent.getStringExtra(MausNotifier.EXTRA_REQUEST_ID) ?: return

        val app = context.applicationContext as MausApplication
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = app.repository
                val notifier = app.notifier

                val result = when (action) {
                    MausNotifier.ACTION_ALLOW -> {
                        repo.respondApproval(botId, threadId, messageId, requestId, allow = true, alwaysAllow = false)
                            .map { "✓ 已在通知栏允许该操作" }
                    }
                    MausNotifier.ACTION_DENY -> {
                        repo.respondApproval(botId, threadId, messageId, requestId, allow = false, alwaysAllow = false)
                            .map { "✕ 已拒绝该操作" }
                    }
                    MausNotifier.ACTION_ALWAYS_ALLOW -> {
                        repo.respondApproval(botId, threadId, messageId, requestId, allow = true, alwaysAllow = true)
                            .map { "✓ 已始终允许该类操作" }
                    }
                    MausNotifier.ACTION_ANSWER_CHOICE -> {
                        val choice = intent.getStringExtra(MausNotifier.EXTRA_CHOICE_TEXT).orEmpty()
                        if (choice.isBlank()) {
                            Result.failure(IllegalArgumentException("选项为空"))
                        } else {
                            repo.respondQuestion(botId, threadId, messageId, requestId, choice)
                                .map { "✓ 已回复：$choice" }
                        }
                    }
                    MausNotifier.ACTION_ANSWER_TEXT -> {
                        val inputText = RemoteInput.getResultsFromIntent(intent)
                            ?.getCharSequence(MausNotifier.KEY_REPLY_TEXT)
                            ?.toString()
                            ?.trim()
                            .orEmpty()
                        if (inputText.isBlank()) {
                            Result.failure(IllegalArgumentException("回复内容为空"))
                        } else {
                            repo.respondQuestion(botId, threadId, messageId, requestId, inputText)
                                .map { "✓ 已回复：$inputText" }
                        }
                    }
                    else -> Result.failure(IllegalStateException("未知操作"))
                }

                result.onSuccess { statusText ->
                    if (notifId != 0) {
                        notifier.updateSettled(notifId, botName, statusText, botId, threadId)
                    }
                }.onFailure { err ->
                    if (notifId != 0) {
                        notifier.updateSettled(
                            notifId,
                            botName,
                            "操作未能送达：${err.message ?: "请检查电脑端连接"}",
                            botId,
                            threadId
                        )
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
