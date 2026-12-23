package com.grokmaus.android.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Base64

data class ParsedPairingInvite(
    val candidateUrls: List<String>,
    val credential: String,
    val serverLabel: String,
    val hasRelayOnlyDescriptor: Boolean = false,
    val rawInput: String = ""
)

@Serializable
private data class EndpointJsonItem(
    val url: String? = null,
    val kind: String? = null,
    val priority: Int? = null
)

object PairingParser {

    fun parse(input: String, fallbackAddress: String = ""): Result<ParsedPairingInvite> {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("请输入配对链接或配对码"))
        }

        return runCatching {
            if (trimmed.startsWith("testmausbot://", ignoreCase = true) || trimmed.startsWith("openmausbot://", ignoreCase = true)) {
                parseAppLink(trimmed, fallbackAddress)
            } else if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) {
                parseWebLink(trimmed)
            } else {
                // Treat as manual 6-digit code or pair token paired with fallbackAddress
                val normalizedUrl = normalizeBaseUrl(fallbackAddress)
                    ?: throw IllegalArgumentException("手动输入配对码时，请同时填写电脑端地址（如 192.168.1.10:8810）")
                ParsedPairingInvite(
                    candidateUrls = listOf(normalizedUrl),
                    credential = trimmed,
                    serverLabel = URI(normalizedUrl).host ?: "我的电脑",
                    rawInput = trimmed
                )
            }
        }
    }

    private fun parseAppLink(raw: String, fallbackAddress: String): ParsedPairingInvite {
        val uri = URI(raw)
        if (!uri.host.equals("pair", ignoreCase = true)) {
            throw IllegalArgumentException("无效的 OpenMausBot 配对链接")
        }
        val query = parseQueryParams(uri.rawQuery.orEmpty())
        val credential = query["token"]?.takeIf { it.isNotBlank() }
            ?: query["code"]?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("配对链接缺少 token 或配对码")

        val label = query["name"]?.takeIf { it.isNotBlank() } ?: "MausBot 电脑端"
        val port = query["port"]?.toIntOrNull()?.takeIf { it in 1..65535 } ?: 8810

        val urls = linkedSetOf<String>()
        // 1. Structured endpoints (base64url JSON or comma-separated)
        query["endpoints"]?.let { rawEndpoints ->
            parseEndpointsField(rawEndpoints, port).forEach { urls.add(it) }
        }

        // 2. Primary address + port
        val primaryAddress = query["address"]?.takeIf { it.isNotBlank() } ?: fallbackAddress
        if (primaryAddress.isNotBlank()) {
            normalizeBaseUrl(primaryAddress, port)?.let { urls.add(it) }
        }

        // 3. Fallback hosts list
        query["hosts"]?.split(",")?.forEach { hostItem ->
            val clean = hostItem.trim()
            if (clean.isNotEmpty()) {
                normalizeBaseUrl(clean, port)?.let { urls.add(it) }
            }
        }

        val e2eRaw = query["e2e"]
        val hasRelayDescriptor = !e2eRaw.isNullOrBlank() && hasRelayNodes(e2eRaw)

        if (urls.isEmpty()) {
            val message = if (hasRelayDescriptor) {
                "该链接仅包含端到端 Relay 通道，请先在电脑端开启局域网或 Tailscale 访问，或在手动连接填入电脑 IP:8810"
            } else {
                "配对链接中未包含可访问的电脑地址，请补充电脑局域网 IP"
            }
            throw IllegalArgumentException(message)
        }

        return ParsedPairingInvite(
            candidateUrls = urls.toList(),
            credential = credential,
            serverLabel = label,
            hasRelayOnlyDescriptor = hasRelayDescriptor && urls.isEmpty(),
            rawInput = raw
        )
    }

    private fun parseWebLink(raw: String): ParsedPairingInvite {
        val uri = URI(raw)
        val baseUrl = buildString {
            append(uri.scheme.lowercase())
            append("://")
            append(uri.host)
            if (uri.port != -1) {
                append(":")
                append(uri.port)
            }
        }
        val fragmentParams = parseQueryParams(uri.rawFragment.orEmpty())
        val queryParams = parseQueryParams(uri.rawQuery.orEmpty())
        val credential = fragmentParams["code"]?.takeIf { it.isNotBlank() }
            ?: fragmentParams["token"]?.takeIf { it.isNotBlank() }
            ?: queryParams["code"]?.takeIf { it.isNotBlank() }
            ?: queryParams["token"]?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("网页配对链接中未找到 code 或 token")

        return ParsedPairingInvite(
            candidateUrls = listOf(baseUrl),
            credential = credential,
            serverLabel = uri.host ?: "MausBot 服务器",
            rawInput = raw
        )
    }

    private fun parseEndpointsField(raw: String, defaultPort: Int): List<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()

        val result = mutableListOf<String>()
        // Try base64url JSON first
        val decodedJson = decodeBase64UrlSafe(trimmed)
        if (decodedJson != null && decodedJson.trimStart().startsWith("[")) {
            runCatching {
                val element = MausJson.parseToJsonElement(decodedJson)
                if (element is JsonArray) {
                    val items = element.mapNotNull { item ->
                        when (item) {
                            is JsonPrimitive -> EndpointJsonItem(url = item.content, priority = 100)
                            is JsonObject -> EndpointJsonItem(
                                url = item["url"]?.jsonPrimitive?.content,
                                kind = item["kind"]?.jsonPrimitive?.content,
                                priority = item["priority"]?.jsonPrimitive?.content?.toIntOrNull()
                            )
                            else -> null
                        }
                    }.sortedBy { it.priority ?: 100 }
                    items.forEach { ep ->
                        ep.url?.let { u -> normalizeBaseUrl(u, defaultPort)?.let(result::add) }
                    }
                }
            }
            if (result.isNotEmpty()) return result
        }

        // Fallback: comma-separated host:port or URLs
        trimmed.split(",").forEach { part ->
            normalizeBaseUrl(part.trim(), defaultPort)?.let(result::add)
        }
        return result
    }

    private fun hasRelayNodes(e2eParam: String): Boolean {
        val json = decodeBase64UrlSafe(e2eParam) ?: return false
        return runCatching {
            val obj = MausJson.parseToJsonElement(json).jsonObject
            obj["r"] != null
        }.getOrDefault(false)
    }

    private fun decodeBase64UrlSafe(value: String): String? {
        return runCatching {
            val normalized = value.replace('-', '+').replace('_', '/')
            val padded = when (normalized.length % 4) {
                2 -> "$normalized=="
                3 -> "$normalized="
                else -> normalized
            }
            val bytes = Base64.getDecoder().decode(padded)
            String(bytes, StandardCharsets.UTF_8)
        }.getOrNull()
    }

    fun normalizeBaseUrl(input: String, defaultPort: Int = 8810): String? {
        val trimmed = input.trim().trimEnd('/')
        if (trimmed.isEmpty()) return null
        val withScheme = if (trimmed.contains("://")) trimmed else "http://$trimmed"
        return runCatching {
            val uri = URI(withScheme)
            val scheme = uri.scheme?.lowercase() ?: return null
            if (scheme != "http" && scheme != "https") return null
            val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
            val port = if (uri.port != -1) {
                uri.port
            } else if (scheme == "http" && !trimmed.contains("://")) {
                defaultPort
            } else {
                -1
            }
            if (port != -1) "$scheme://$host:$port" else "$scheme://$host"
        }.getOrNull()
    }

    private fun parseQueryParams(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        rawQuery.split("&").forEach { pair ->
            if (pair.isBlank()) return@forEach
            val idx = pair.indexOf('=')
            val key = if (idx >= 0) pair.substring(0, idx) else pair
            val value = if (idx >= 0) pair.substring(idx + 1) else ""
            val decodedKey = URLDecoder.decode(key, StandardCharsets.UTF_8.name())
            val decodedValue = URLDecoder.decode(value, StandardCharsets.UTF_8.name())
            map[decodedKey] = decodedValue
        }
        return map
    }
}
