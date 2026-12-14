package com.grokmaus.android.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, override val message: String) : Exception(message)

class MausApiClient {

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    // Dedicated SSE client: readTimeout = 0 so idle stream waits cleanly without polling
    private val sseClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .pingInterval(45, TimeUnit.SECONDS)
        .build()

    suspend fun health(baseUrl: String): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/health")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                resp.isSuccessful
            }
        }
    }

    suspend fun pair(baseUrl: String, credential: String, deviceName: String): Result<PairResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = buildJsonObject {
                    put("credential", credential)
                    put("deviceName", deviceName)
                    put("pairRequestId", UUID.randomUUID().toString())
                }.toString()
                val req = Request.Builder()
                    .url("${baseUrl.trimEnd('/')}/api/pair")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val msg = extractErrorMessage(body) ?: "配对失败 (${resp.code})"
                        throw ApiException(resp.code, msg)
                    }
                    MausJson.decodeFromString<PairResponse>(body)
                }
            }
        }

    suspend fun fetchBots(conn: ServerConnection): Result<BotsResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val req = authedBuilder(conn, "/api/bots?messages=50").get().build()
            executeJson(req)
        }
    }

    suspend fun fetchMessages(
        conn: ServerConnection,
        threadId: String,
        limit: Int = 50,
        before: String? = null
    ): Result<ThreadMessagesResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val enc = encodeSegment(threadId)
            val query = buildString {
                append("?limit=$limit")
                if (!before.isNullOrBlank()) append("&before=${encodeSegment(before)}")
            }
            val req = authedBuilder(conn, "/api/threads/$enc/messages$query").get().build()
            executeJson(req)
        }
    }

    suspend fun sendMessage(
        conn: ServerConnection,
        botId: String,
        threadId: String,
        text: String,
        sendId: String,
        attachments: List<WireAttachment> = emptyList()
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("threadId", threadId)
                put("text", text)
                put("sendId", sendId)
                put("clientId", sendId)
                if (attachments.isNotEmpty()) {
                    put("attachments", MausJson.parseToJsonElement(MausJson.encodeToString(attachments)))
                }
            }.toString()
            val req = authedBuilder(conn, "/api/bots/${encodeSegment(botId)}/messages")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            executeUnit(req)
        }
    }

    suspend fun respondCard(
        conn: ServerConnection,
        threadId: String,
        requestId: String,
        behavior: String,
        message: String? = null
    ): Result<JsonObject> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("requestId", requestId)
                put("behavior", behavior)
                if (message != null) put("message", message)
            }.toString()
            val req = authedBuilder(conn, "/api/threads/${encodeSegment(threadId)}/respond")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw ApiException(resp.code, extractErrorMessage(body) ?: "提交失败 (${resp.code})")
                }
                if (body.isBlank()) buildJsonObject {} else MausJson.parseToJsonElement(body).jsonObject
            }
        }
    }

    suspend fun alwaysAllow(
        conn: ServerConnection,
        botId: String,
        threadId: String,
        requestId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("threadId", threadId)
                put("requestId", requestId)
            }.toString()
            val req = authedBuilder(conn, "/api/bots/${encodeSegment(botId)}/always-allow")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            executeUnit(req)
        }
    }

    suspend fun interrupt(conn: ServerConnection, botId: String, threadId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = buildJsonObject { put("threadId", threadId) }.toString()
                val req = authedBuilder(conn, "/api/bots/${encodeSegment(botId)}/interrupt")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
                executeUnit(req)
            }
        }

    suspend fun markRead(conn: ServerConnection, botId: String, threadId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = buildJsonObject { put("threadId", threadId) }.toString()
                val req = authedBuilder(conn, "/api/bots/${encodeSegment(botId)}/read")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
                executeUnit(req)
            }
        }

    suspend fun reactToMessage(
        conn: ServerConnection,
        threadId: String,
        messageId: String,
        emoji: String
    ): Result<WireMessage?> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject { put("emoji", emoji) }.toString()
            val tEnc = encodeSegment(threadId)
            val mEnc = encodeSegment(messageId)
            val req = authedBuilder(conn, "/api/threads/$tEnc/messages/$mEnc/reactions")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw ApiException(resp.code, extractErrorMessage(body) ?: "发送表情失败 (${resp.code})")
                }
                if (body.isBlank()) return@runCatching null
                runCatching {
                    val obj = MausJson.parseToJsonElement(body).jsonObject
                    val msgEl = obj["message"]
                    if (msgEl != null) MausJson.decodeFromJsonElement(WireMessage.serializer(), msgEl)
                    else null
                }.getOrNull()
            }
        }
    }

    suspend fun patchBot(conn: ServerConnection, botId: String, patch: JsonObject): Result<WireBot?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = authedBuilder(conn, "/api/bots/${encodeSegment(botId)}")
                    .patch(patch.toString().toRequestBody(jsonMedia))
                    .build()
                executePatchBot(req)
            }
        }

    suspend fun patchBotProfile(conn: ServerConnection, botId: String, patch: JsonObject): Result<WireBot?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = authedBuilder(conn, "/api/bots/${encodeSegment(botId)}/profile")
                    .patch(patch.toString().toRequestBody(jsonMedia))
                    .build()
                executePatchBot(req)
            }
        }

    private fun executePatchBot(req: Request): WireBot? {
        httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw ApiException(resp.code, extractErrorMessage(body) ?: "保存设置失败 (${resp.code})")
            }
            if (body.isBlank()) return null
            return runCatching {
                val obj = MausJson.parseToJsonElement(body).jsonObject
                val botEl = obj["bot"]
                if (botEl != null) MausJson.decodeFromJsonElement(WireBot.serializer(), botEl)
                else null
            }.getOrNull()
        }
    }

    suspend fun fetchModels(conn: ServerConnection): Result<List<ModelOption>> =
        withContext(Dispatchers.IO) {
            val collected = mutableListOf<ModelOption>()
            var lastErr: Throwable? = null
            var anySucceeded = false

            fun fetchAndCollect(path: String) {
                runCatching {
                    val req = authedBuilder(conn, path).get().build()
                    httpClient.newCall(req).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            throw ApiException(resp.code, extractErrorMessage(body) ?: "读取模型列表失败 (${resp.code})")
                        }
                        anySucceeded = true
                        collected.addAll(parseModelOptions(body))
                    }
                }.onFailure { err ->
                    Log.d(TAG, "fetchModels($path) skipped: ${err.message}")
                    lastErr = err
                }
            }

            fetchAndCollect("/api/instances")
            fetchAndCollect("/api/models")
            if (collected.isEmpty()) {
                fetchAndCollect("/api/config")
            }

            val deduped = deduplicateModels(collected)
            if (anySucceeded || deduped.isNotEmpty()) {
                Result.success(deduped)
            } else {
                Result.failure(lastErr ?: IllegalStateException("读取模型列表失败"))
            }
        }

    suspend fun setModel(
        conn: ServerConnection,
        botId: String,
        threadId: String,
        selection: ModelOption
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("threadId", threadId)
                put("modelSelection", buildJsonObject {
                    put("instanceId", selection.instanceId)
                    put("model", selection.model)
                    if (selection.label.isNotBlank()) put("label", selection.label)
                    if (selection.provider.isNotBlank()) put("provider", selection.provider)
                })
            }.toString()
            val patchReq = authedBuilder(conn, "/api/bots/${encodeSegment(botId)}/model")
                .patch(payload.toRequestBody(jsonMedia))
                .build()
            httpClient.newCall(patchReq).execute().use { resp ->
                if (resp.isSuccessful) return@runCatching
                if (resp.code == 404 || resp.code == 405) {
                    val postReq = authedBuilder(conn, "/api/bots/${encodeSegment(botId)}/model")
                        .post(payload.toRequestBody(jsonMedia))
                        .build()
                    executeUnit(postReq)
                    return@runCatching
                }
                val body = resp.body?.string().orEmpty()
                throw ApiException(resp.code, extractErrorMessage(body) ?: "切换模型失败")
            }
        }
    }

    suspend fun uploadImage(
        conn: ServerConnection,
        mime: String,
        bytes: ByteArray,
        fileName: String
    ): Result<WireAttachment> = withContext(Dispatchers.IO) {
        runCatching {
            val uploadId = UUID.randomUUID().toString()
            val req = authedBuilder(conn, "/api/attachments?uploadId=$uploadId")
                .post(bytes.toRequestBody(mime.toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw ApiException(resp.code, extractErrorMessage(body) ?: "上传图片失败")
                }
                val obj = MausJson.parseToJsonElement(body).jsonObject
                val path = obj["path"]?.jsonPrimitive?.content ?: ""
                WireAttachment(
                    kind = "image",
                    path = path,
                    mime = obj["mime"]?.jsonPrimitive?.content ?: mime,
                    name = obj["name"]?.jsonPrimitive?.content ?: fileName
                )
            }
        }
    }

    suspend fun uploadFile(
        conn: ServerConnection,
        mime: String,
        bytes: ByteArray,
        fileName: String
    ): Result<WireAttachment> = withContext(Dispatchers.IO) {
        runCatching {
            val uploadId = UUID.randomUUID().toString()
            val encName = encodeSegment(fileName)
            val req = authedBuilder(conn, "/api/files?name=$encName&uploadId=$uploadId")
                .post(bytes.toRequestBody(mime.toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw ApiException(resp.code, extractErrorMessage(body) ?: "上传文件失败 (${resp.code})")
                }
                val obj = MausJson.parseToJsonElement(body).jsonObject
                val path = obj["path"]?.jsonPrimitive?.content ?: ""
                WireAttachment(
                    kind = "file",
                    path = path,
                    mime = obj["mime"]?.jsonPrimitive?.content ?: mime,
                    name = obj["name"]?.jsonPrimitive?.content ?: fileName
                )
            }
        }
    }

    suspend fun fetchConfigTtsVoice(conn: ServerConnection): Result<Pair<Boolean, String?>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = authedBuilder(conn, "/api/config").get().build()
                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw ApiException(resp.code, extractErrorMessage(body) ?: "读取配置失败")
                    }
                    val root = MausJson.parseToJsonElement(body).jsonObject
                    val tts = root["tts"] as? JsonObject
                    val configured = tts?.get("configured")?.jsonPrimitive?.content == "true" ||
                        tts?.get("apiKeyConfigured")?.jsonPrimitive?.content == "true"
                    val voice = tts?.get("voice")?.jsonPrimitive?.content
                    configured to voice
                }
            }
        }

    suspend fun fetchVoices(conn: ServerConnection): Result<List<VoiceOption>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = authedBuilder(conn, "/api/tts/voices").get().build()
                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw ApiException(resp.code, extractErrorMessage(body) ?: "读取语音列表失败")
                    }
                    val root = MausJson.parseToJsonElement(body)
                    val arr = when (root) {
                        is JsonArray -> root
                        is JsonObject -> root["voices"] as? JsonArray
                        else -> null
                    }
                    arr?.mapNotNull { el ->
                        val o = el as? JsonObject ?: return@mapNotNull null
                        val id = o["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
                        val label = o["label"]?.jsonPrimitive?.content
                            ?: o["name"]?.jsonPrimitive?.content
                            ?: id
                        val desc = o["description"]?.jsonPrimitive?.content
                        VoiceOption(id, label, desc)
                    }.orEmpty()
                }
            }
        }

    suspend fun synthesizeSpeech(
        conn: ServerConnection,
        text: String,
        voiceId: String
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("text", text)
                put("voiceId", voiceId)
            }.toString()
            val req = authedBuilder(conn, "/api/tts/speak")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    throw ApiException(resp.code, extractErrorMessage(body) ?: "语音合成失败 (${resp.code})")
                }
                resp.body?.bytes() ?: ByteArray(0)
            }
        }
    }

    fun buildAttachmentUrl(conn: ServerConnection, path: String): String {
        val base = conn.baseUrl.trimEnd('/')
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        if (path.startsWith("/api/")) return "$base$path"
        val fileName = path.replace('\\', '/').substringAfterLast('/')
        return "$base/api/attachments/${encodeSegment(fileName)}"
    }

    fun openEventStream(
        conn: ServerConnection,
        lastEventId: String?,
        onOpen: () -> Unit,
        onEvent: (id: String?, data: String) -> Unit,
        onClosedOrFailure: (Throwable?) -> Unit
    ): EventSource {
        val builder = authedBuilder(conn, "/api/events?screens=off")
            .header("Accept", "text/event-stream")
            .get()
        if (!lastEventId.isNullOrBlank()) {
            builder.header("Last-Event-ID", lastEventId)
        }
        val factory = EventSources.createFactory(sseClient)
        return factory.newEventSource(builder.build(), object : EventSourceListener() {
            override fun onOpen(eventSource: EventSource, response: Response) {
                onOpen()
            }

            override fun onEvent(
                eventSource: EventSource,
                id: String?,
                type: String?,
                data: String
            ) {
                onEvent(id, data)
            }

            override fun onClosed(eventSource: EventSource) {
                onClosedOrFailure(null)
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                val err = t ?: ApiException(response?.code ?: 0, "SSE 连接中断 (${response?.code ?: 0})")
                Log.w(TAG, "SSE failure: ${err.message}")
                onClosedOrFailure(err)
            }
        })
    }

    private fun authedBuilder(conn: ServerConnection, path: String): Request.Builder {
        return Request.Builder()
            .url("${conn.baseUrl.trimEnd('/')}$path")
            .header("Authorization", "Bearer ${conn.token}")
    }

    private inline fun <reified T> executeJson(req: Request): T {
        httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw ApiException(resp.code, extractErrorMessage(body) ?: "请求失败 (${resp.code})")
            }
            return MausJson.decodeFromString(body)
        }
    }

    private fun executeUnit(req: Request) {
        httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw ApiException(resp.code, extractErrorMessage(body) ?: "操作失败 (${resp.code})")
            }
        }
    }

    private fun extractErrorMessage(body: String): String? {
        if (body.isBlank()) return null
        return runCatching {
            val obj = MausJson.parseToJsonElement(body).jsonObject
            val err = obj["error"]
            when (err) {
                is JsonPrimitive -> err.content
                is JsonObject -> err["message"]?.jsonPrimitive?.content
                else -> obj["message"]?.jsonPrimitive?.content
            }
        }.getOrNull()
    }

    private fun encodeSegment(segment: String): String =
        URLEncoder.encode(segment, StandardCharsets.UTF_8.name()).replace("+", "%20")

    companion object {
        private const val TAG = "MausApiClient"

        private fun JsonObject.firstStr(vararg keys: String): String {
            for (k in keys) {
                val prim = this[k] as? JsonPrimitive ?: continue
                val text = prim.content
                if (text.isNotBlank() && !text.equals("null", ignoreCase = true)) {
                    return text
                }
            }
            return ""
        }

        private fun deduplicateModels(list: List<ModelOption>): List<ModelOption> {
            val seen = HashSet<String>()
            val out = mutableListOf<ModelOption>()
            for (item in list) {
                if (item.model.isBlank()) continue
                val key = "${item.instanceId.lowercase()}::${item.model.lowercase()}"
                if (seen.add(key)) {
                    out.add(item)
                }
            }
            return out
        }

        internal fun parseModelOptions(body: String): List<ModelOption> {
            if (body.isBlank()) return emptyList()
            val result = mutableListOf<ModelOption>()

            fun addModelElement(el: JsonElement, defaultInstId: String, defaultProvider: String) {
                when (el) {
                    is JsonPrimitive -> {
                        val modelId = el.content
                        if (modelId.isNotBlank() && !modelId.equals("null", ignoreCase = true)) {
                            result.add(ModelOption(defaultInstId, modelId, modelId, defaultProvider))
                        }
                    }
                    is JsonObject -> {
                        val modelId = el.firstStr("model", "id", "value", "slug")
                        if (modelId.isNotBlank()) {
                            val instId = el.firstStr("instanceId", "instance").ifBlank { defaultInstId }
                            val label = el.firstStr("label", "displayName", "name", "title").ifBlank { modelId }
                            val provider = el.firstStr("provider", "driver", "engine").ifBlank { defaultProvider }
                            result.add(ModelOption(instId, modelId, label, provider))
                        }
                    }
                    else -> Unit
                }
            }

            fun extractContainer(containerEl: JsonElement?, defaultInstId: String, defaultProvider: String) {
                when (containerEl) {
                    is JsonArray -> containerEl.forEach { addModelElement(it, defaultInstId, defaultProvider) }
                    is JsonObject -> {
                        containerEl.forEach { (key, valEl) ->
                            when (valEl) {
                                is JsonObject -> {
                                    val beforeCount = result.size
                                    addModelElement(valEl, defaultInstId, defaultProvider)
                                    if (result.size == beforeCount && key.isNotBlank()) {
                                        val label = valEl.firstStr("label", "displayName", "name").ifBlank { key }
                                        result.add(ModelOption(defaultInstId, key, label, defaultProvider))
                                    }
                                }
                                is JsonPrimitive -> addModelElement(valEl, defaultInstId, defaultProvider)
                                else -> Unit
                            }
                        }
                    }
                    else -> Unit
                }
            }

            fun extractInstanceObject(instKey: String?, inst: JsonObject) {
                val instId = inst.firstStr("id", "instanceId", "key", "name").ifBlank { instKey.orEmpty() }
                val provider = inst.firstStr("provider", "driver", "engine", "type", "label", "name")
                val beforeCount = result.size
                val listKeys = listOf("availableModels", "models", "catalog", "supportedModels", "modelOptions", "options")
                for (lk in listKeys) {
                    val field = inst[lk]
                    if (field != null) {
                        extractContainer(field, instId, provider)
                    }
                }
                if (result.size == beforeCount) {
                    val singleModel = inst.firstStr("model", "defaultModel", "activeModel")
                    if (singleModel.isNotBlank()) {
                        result.add(ModelOption(instId, singleModel, singleModel, provider))
                    }
                }
            }

            runCatching {
                val root = MausJson.parseToJsonElement(body)
                when (root) {
                    is JsonArray -> {
                        root.forEach { el ->
                            val obj = el as? JsonObject
                            if (obj != null && (
                                obj.containsKey("availableModels") ||
                                    obj.containsKey("models") ||
                                    obj.containsKey("catalog") ||
                                    obj.containsKey("supportedModels") ||
                                    obj.containsKey("driver") ||
                                    obj.containsKey("engine")
                                )
                            ) {
                                extractInstanceObject(null, obj)
                            } else {
                                addModelElement(el, "", "")
                            }
                        }
                    }
                    is JsonObject -> {
                        val instanceGroupKeys = listOf("instances", "providers", "engines", "drivers", "harnesses")
                        for (gk in instanceGroupKeys) {
                            when (val gEl = root[gk]) {
                                is JsonArray -> gEl.forEach { item ->
                                    (item as? JsonObject)?.let { extractInstanceObject(null, it) }
                                }
                                is JsonObject -> gEl.forEach { (k, v) ->
                                    (v as? JsonObject)?.let { extractInstanceObject(k, it) }
                                }
                                else -> Unit
                            }
                        }
                        val flatKeys = listOf("models", "availableModels", "catalog", "options", "items", "data")
                        for (fk in flatKeys) {
                            root[fk]?.let { extractContainer(it, "", "") }
                        }
                    }
                    else -> Unit
                }
            }
            return deduplicateModels(result)
        }
    }
}
