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
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.io.File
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

    // Dedicated client for large image/video/file uploads (up to 100MB)
    private val uploadClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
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

    suspend fun fetchBots(
        conn: ServerConnection,
        messages: Int = 25,
        tail: Int = 12
    ): Result<BotsResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val req = authedBuilder(conn, "/api/bots?messages=$messages&tail=$tail").get().build()
            executeJson(req)
        }
    }

    suspend fun fetchMessages(
        conn: ServerConnection,
        threadId: String,
        limit: Int = 50,
        before: String? = null,
        around: String? = null
    ): Result<ThreadMessagesResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val enc = encodeSegment(threadId)
            val query = buildString {
                append("?limit=$limit")
                if (!before.isNullOrBlank()) append("&before=${encodeSegment(before)}")
                else if (!around.isNullOrBlank()) append("&around=${encodeSegment(around)}")
            }
            val req = authedBuilder(conn, "/api/threads/$enc/messages$query").get().build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw ApiException(resp.code, extractErrorMessage(body) ?: "请求失败 (${resp.code})")
                }
                parseThreadMessagesResponse(body)
            }
        }
    }

    suspend fun createBotTask(
        conn: ServerConnection,
        botId: String,
        title: String? = null
    ): Result<WireBot?> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("select", true)
            }.toString()
            val req = authedBuilder(conn, "/api/bots/${encodeSegment(botId)}/tasks")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            var updatedBot: WireBot? = null
            var createdThreadId: String? = null
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw ApiException(resp.code, extractErrorMessage(body) ?: "新建会话失败 (${resp.code})")
                }
                if (body.isNotBlank()) {
                    val obj = runCatching { MausJson.parseToJsonElement(body).jsonObject }.getOrNull()
                    obj?.get("bot")?.let { botEl ->
                        updatedBot = runCatching { MausJson.decodeFromJsonElement(WireBot.serializer(), botEl) }.getOrNull()
                    }
                    createdThreadId = (obj?.get("task") as? JsonObject)?.get("threadId")?.jsonPrimitive?.content
                        ?: updatedBot?.threadId
                }
            }
            val cleanTitle = title?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanTitle != null && !createdThreadId.isNullOrBlank()) {
                val renamePayload = buildJsonObject { put("title", cleanTitle) }.toString()
                val renameReq = authedBuilder(conn, "/api/bots/${encodeSegment(botId)}/tasks/${encodeSegment(createdThreadId!!)}")
                    .patch(renamePayload.toRequestBody(jsonMedia))
                    .build()
                runCatching {
                    httpClient.newCall(renameReq).execute().use { r ->
                        val b = r.body?.string().orEmpty()
                        if (r.isSuccessful && b.isNotBlank()) {
                            val o = MausJson.parseToJsonElement(b).jsonObject
                            o["bot"]?.let { updatedBot = MausJson.decodeFromJsonElement(WireBot.serializer(), it) }
                        }
                    }
                }
            }
            updatedBot
        }
    }

    suspend fun selectBotTask(
        conn: ServerConnection,
        botId: String,
        threadId: String
    ): Result<WireBot?> = withContext(Dispatchers.IO) {
        runCatching {
            val req = authedBuilder(conn, "/api/bots/${encodeSegment(botId)}/tasks/${encodeSegment(threadId)}")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            executePatchBot(req)
        }
    }

    suspend fun sendGroupMessage(
        conn: ServerConnection,
        groupId: String,
        threadId: String,
        text: String,
        sendId: String,
        attachments: List<WireAttachment> = emptyList()
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val composedText = composeMessageWithAttachments(text, attachments)
            val payload = buildJsonObject {
                put("threadId", threadId)
                put("text", composedText)
                put("sendId", sendId)
            }.toString()
            val req = authedBuilder(conn, "/api/groups/${encodeSegment(groupId)}/messages")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            executeUnit(req)
        }
    }

    suspend fun searchMessages(
        conn: ServerConnection,
        query: String,
        limit: Int = 40,
        threadId: String? = null
    ): Result<List<SearchHit>> = withContext(Dispatchers.IO) {
        runCatching {
            val qEnc = encodeSegment(query)
            val path = buildString {
                append("/api/search?q=$qEnc&limit=$limit")
                if (!threadId.isNullOrBlank()) append("&threadId=${encodeSegment(threadId)}")
            }
            val req = authedBuilder(conn, path).get().build()
            val resp: SearchResponse = executeJson(req)
            resp.hits.orEmpty()
        }
    }

    suspend fun fetchRoutines(conn: ServerConnection): Result<RoutinesResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val req = authedBuilder(conn, "/api/routines").get().build()
            executeJson(req)
        }
    }

    suspend fun createRoutine(conn: ServerConnection, payload: JsonObject): Result<WireRoutine?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = authedBuilder(conn, "/api/routines")
                    .post(payload.toString().toRequestBody(jsonMedia))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw ApiException(resp.code, extractErrorMessage(body) ?: "创建定时任务失败 (${resp.code})")
                    }
                    runCatching {
                        val obj = MausJson.parseToJsonElement(body).jsonObject
                        obj["routine"]?.let { MausJson.decodeFromJsonElement(WireRoutine.serializer(), it) }
                    }.getOrNull()
                }
            }
        }

    suspend fun patchRoutine(conn: ServerConnection, routineId: String, payload: JsonObject): Result<WireRoutine?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = authedBuilder(conn, "/api/routines/${encodeSegment(routineId)}")
                    .patch(payload.toString().toRequestBody(jsonMedia))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw ApiException(resp.code, extractErrorMessage(body) ?: "更新定时任务失败 (${resp.code})")
                    }
                    runCatching {
                        val obj = MausJson.parseToJsonElement(body).jsonObject
                        obj["routine"]?.let { MausJson.decodeFromJsonElement(WireRoutine.serializer(), it) }
                    }.getOrNull()
                }
            }
        }

    suspend fun deleteRoutine(conn: ServerConnection, routineId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = authedBuilder(conn, "/api/routines/${encodeSegment(routineId)}")
                    .delete()
                    .build()
                executeUnit(req)
            }
        }

    suspend fun runRoutineNow(conn: ServerConnection, routineId: String): Result<WireRoutineRun?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = authedBuilder(conn, "/api/routines/${encodeSegment(routineId)}/run")
                    .post("{}".toRequestBody(jsonMedia))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw ApiException(resp.code, extractErrorMessage(body) ?: "运行定时任务失败 (${resp.code})")
                    }
                    runCatching {
                        val obj = MausJson.parseToJsonElement(body).jsonObject
                        obj["run"]?.let { MausJson.decodeFromJsonElement(WireRoutineRun.serializer(), it) }
                    }.getOrNull()
                }
            }
        }

    suspend fun cancelRoutineRun(conn: ServerConnection, runId: String): Result<WireRoutineRun?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = authedBuilder(conn, "/api/routine-runs/${encodeSegment(runId)}/cancel")
                    .post("{}".toRequestBody(jsonMedia))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw ApiException(resp.code, extractErrorMessage(body) ?: "停止运行失败 (${resp.code})")
                    }
                    runCatching {
                        val obj = MausJson.parseToJsonElement(body).jsonObject
                        obj["run"]?.let { MausJson.decodeFromJsonElement(WireRoutineRun.serializer(), it) }
                    }.getOrNull()
                }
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
            val composedText = composeMessageWithAttachments(text, attachments)
            val payload = buildJsonObject {
                put("threadId", threadId)
                put("text", composedText)
                put("sendId", sendId)
            }.toString()
            val req = authedBuilder(conn, "/api/bots/${encodeSegment(botId)}/messages")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            executeUnit(req)
        }
    }


    /**
     * 回传 widget 卡交互（对照官方协议 bot-messages.ts:241,318 与 MyMaus widget_card.dart:352-360）：
     * POST messages 携带 widgetAction {messageId, ref, values?, rev?}，values 只含 string/boolean。
     */
    suspend fun respondWidgetPress(
        conn: ServerConnection,
        botId: String,
        threadId: String,
        messageId: String,
        ref: String,
        values: JsonObject? = null,
        rev: Int = 0,
        isGroup: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildWidgetActionPayload(
                threadId = threadId,
                sendId = UUID.randomUUID().toString(),
                messageId = messageId,
                ref = ref,
                values = values,
                rev = rev
            )
            val path = widgetMessagesPath(botId, isGroup)
            val req = authedBuilder(conn, path)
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
            if (collected.isEmpty()) {
                fetchAndCollect("/api/models")
            }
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
    ): Result<WireBot?> = withContext(Dispatchers.IO) {
        runCatching {
            val modelSelectionObj = buildJsonObject {
                if (selection.instanceId.isNotBlank()) put("instanceId", selection.instanceId)
                put("model", selection.model)
            }
            // Primary route matching upstream OpenMausBot: PATCH /api/bots/:id/tasks/:threadId
            if (threadId.isNotBlank()) {
                val taskPayload = buildJsonObject {
                    put("modelSelection", modelSelectionObj)
                    put("updateBotDefault", true)
                }.toString()
                val taskReq = authedBuilder(conn, "/api/bots/${encodeSegment(botId)}/tasks/${encodeSegment(threadId)}")
                    .patch(taskPayload.toRequestBody(jsonMedia))
                    .build()
                var taskErr: ApiException? = null
                httpClient.newCall(taskReq).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.isSuccessful) {
                        val botEl = runCatching { MausJson.parseToJsonElement(body).jsonObject["bot"] }.getOrNull()
                        return@runCatching botEl?.let { runCatching { MausJson.decodeFromJsonElement(WireBot.serializer(), it) }.getOrNull() }
                    }
                    taskErr = ApiException(resp.code, extractErrorMessage(body) ?: "切换会话模型失败 (${resp.code})")
                    // Only fall back to bot patch when task route is inapplicable (404/405/400)
                    if (resp.code != 404 && resp.code != 405 && resp.code != 400) {
                        throw taskErr!!
                    }
                }
            }

            // Secondary route: PATCH /api/bots/:id
            val botPayload = buildJsonObject {
                put("modelSelection", modelSelectionObj)
            }.toString()
            val botReq = authedBuilder(conn, "/api/bots/${encodeSegment(botId)}")
                .patch(botPayload.toRequestBody(jsonMedia))
                .build()
            httpClient.newCall(botReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    val botEl = runCatching { MausJson.parseToJsonElement(body).jsonObject["bot"] }.getOrNull()
                    return@runCatching botEl?.let { runCatching { MausJson.decodeFromJsonElement(WireBot.serializer(), it) }.getOrNull() }
                }
                // Legacy fallback for custom forks
                if (resp.code == 404 || resp.code == 405) {
                    val legacyReq = authedBuilder(conn, "/api/bots/${encodeSegment(botId)}/model")
                        .patch(botPayload.toRequestBody(jsonMedia))
                        .build()
                    httpClient.newCall(legacyReq).execute().use { legacyResp ->
                        val legacyBody = legacyResp.body?.string().orEmpty()
                        if (legacyResp.isSuccessful) return@runCatching null
                        throw ApiException(legacyResp.code, extractErrorMessage(legacyBody) ?: "切换模型失败 (${legacyResp.code})")
                    }
                }
                throw ApiException(resp.code, extractErrorMessage(body) ?: "切换模型失败 (${resp.code})")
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
            uploadClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw ApiException(resp.code, extractErrorMessage(body) ?: "上传图片失败 (${resp.code})")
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
            uploadClient.newCall(req).execute().use { resp ->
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

    suspend fun uploadFileFromFile(
        conn: ServerConnection,
        mime: String,
        file: File,
        fileName: String
    ): Result<WireAttachment> = withContext(Dispatchers.IO) {
        runCatching {
            val uploadId = UUID.randomUUID().toString()
            val encName = encodeSegment(fileName)
            val safeMime = mime.ifBlank { "application/octet-stream" }
            val req = authedBuilder(conn, "/api/files?name=$encName&uploadId=$uploadId")
                .post(file.asRequestBody(safeMime.toMediaType()))
                .build()
            uploadClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw ApiException(resp.code, extractErrorMessage(body) ?: "上传文件失败 (${resp.code})")
                }
                val obj = MausJson.parseToJsonElement(body).jsonObject
                val path = obj["path"]?.jsonPrimitive?.content ?: ""
                WireAttachment(
                    kind = "file",
                    path = path,
                    mime = obj["mime"]?.jsonPrimitive?.content ?: safeMime,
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

    suspend fun fetchAttachmentImageBytes(
        conn: ServerConnection,
        attachmentPath: String,
        threadId: String? = null,
        messageId: String? = null
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val base = conn.baseUrl.trimEnd('/')
            var lastCode = 0
            var lastError = "加载失败"

            fun executeImageRequest(req: Request): ByteArray? {
                return try {
                    httpClient.newCall(req).execute().use { resp ->
                        lastCode = resp.code
                        val ctype = resp.header("Content-Type")?.lowercase().orEmpty()
                        val bytes = resp.body?.bytes()
                        if (resp.isSuccessful && bytes != null && bytes.isNotEmpty() &&
                            !ctype.startsWith("text/html") &&
                            !ctype.startsWith("application/json")
                        ) {
                            bytes
                        } else {
                            if (!resp.isSuccessful) {
                                lastError = "HTTP ${resp.code}"
                            }
                            null
                        }
                    }
                } catch (t: Throwable) {
                    if (lastCode == 0) lastError = t.message ?: "网络异常"
                    null
                }
            }

            // 1. Primary URL via buildAttachmentUrl
            val primaryUrl = if (attachmentPath.isNotBlank()) buildAttachmentUrl(conn, attachmentPath) else ""
            if (primaryUrl.isNotBlank()) {
                val isSameServer = primaryUrl.startsWith(base, ignoreCase = true)
                val req1 = Request.Builder()
                    .url(primaryUrl)
                    .apply {
                        if (isSameServer && conn.token.isNotBlank()) {
                            header("Authorization", "Bearer ${conn.token}")
                        }
                    }
                    .get()
                    .build()
                executeImageRequest(req1)?.let { return@runCatching it }
            }

            val canQueryThread = !threadId.isNullOrBlank() &&
                !messageId.isNullOrBlank() &&
                !messageId.startsWith("local_")

            // 2. Thread message workspace/file route (POST /api/threads/:t/messages/:m/file)
            if (canQueryThread && attachmentPath.isNotBlank()) {
                val payload = buildJsonObject { put("path", attachmentPath) }.toString()
                val req2 = authedBuilder(
                    conn,
                    "/api/threads/${encodeSegment(threadId!!)}/messages/${encodeSegment(messageId!!)}/file"
                )
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
                executeImageRequest(req2)?.let { return@runCatching it }
            }

            // 3. Thread message inline image route (GET /api/threads/:t/messages/:m/image)
            if (canQueryThread) {
                val req3 = authedBuilder(
                    conn,
                    "/api/threads/${encodeSegment(threadId!!)}/messages/${encodeSegment(messageId!!)}/image"
                )
                    .get()
                    .build()
                executeImageRequest(req3)?.let { return@runCatching it }
            }

            // 4. Query-token fallback for reverse proxies that strip Authorization headers
            if (primaryUrl.isNotBlank() &&
                primaryUrl.startsWith(base, ignoreCase = true) &&
                conn.token.isNotBlank() &&
                !primaryUrl.contains("token=", ignoreCase = true)
            ) {
                val sep = if (primaryUrl.contains('?')) '&' else '?'
                val tokenUrl = "${primaryUrl}${sep}token=${encodeSegment(conn.token)}"
                val req4 = Request.Builder().url(tokenUrl).get().build()
                executeImageRequest(req4)?.let { return@runCatching it }
            }

            throw ApiException(lastCode, if (lastCode > 0) "图片加载失败 ($lastCode)" else lastError)
        }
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

    companion object {
        private const val TAG = "MausApiClient"

        internal fun escapeXmlAttribute(value: String): String {
            return value
                .replace("&", "&amp;")
                .replace("\"", "&quot;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\t", "&#9;")
                .replace("\r", "&#13;")
                .replace("\n", "&#10;")
        }

        internal fun composeMessageWithAttachments(
            text: String,
            attachments: List<WireAttachment>
        ): String {
            val parts = mutableListOf<String>()
            val trimmed = text.trim()
            if (trimmed.isNotEmpty()) {
                parts.add(trimmed)
            }
            attachments.forEach { att ->
                val path = att.path?.takeIf { it.isNotBlank() } ?: return@forEach
                val safePath = escapeXmlAttribute(path)
                val fallbackName = path.replace('\\', '/').substringAfterLast('/').ifBlank {
                    if (att.kind == "image") "image" else "file"
                }
                val safeName = escapeXmlAttribute(att.name?.takeIf { it.isNotBlank() } ?: fallbackName)
                if (att.kind == "image") {
                    parts.add("<attached-image path=\"$safePath\" name=\"$safeName\" />")
                } else {
                    parts.add("<attached-file path=\"$safePath\" name=\"$safeName\" />")
                }
            }
            return parts.joinToString("\n\n")
        }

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

        private fun friendlyEngineLabel(raw: String): String {
            return when (raw.lowercase()) {
                "claudeagent", "claude" -> "Claude"
                "codex" -> "Codex"
                "gemini" -> "Gemini"
                "grok", "grokbuild" -> "Grok"
                "opencode" -> "OpenCode"
                "ollama" -> "Ollama"
                "openrouter" -> "OpenRouter"
                else -> raw
            }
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
            return out.sortedWith(
                compareByDescending<ModelOption> { it.available }
                    .thenBy { it.effectiveCategory().lowercase() }
                    .thenByDescending { it.isDefault }
            )
        }

        internal fun parseModelOptions(body: String): List<ModelOption> {
            if (body.isBlank()) return emptyList()
            val result = mutableListOf<ModelOption>()

            fun addModelElement(
                el: JsonElement,
                defaultInstId: String,
                defaultProvider: String,
                defaultGroupLabel: String = "",
                available: Boolean = true,
                defaultModelId: String = ""
            ) {
                when (el) {
                    is JsonPrimitive -> {
                        val modelId = el.content
                        if (modelId.isNotBlank() && !modelId.equals("null", ignoreCase = true)) {
                            val group = defaultGroupLabel.ifBlank { defaultProvider.ifBlank { friendlyEngineLabel(defaultInstId) } }
                            result.add(
                                ModelOption(
                                    instanceId = defaultInstId,
                                    model = modelId,
                                    label = modelId,
                                    provider = defaultProvider,
                                    groupLabel = group,
                                    available = available,
                                    isDefault = defaultModelId.isNotBlank() && modelId == defaultModelId
                                )
                            )
                        }
                    }
                    is JsonObject -> {
                        val modelId = el.firstStr("model", "id", "value", "slug")
                        if (modelId.isNotBlank()) {
                            val instId = el.firstStr("instanceId", "instance").ifBlank { defaultInstId }
                            val label = el.firstStr("label", "displayName", "name", "title").ifBlank { modelId }
                            val optionProvider = el.firstStr("provider", "driver", "engine")
                            val provider = optionProvider.ifBlank { defaultProvider }
                            val group = defaultGroupLabel.ifBlank {
                                optionProvider.ifBlank { defaultProvider.ifBlank { friendlyEngineLabel(instId) } }
                            }
                            result.add(
                                ModelOption(
                                    instanceId = instId,
                                    model = modelId,
                                    label = label,
                                    provider = provider,
                                    groupLabel = group,
                                    available = available,
                                    isDefault = defaultModelId.isNotBlank() && modelId == defaultModelId
                                )
                            )
                        }
                    }
                    else -> Unit
                }
            }

            fun extractContainer(
                containerEl: JsonElement?,
                defaultInstId: String,
                defaultProvider: String,
                defaultGroupLabel: String = "",
                available: Boolean = true,
                defaultModelId: String = ""
            ) {
                when (containerEl) {
                    is JsonArray -> containerEl.forEach {
                        addModelElement(it, defaultInstId, defaultProvider, defaultGroupLabel, available, defaultModelId)
                    }
                    is JsonObject -> {
                        // Upstream InstanceInfo.models shape: { default: string, options: [...] }
                        val nestedDefault = containerEl.firstStr("default").ifBlank { defaultModelId }
                        val nestedOptions = containerEl["options"]
                        if (nestedOptions != null) {
                            extractContainer(nestedOptions, defaultInstId, defaultProvider, defaultGroupLabel, available, nestedDefault)
                            return
                        }
                        containerEl.forEach { (key, valEl) ->
                            when (valEl) {
                                is JsonObject -> {
                                    val beforeCount = result.size
                                    addModelElement(valEl, defaultInstId, defaultProvider, defaultGroupLabel, available, nestedDefault)
                                    if (result.size == beforeCount && key.isNotBlank()) {
                                        val label = valEl.firstStr("label", "displayName", "name").ifBlank { key }
                                        val group = defaultGroupLabel.ifBlank { defaultProvider.ifBlank { friendlyEngineLabel(defaultInstId) } }
                                        result.add(
                                            ModelOption(
                                                instanceId = defaultInstId,
                                                model = key,
                                                label = label,
                                                provider = defaultProvider,
                                                groupLabel = group,
                                                available = available,
                                                isDefault = nestedDefault.isNotBlank() && key == nestedDefault
                                            )
                                        )
                                    }
                                }
                                is JsonPrimitive -> addModelElement(valEl, defaultInstId, defaultProvider, defaultGroupLabel, available, nestedDefault)
                                else -> Unit
                            }
                        }
                    }
                    else -> Unit
                }
            }

            fun extractInstanceObject(instKey: String?, inst: JsonObject) {
                val instId = inst.firstStr("instanceId", "id", "key", "name").ifBlank { instKey.orEmpty() }
                val displayName = inst.firstStr("displayName", "label", "name")
                val driver = inst.firstStr("provider", "driver", "driverKind", "engine", "type")
                val provider = driver.ifBlank { displayName }
                val groupLabel = displayName.ifBlank { friendlyEngineLabel(driver.ifBlank { instId }) }
                val snapshotObj = inst["snapshot"] as? JsonObject
                val stateStr = snapshotObj?.firstStr("state").orEmpty()
                val available = !stateStr.equals("unavailable", ignoreCase = true)

                val beforeCount = result.size
                val listKeys = listOf("availableModels", "models", "catalog", "supportedModels", "modelOptions", "options")
                for (lk in listKeys) {
                    val field = inst[lk]
                    if (field != null) {
                        extractContainer(field, instId, provider, groupLabel, available)
                    }
                }
                if (result.size == beforeCount) {
                    val singleModel = inst.firstStr("model", "defaultModel", "activeModel")
                    if (singleModel.isNotBlank()) {
                        result.add(
                            ModelOption(
                                instanceId = instId,
                                model = singleModel,
                                label = singleModel,
                                provider = provider,
                                groupLabel = groupLabel,
                                available = available,
                                isDefault = true
                            )
                        )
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
                                    obj.containsKey("driverKind") ||
                                    obj.containsKey("instanceId") ||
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

        internal fun parseThreadMessagesResponse(body: String): ThreadMessagesResponse {
            if (body.isBlank()) {
                return ThreadMessagesResponse(messages = emptyList(), hasMore = false)
            }
            val root = MausJson.parseToJsonElement(body)
            val messagesEl: JsonArray?
            val hasMore: Boolean?
            val activeLeafId: String?
            when (root) {
                is JsonObject -> {
                    messagesEl = root["messages"] as? JsonArray
                    hasMore = (root["hasMore"] as? JsonPrimitive)?.content?.let { raw ->
                        when {
                            raw.equals("true", ignoreCase = true) -> true
                            raw.equals("false", ignoreCase = true) -> false
                            else -> null
                        }
                    }
                    activeLeafId = (root["activeLeafId"] as? JsonPrimitive)?.content
                        ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                }
                is JsonArray -> {
                    messagesEl = root
                    hasMore = null
                    activeLeafId = null
                }
                else -> {
                    return ThreadMessagesResponse(messages = emptyList(), hasMore = false)
                }
            }

            val parsedMessages = mutableListOf<WireMessage>()
            messagesEl?.forEach { el ->
                val decoded = runCatching {
                    MausJson.decodeFromJsonElement(WireMessage.serializer(), el)
                }
                if (decoded.isSuccess) {
                    parsedMessages.add(decoded.getOrThrow())
                } else {
                    val errMsg = decoded.exceptionOrNull()?.message
                    runCatching {
                        Log.w(TAG, "Resilient fallback for malformed WireMessage: $errMsg")
                    }
                    val obj = el as? JsonObject ?: return@forEach
                    val fallbackId = obj.firstStr("id")
                    val fallbackText = obj.firstStr("text")
                    if (fallbackId.isBlank() && fallbackText.isBlank()) return@forEach
                    val fallbackAt = (obj["at"] as? JsonPrimitive)?.content?.toLongOrNull()
                    parsedMessages.add(
                        WireMessage(
                            id = fallbackId,
                            role = obj.firstStr("role").ifBlank { "bot" },
                            kind = obj.firstStr("kind").ifBlank { "text" },
                            text = fallbackText.takeIf { it.isNotBlank() },
                            at = fallbackAt,
                            turnId = obj.firstStr("turnId").takeIf { it.isNotBlank() },
                            sendId = obj.firstStr("sendId").takeIf { it.isNotBlank() },
                            clientId = obj.firstStr("clientId").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
            return ThreadMessagesResponse(
                messages = parsedMessages,
                hasMore = hasMore,
                activeLeafId = activeLeafId
            )
        }
    }
}


/** widgetAction 请求体（纯函数，单测断言形状用）：sendId 由调用方生成，values 为空时省略字段。 */
internal fun buildWidgetActionPayload(
    threadId: String,
    sendId: String,
    messageId: String,
    ref: String,
    values: JsonObject?,
    rev: Int
): String = buildJsonObject {
    put("threadId", threadId)
    put("sendId", sendId)
    put("widgetAction", buildJsonObject {
        put("messageId", messageId)
        put("ref", ref)
        if (values != null && values.isNotEmpty()) put("values", values)
        put("rev", rev)
    })
}.toString()

/** widget 回传的 POST 路径（纯函数，单测用）。 */
internal fun widgetMessagesPath(botId: String, isGroup: Boolean): String =
    if (isGroup) {
        "/api/groups/${encodeSegment(botId)}/messages"
    } else {
        "/api/bots/${encodeSegment(botId)}/messages"
    }


/** URL 段编码（顶层 internal：widgetMessagesPath 与类内方法共用）。 */
internal fun encodeSegment(segment: String): String =
    URLEncoder.encode(segment, StandardCharsets.UTF_8.name()).replace("+", "%20")
