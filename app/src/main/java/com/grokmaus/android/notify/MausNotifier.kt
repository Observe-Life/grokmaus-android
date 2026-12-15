package com.grokmaus.android.notify

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.grokmaus.android.MainActivity
import com.grokmaus.android.R
import com.grokmaus.android.data.PendingApprovalItem

class MausNotifier(private val context: Context) {

    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        ensureChannels()
    }

    fun ensureChannels() {
        val keepalive = NotificationChannel(
            CHANNEL_KEEPALIVE,
            "后台长连接状态（可安全关闭）",
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = "仅用于后台保活标识，可直接在系统设置中关闭此通道，不影响审批与回复提醒"
            lockscreenVisibility = Notification.VISIBILITY_SECRET
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
        }

        val approval = NotificationChannel(
            CHANNEL_APPROVAL,
            "Bot 审批与提问（高优先级）",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Bot 请求执行敏感操作或提问时立即弹出，支持直接在通知栏审批或回复"
            enableLights(true)
            enableVibration(true)
        }

        val message = NotificationChannel(
            CHANNEL_MESSAGE,
            "Bot 新回复",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Bot 完成任务或发来新消息时的提醒"
        }

        manager.createNotificationChannel(keepalive)
        manager.createNotificationChannel(approval)
        manager.createNotificationChannel(message)
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun isKeepAliveChannelHidden(): Boolean {
        val channel = manager.getNotificationChannel(CHANNEL_KEEPALIVE) ?: return false
        return channel.importance == NotificationManager.IMPORTANCE_NONE
    }

    fun buildKeepAliveNotification(statusText: String): Notification {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            1001,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_KEEPALIVE)
            .setSmallIcon(R.drawable.ic_maus_launcher_fg)
            .setContentTitle("OpenMausBot（非官方）后台服务")
            .setContentText(statusText)
            .setOngoing(false)
            .setSilent(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(pi)
            .build()
    }

    fun showApprovalNotification(
        item: PendingApprovalItem,
        hideLockScreenContent: Boolean = false
    ) {
        if (!hasNotificationPermission()) return
        val notifId = notificationIdForRequest(item.requestId)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_BOT_ID, item.botId)
            putExtra(EXTRA_THREAD_ID, item.threadId)
        }
        val contentPi = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_APPROVAL)
            .setSmallIcon(R.drawable.ic_maus_launcher_fg)
            .setContentTitle("${item.botName} · ${item.title}")
            .setContentText(item.subtitle)
            .setStyle(NotificationCompat.BigTextStyle().bigText(item.subtitle))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(contentPi)

        if (hideLockScreenContent) {
            val publicVersion = NotificationCompat.Builder(context, CHANNEL_APPROVAL)
                .setSmallIcon(R.drawable.ic_maus_launcher_fg)
                .setContentTitle("OpenMausBot（非官方）")
                .setContentText("收到一条待处理的审批/提问")
                .setAutoCancel(true)
                .build()
            builder.setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion)
        }

        if (item.isQuestion) {
            val remoteInput = RemoteInput.Builder(KEY_REPLY_TEXT)
                .setLabel("直接回复给 ${item.botName}...")
                .build()
            val replyIntent = createActionIntent(
                action = ACTION_ANSWER_TEXT,
                notifId = notifId,
                item = item
            )
            // RemoteInput PendingIntent on Android 12+ MUST be FLAG_MUTABLE
            val replyPi = PendingIntent.getBroadcast(
                context,
                notifId * 10 + 1,
                replyIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            val replyAction = NotificationCompat.Action.Builder(
                android.R.drawable.ic_menu_send,
                "快捷回复",
                replyPi
            ).addRemoteInput(remoteInput).build()
            builder.addAction(replyAction)

            // Attach up to 2 quick choice buttons if question provides options
            item.options.take(2).forEachIndexed { idx, opt ->
                val pickIntent = createActionIntent(
                    action = ACTION_ANSWER_CHOICE,
                    notifId = notifId,
                    item = item,
                    choiceText = opt
                )
                val pickPi = PendingIntent.getBroadcast(
                    context,
                    notifId * 10 + 2 + idx,
                    pickIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.addAction(0, opt, pickPi)
            }
        } else {
            val allowPi = PendingIntent.getBroadcast(
                context,
                notifId * 10 + 1,
                createActionIntent(ACTION_ALLOW, notifId, item),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val denyPi = PendingIntent.getBroadcast(
                context,
                notifId * 10 + 2,
                createActionIntent(ACTION_DENY, notifId, item),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "允许", allowPi)
            builder.addAction(0, "拒绝", denyPi)

            if (item.canAlwaysAllow) {
                val alwaysPi = PendingIntent.getBroadcast(
                    context,
                    notifId * 10 + 3,
                    createActionIntent(ACTION_ALWAYS_ALLOW, notifId, item),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.addAction(0, "始终允许", alwaysPi)
            }
        }

        manager.notify(notifId, builder.build())
    }

    fun showMessageNotification(
        botId: String,
        botName: String,
        threadId: String,
        body: String,
        hideLockScreenContent: Boolean = false
    ) {
        if (!hasNotificationPermission()) return
        val notifId = ("msg:$botId:$threadId").hashCode()
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_BOT_ID, botId)
            putExtra(EXTRA_THREAD_ID, threadId)
        }
        val pi = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_MESSAGE)
            .setSmallIcon(R.drawable.ic_maus_launcher_fg)
            .setContentTitle(botName)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pi)
        if (hideLockScreenContent) {
            val publicVersion = NotificationCompat.Builder(context, CHANNEL_MESSAGE)
                .setSmallIcon(R.drawable.ic_maus_launcher_fg)
                .setContentTitle("OpenMausBot（非官方）")
                .setContentText("收到一条新回复")
                .setAutoCancel(true)
                .build()
            builder.setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion)
        }
        manager.notify(notifId, builder.build())
    }

    fun updateSettled(notifId: Int, botName: String, statusText: String, botId: String, threadId: String) {
        if (!hasNotificationPermission()) return
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_BOT_ID, botId)
            putExtra(EXTRA_THREAD_ID, threadId)
        }
        val pi = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, CHANNEL_APPROVAL)
            .setSmallIcon(R.drawable.ic_maus_launcher_fg)
            .setContentTitle(botName)
            .setContentText(statusText)
            .setSilent(true)
            .setTimeoutAfter(3500L)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        manager.notify(notifId, notif)
    }

    fun cancelNotification(requestId: String) {
        manager.cancel(notificationIdForRequest(requestId))
    }

    private fun createActionIntent(
        action: String,
        notifId: Int,
        item: PendingApprovalItem,
        choiceText: String? = null
    ): Intent {
        return Intent(context, ApprovalActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_NOTIFICATION_ID, notifId)
            putExtra(EXTRA_BOT_ID, item.botId)
            putExtra(EXTRA_BOT_NAME, item.botName)
            putExtra(EXTRA_THREAD_ID, item.threadId)
            putExtra(EXTRA_MESSAGE_ID, item.messageId)
            putExtra(EXTRA_REQUEST_ID, item.requestId)
            if (choiceText != null) putExtra(EXTRA_CHOICE_TEXT, choiceText)
        }
    }

    companion object {
        const val CHANNEL_KEEPALIVE = "maus_keepalive"
        const val CHANNEL_APPROVAL = "maus_approval"
        const val CHANNEL_MESSAGE = "maus_message"

        const val ACTION_ALLOW = "com.grokmaus.android.ACTION_ALLOW"
        const val ACTION_DENY = "com.grokmaus.android.ACTION_DENY"
        const val ACTION_ALWAYS_ALLOW = "com.grokmaus.android.ACTION_ALWAYS_ALLOW"
        const val ACTION_ANSWER_TEXT = "com.grokmaus.android.ACTION_ANSWER_TEXT"
        const val ACTION_ANSWER_CHOICE = "com.grokmaus.android.ACTION_ANSWER_CHOICE"

        const val KEY_REPLY_TEXT = "key_reply_text"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val EXTRA_BOT_ID = "extra_bot_id"
        const val EXTRA_BOT_NAME = "extra_bot_name"
        const val EXTRA_THREAD_ID = "extra_thread_id"
        const val EXTRA_MESSAGE_ID = "extra_message_id"
        const val EXTRA_REQUEST_ID = "extra_request_id"
        const val EXTRA_CHOICE_TEXT = "extra_choice_text"

        fun notificationIdForRequest(requestId: String): Int {
            return (requestId.hashCode() and 0x7FFFFFFF).coerceAtLeast(2000)
        }
    }
}
