package com.grokmaus.android.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.encodeToString

class LocalStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("grok_maus_prefs", Context.MODE_PRIVATE)

    @Volatile
    private var cachedConnections: List<ServerConnection>? = null

    @Volatile
    private var cachedDrafts: Map<String, String>? = null

    fun loadConnections(): List<ServerConnection> {
        cachedConnections?.let { return it }
        val raw = prefs.getString(KEY_CONNECTIONS, null) ?: return emptyList<ServerConnection>().also {
            cachedConnections = it
        }
        val base = runCatching {
            MausJson.decodeFromString<List<ServerConnection>>(raw)
        }.getOrDefault(emptyList())
        val merged = base.map { conn ->
            val separateCursor = prefs.getString("$KEY_CURSOR_PREFIX${conn.id}", null)
            if (!separateCursor.isNullOrBlank()) conn.copy(lastEventId = separateCursor) else conn
        }
        cachedConnections = merged
        return merged
    }

    fun saveConnections(connections: List<ServerConnection>) {
        cachedConnections = connections
        prefs.edit()
            .putString(KEY_CONNECTIONS, MausJson.encodeToString(connections))
            .apply()
    }

    fun getActiveConnectionId(): String? = prefs.getString(KEY_ACTIVE_CONN_ID, null)

    fun setActiveConnectionId(id: String?) {
        prefs.edit().putString(KEY_ACTIVE_CONN_ID, id).apply()
    }

    fun updateCursor(connectionId: String, cursor: String) {
        if (connectionId.isBlank() || cursor.isBlank()) return
        cachedConnections = cachedConnections?.map { conn ->
            if (conn.id == connectionId) conn.copy(lastEventId = cursor) else conn
        }
        prefs.edit().putString("$KEY_CURSOR_PREFIX$connectionId", cursor).apply()
    }

    fun isKeepAliveEnabled(): Boolean = prefs.getBoolean(KEY_KEEP_ALIVE, true)

    fun setKeepAliveEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KEEP_ALIVE, enabled).apply()
    }

    fun isHideToolLogs(): Boolean = prefs.getBoolean(KEY_HIDE_TOOL_LOGS, true)

    fun setHideToolLogs(hide: Boolean) {
        prefs.edit().putBoolean(KEY_HIDE_TOOL_LOGS, hide).apply()
    }

    fun isDemoMode(): Boolean = prefs.getBoolean(KEY_DEMO_MODE, false)

    fun setDemoMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DEMO_MODE, enabled).apply()
    }

    fun isPreferComputerVoice(): Boolean = prefs.getBoolean(KEY_PREFER_COMPUTER_VOICE, true)

    fun setPreferComputerVoice(prefer: Boolean) {
        prefs.edit().putBoolean(KEY_PREFER_COMPUTER_VOICE, prefer).apply()
    }

    fun isAutoSpeakReplies(): Boolean = prefs.getBoolean(KEY_AUTO_SPEAK_REPLIES, false)

    fun setAutoSpeakReplies(autoSpeak: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_SPEAK_REPLIES, autoSpeak).apply()
    }

    fun isHapticsEnabled(): Boolean = prefs.getBoolean(KEY_HAPTICS_ENABLED, true)

    fun setHapticsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HAPTICS_ENABLED, enabled).apply()
    }

    fun hasNotifiedKey(key: String): Boolean {
        val set = prefs.getStringSet(KEY_NOTIFIED_KEYS, emptySet()) ?: emptySet()
        return set.contains(key)
    }

    fun markNotifiedKey(key: String) {
        val current = (prefs.getStringSet(KEY_NOTIFIED_KEYS, emptySet()) ?: emptySet()).toMutableSet()
        if (current.size > 200) {
            current.clear()
        }
        current.add(key)
        prefs.edit().putStringSet(KEY_NOTIFIED_KEYS, current).apply()
    }

    fun loadDrafts(): Map<String, String> {
        cachedDrafts?.let { return it }
        val raw = prefs.getString(KEY_DRAFTS, null) ?: return emptyMap<String, String>().also {
            cachedDrafts = it
        }
        val decoded = runCatching {
            MausJson.decodeFromString<Map<String, String>>(raw)
        }.getOrDefault(emptyMap())
        cachedDrafts = decoded
        return decoded
    }

    fun saveDraft(threadId: String, text: String) {
        if (threadId.isBlank()) return
        val current = loadDrafts().toMutableMap()
        if (text.isBlank()) {
            current.remove(threadId)
        } else {
            if (current.size > 80 && !current.containsKey(threadId)) {
                val oldestKey = current.keys.firstOrNull()
                if (oldestKey != null) current.remove(oldestKey)
            }
            current[threadId] = text
        }
        cachedDrafts = current
        prefs.edit().putString(KEY_DRAFTS, MausJson.encodeToString(current)).apply()
    }

    fun getChatFontScale(): ChatFontScale =
        ChatFontScale.fromKey(prefs.getString(KEY_CHAT_FONT_SCALE, null))

    fun setChatFontScale(scale: ChatFontScale) {
        prefs.edit().putString(KEY_CHAT_FONT_SCALE, scale.name).apply()
    }

    fun isLandscapeEnabled(): Boolean = prefs.getBoolean(KEY_LANDSCAPE_ENABLED, false)

    fun setLandscapeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LANDSCAPE_ENABLED, enabled).apply()
    }

    fun loadNotificationPrefs(): NotificationPreferences {
        val raw = prefs.getString(KEY_NOTIFICATION_PREFS, null) ?: return NotificationPreferences()
        return runCatching {
            MausJson.decodeFromString<NotificationPreferences>(raw)
        }.getOrDefault(NotificationPreferences())
    }

    fun saveNotificationPrefs(value: NotificationPreferences) {
        prefs.edit().putString(KEY_NOTIFICATION_PREFS, MausJson.encodeToString(value)).apply()
    }

    fun loadFailedMessages(): Map<String, List<WireMessage>> {
        val raw = prefs.getString(KEY_FAILED_MESSAGES, null) ?: return emptyMap()
        return runCatching {
            MausJson.decodeFromString<Map<String, List<WireMessage>>>(raw)
        }.getOrDefault(emptyMap())
    }

    fun saveFailedMessages(messagesByThread: Map<String, List<WireMessage>>) {
        val trimmed = LinkedHashMap<String, List<WireMessage>>()
        var remaining = 30
        messagesByThread.forEach { (tid, list) ->
            if (remaining <= 0) return@forEach
            val failed = list.filter { it.localFailed }
            if (failed.isNotEmpty()) {
                val slice = failed.takeLast(remaining)
                trimmed[tid] = slice
                remaining -= slice.size
            }
        }
        prefs.edit().putString(KEY_FAILED_MESSAGES, MausJson.encodeToString(trimmed)).apply()
    }

    companion object {
        private const val KEY_CONNECTIONS = "connections"
        private const val KEY_ACTIVE_CONN_ID = "active_connection_id"
        private const val KEY_CURSOR_PREFIX = "cursor_"
        private const val KEY_KEEP_ALIVE = "keep_alive_enabled"
        private const val KEY_HIDE_TOOL_LOGS = "hide_tool_logs"
        private const val KEY_DEMO_MODE = "demo_mode"
        private const val KEY_PREFER_COMPUTER_VOICE = "prefer_computer_voice"
        private const val KEY_AUTO_SPEAK_REPLIES = "auto_speak_replies"
        private const val KEY_HAPTICS_ENABLED = "haptics_enabled"
        private const val KEY_LANDSCAPE_ENABLED = "landscape_enabled"
        private const val KEY_NOTIFIED_KEYS = "notified_keys"
        private const val KEY_DRAFTS = "thread_drafts"
        private const val KEY_CHAT_FONT_SCALE = "chat_font_scale"
        private const val KEY_NOTIFICATION_PREFS = "notification_prefs"
        private const val KEY_FAILED_MESSAGES = "failed_messages"
    }
}
