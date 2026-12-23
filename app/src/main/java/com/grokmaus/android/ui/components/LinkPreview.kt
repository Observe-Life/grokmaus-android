package com.grokmaus.android.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grokmaus.android.ui.theme.MausDimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.Proxy
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 链接预览：客户端自行抓取（服务端不下发元数据，对照 MyMaus link_preview.dart）。
 *
 * SSRF 防护为 MyMaus `isPublicPreviewAddress`（link_preview.dart:55-90）的 Kotlin 复刻：
 * 只允许公网单播地址——DNS 解析后逐地址校验，排除回环/内网/链路本地/CGNAT/特殊网段，
 * IPv6 只放行全球单播（并排除 2001 特殊子段、6to4、Teredo）。任一解析结果不合规即放弃抓取。
 * 抓取失败静默降级为普通链接。
 */

private const val MAX_HTML_BYTES = 256 * 1024
private const val MAX_IMAGE_BYTES = 1024 * 1024
private const val MAX_REDIRECTS = 3

/** 公网单播校验（MyMaus link_preview.dart:55-90 的 Kotlin 复刻）。 */
internal fun isPublicPreviewAddress(address: InetAddress): Boolean {
    val bytes = address.address
    if (address is Inet6Address) {
        // IPv6 只放行全球单播 2000::/3；排除 2001::/32 内的特殊用途段、6to4 2002::/16、Teredo。
        val b0 = bytes[0].toInt() and 0xff
        val b1 = bytes[1].toInt() and 0xff
        val b2 = bytes[2].toInt() and 0xff
        val b3 = bytes[3].toInt() and 0xff
        if (b0 and 0xe0 != 0x20) return false
        if (b0 == 0x20 && b1 == 0x01) {
            val special = b2 <= 1 || (b2 == 0x0d && b3 == 0xb8)
            if (special) return false
        }
        if (b0 == 0x20 && b1 == 0x02) return false
        if (b0 == 0x3f && (b1 and 0xf0) == 0xf0) return false
        return true
    }
    val a = bytes[0].toInt() and 0xff
    val b = bytes[1].toInt() and 0xff
    val c = bytes[2].toInt() and 0xff
    return a != 0 &&
        a != 10 &&
        a != 127 &&
        a < 224 &&
        !(a == 100 && b >= 64 && b <= 127) &&
        !(a == 169 && b == 254) &&
        !(a == 172 && b >= 16 && b <= 31) &&
        !(a == 192 && ((b == 0 && (c == 0 || c == 2)) || b == 168 || (b == 88 && c == 99))) &&
        !(a == 198 && (b == 18 || b == 19 || (b == 51 && c == 100))) &&
        !(a == 203 && b == 0 && c == 113)
}

data class LinkPreviewData(
    val title: String,
    val image: android.graphics.Bitmap?
)

/**
 * 外链主机白名单（N1，widgetSafeLink 与 previewEligible 共用）：
 * https、无 userinfo（user@host 一并拦掉）、host 含点、非点分 IPv4 字面量、
 * 不以点结尾；无点主机（含 https://127.1 这类短写 IP 与 localhost）不放行。
 */
internal fun isSafeExternalHost(url: String): Boolean {
    if (!url.lowercase(Locale.ROOT).startsWith("https://")) return false
    if (url.length > 2048) return false
    val authority = url.substring("https://".length).substringBefore('/')
    if (authority.contains('@')) return false
    val host = authority.substringBefore(':')
    if (host.isBlank() || host.endsWith('.') || !host.contains('.')) return false
    if (host.matches(Regex("^\\d{1,3}(\\.\\d{1,3}){3}$"))) return false
    // 短写 IP（如 https://127.1）没有合法公网域名形态：host 全由数字和点组成时一并拦掉。
    if (host.none { it.isLetter() }) return false
    return true
}

/**
 * 预览资格校验（对照 MyMaus _previewUri）：主机规则见 isSafeExternalHost，另要求
 * 端口 443、非 image 时禁止 query（带 token 的签名链接不预览）。
 */
internal fun previewEligible(url: String, image: Boolean = false): Boolean {
    if (url.length > 2048) return false
    if (!isSafeExternalHost(url)) return false
    val authority = url.substring("https://".length).substringBefore('/')
    val pathAndQuery = url.substring("https://".length).removePrefix(authority)
    if (!image && pathAndQuery.substringBefore('#').contains('?')) return false
    // 对照 MyMaus _previewUri：显式端口必须 443（不带端口视为默认 443）。
    if (authority.contains(':') && authority.substringAfter(':') != "443") return false
    return true
}

internal object LinkPreviewFetcher {

    data class Result(val title: String, val imageBytes: ByteArray?)

    // 按字节计容量（≤8MB）：卡片只显示 ~138dp 高，全尺寸 Bitmap 缓 24 条会常驻 GB 级内存。
    private val previewCache = object : LruCache<String, LinkPreviewData>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: LinkPreviewData): Int =
            value.image?.byteCount ?: 1024
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        // 固定直连：系统代理会让代理代为解析目标主机，本地 Dns 白名单失效（SSRF 兜底被绕过）。
        .proxy(Proxy.NO_PROXY)
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .callTimeout(7, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .dns(object : Dns {
            // SSRF 防护核心：解析后只保留公网单播地址；无合格地址即抛错放弃。
            // OkHttp 的 Dns 不是 Kotlin fun interface，不能用 lambda SAM 转换，须显式 object。
            override fun lookup(hostname: String): List<InetAddress> {
                val all = InetAddress.getAllByName(hostname)
                val public = all.filter { isPublicPreviewAddress(it) }
                if (public.isEmpty()) throw java.net.UnknownHostException(hostname)
                return public
            }
        })
        .build()

    suspend fun fetch(url: String): LinkPreviewData? = withContext(Dispatchers.IO) {
        previewCache.get(url)?.let { return@withContext it }
        val data = runCatching { fetchInternal(url) }.getOrNull()
        if (data != null) {
            val bitmap = data.imageBytes?.let { bytes ->
                runCatching { decodeScaled(bytes) }.getOrNull()
            }
            val value = LinkPreviewData(title = data.title, image = bitmap)
            previewCache.put(url, value)
            return@withContext value
        }
        null
    }

    /**
     * 按显示尺寸降采样解码：目标 ≈600×300px（卡片 138dp 高的 ~2 倍余量）。
     * 6000×4000 的原图全尺寸解码约 96MB/张，inSampleSize 后降到 1MB 级；解码失败返回 null。
     */
    private fun decodeScaled(bytes: ByteArray): android.graphics.Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 600 && bounds.outHeight / (sample * 2) >= 300) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun fetchInternal(url: String): PageResult? {
        var current = url
        repeat(MAX_REDIRECTS + 1) { hop ->
            val resp = download(current, image = false) ?: return null
            if (resp.second is Payload.Redirect) {
                val location = (resp.second as Payload.Redirect).location
                if (location.isNullOrBlank()) return null
                val next = resolveRedirect(current, location)
                if (next == null || !previewEligible(next, image = false)) return null
                current = next
                return@repeat
            }
            val bytes = (resp.second as Payload.Body).bytes
            val title = extractTitle(bytes)
            val imageUrl = extractMetaImage(bytes)
            val imageBytes = if (imageUrl != null) {
                val absolute = resolveRedirect(current, imageUrl) ?: imageUrl.takeIf { previewEligible(it, image = true) }
                if (absolute != null && previewEligible(absolute, image = true)) {
                    val imgResp = download(absolute, image = true)
                    (imgResp?.second as? Payload.Body)?.bytes
                } else null
            } else null
            return PageResult(title, imageBytes)
        }
        return null
    }

    private sealed class Payload {
        // PageResult：一次抓取的解析产物

        class Redirect(val location: String?) : Payload()
        class Body(val bytes: ByteArray) : Payload()
    }

    /** 抓取一跳：只收 200 的 text/html（或图片），手动跟 ≤3 跳重定向且逐跳重新校验资格。 */
    private fun download(url: String, image: Boolean): Pair<String, Payload>? {
        if (!previewEligible(url, image = image)) return null
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (compatible; MausBotLinkPreview/1.0)")
            .build()
        return runCatching {
            client.newCall(request).execute().use { resp: Response ->
                val code = resp.code
                if (code in 300..399) {
                    return Payload.Redirect(resp.header("Location")).let { url to it }
                }
                if (code != 200) return null
                val type = resp.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
                val allowed = if (image) {
                    listOf("image/jpeg", "image/png", "image/webp", "image/gif", "image/avif")
                } else {
                    listOf("text/html", "application/xhtml+xml")
                }
                if (allowed.none { type.contains(it) }) return null
                if (image) {
                    val len = resp.header("Content-Length")?.toLongOrNull()
                    if (len != null && len > MAX_IMAGE_BYTES) return null
                }
                val limit = if (image) MAX_IMAGE_BYTES else MAX_HTML_BYTES
                val source = resp.body?.byteStream() ?: return null
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                while (buffer.size() < limit) {
                    val read = source.read(chunk)
                    if (read <= 0) break
                    buffer.write(chunk, 0, read.coerceAtMost(limit - buffer.size()))
                }
                return url to Payload.Body(buffer.toByteArray())
            }
        }.getOrNull()
    }

    private fun resolveRedirect(base: String, location: String): String? {
        return try {
            val baseUrl = java.net.URI(base)
            val resolved = baseUrl.resolve(location) ?: return null
            resolved.toString()
        } catch (_: Exception) {
            null
        }
    }

    private class PageResult(val title: String, val imageBytes: ByteArray?)

    // ---- 极简 HTML head 解析（不引第三方解析库）：meta og/twitter + <title> ----

    private fun headFragment(bytes: ByteArray): String {
        val html = decodeHtml(bytes)
        val headEnd = html.indexOf("</head>", ignoreCase = true)
        return if (headEnd >= 0) html.substring(0, headEnd) else html.take(64 * 1024)
    }

    private fun decodeHtml(bytes: ByteArray): String {
        val raw = String(bytes, Charsets.ISO_8859_1)
        val charset = Regex("charset\\s*=\\s*[\"']?([\\w-]+)", RegexOption.IGNORE_CASE)
            .find(raw)?.groupValues?.get(1)?.lowercase(Locale.ROOT)
        val cs = try {
            charset?.let { java.nio.charset.Charset.forName(it) } ?: Charsets.UTF_8
        } catch (_: Exception) {
            Charsets.UTF_8
        }
        return String(bytes, cs)
    }

    private fun extractMeta(content: String, keys: List<String>): String? {
        for (key in keys) {
            val escaped = Regex.escape(key)
            val pattern = Regex(
                "<meta[^>]+(?:property|name)\\s*=\\s*[\"']$escaped[\"'][^>]*>",
                RegexOption.IGNORE_CASE
            )
            val tag = pattern.find(content)?.value ?: continue
            val contentValue = Regex(
                "content\\s*=\\s*(?:[\"']([^\"']*)[\"']|([^\\s>]+))",
                RegexOption.IGNORE_CASE
            ).find(tag) ?: continue
            val value = (contentValue.groupValues.getOrNull(1)?.takeIf { it.isNotEmpty() }
                ?: contentValue.groupValues.getOrNull(2))?.trim()
            if (!value.isNullOrBlank()) return collapseWhitespace(value)
        }
        return null
    }

    private fun collapseWhitespace(value: String): String = value.replace(Regex("\\s+"), " ").trim()

    private fun extractTitle(bytes: ByteArray): String {
        val head = headFragment(bytes)
        val candidates = listOf(
            extractMeta(head, listOf("og:title", "twitter:title")),
            Regex("<title[^>]*>([\\s\\S]*?)</title>", RegexOption.IGNORE_CASE).find(head)
                ?.groupValues?.get(1)?.let { collapseWhitespace(decodeEntities(it)) }
        )
        return candidates.firstOrNull { !it.isNullOrBlank() } ?: ""
    }

    private fun extractMetaImage(bytes: ByteArray): String? {
        val head = headFragment(bytes)
        val value = extractMeta(head, listOf("og:image:secure_url", "og:image", "twitter:image"))
        return value?.takeIf { it.isNotBlank() }
    }

    private fun decodeEntities(value: String): String = value
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&nbsp;", " ")
}

/** 正文里第一个可预览的 https 链接：优先 markdown 链接 [text](url)，其次裸链接；跳过代码块与图片。 */
internal fun firstPreviewableLink(markdown: String): String? {
    if (!markdown.contains("https://", ignoreCase = true)) return null
    val withoutCode = markdown
        .replace(Regex("```[\\s\\S]*?```"), " ")
        .replace(Regex("`[^`]*`"), " ")
        .replace(Regex("!\\[[^\\]]*]\\([^)]*\\)"), " ")
    Regex("\\[[^\\]]*]\\((https://[^)\\s]+)\\)", RegexOption.IGNORE_CASE).find(withoutCode)?.let {
        val url = it.groupValues[1]
        if (previewEligible(url, image = false)) return url
    }
    // 裸链接按 URL 合法字符集收窄：中文/全角标点天然不会吞进来（中文回答里链接后紧跟
    // 「。」「，如下。」这类文本极常见），再裁尾部 ASCII 句读标点。
    Regex("https://[A-Za-z0-9._~:/?#\\[\\]@!&'()*+,;=%$-]+", RegexOption.IGNORE_CASE).findAll(withoutCode).forEach { match ->
        val url = match.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '\'', '"', '>')
        if (previewEligible(url, image = false)) return url
    }
    return null
}

@Composable
fun LinkPreviewCard(
    url: String,
    primaryText: Color,
    secondaryText: Color,
    onOpenUrl: (String) -> Unit
) {
    var data by remember(url) { mutableStateOf<LinkPreviewData?>(null) }
    LaunchedEffect(url) {
        data = LinkPreviewFetcher.fetch(url)
    }
    val domain = remember(url) {
        runCatching { java.net.URI(url).host?.removePrefix("www.") ?: url }.getOrDefault(url)
    }
    val bg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val shape = RoundedCornerShape(MausDimens.RadiusItem)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .clip(shape)
            .background(bg)
            .clickable { onOpenUrl(url) }
    ) {
        data?.image?.let { bitmap ->
            androidx.compose.foundation.Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(138.dp)
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (!data?.title.isNullOrBlank()) {
                    Text(
                        text = data!!.title,
                        color = primaryText,
                        fontSize = wSp(13.5),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = domain,
                    color = secondaryText,
                    fontSize = wSp(12),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                contentDescription = null,
                tint = secondaryText,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
