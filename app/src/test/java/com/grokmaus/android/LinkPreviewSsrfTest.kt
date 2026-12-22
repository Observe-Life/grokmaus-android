package com.grokmaus.android

import com.grokmaus.android.ui.components.firstPreviewableLink
import com.grokmaus.android.ui.components.isPublicPreviewAddress
import com.grokmaus.android.ui.components.isSafeExternalHost
import com.grokmaus.android.ui.components.previewEligible
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

/** 链接预览 SSRF 防护：公网单播校验（MyMaus isPublicPreviewAddress 复刻）与预览资格判定回归。 */
class LinkPreviewSsrfTest {

    private fun isPublic(ip: String): Boolean = isPublicPreviewAddress(InetAddress.getByName(ip))

    @Test
    fun publicUnicastIpv4_isAllowed() {
        assertTrue(isPublic("8.8.8.8"))
        assertTrue(isPublic("1.1.1.1"))
        assertTrue(isPublic("140.82.112.3"))
        assertTrue(isPublic("172.32.0.1")) // 172.32 不在私网段
        assertTrue(isPublic("100.128.0.1")) // CGNAT 段 100.64/10 之外
    }

    @Test
    fun privateAndSpecialIpv4_isRejected() {
        assertFalse(isPublic("0.0.0.0"))        // 本网络
        assertFalse(isPublic("10.1.2.3"))       // 私网
        assertFalse(isPublic("127.0.0.1"))      // 回环
        assertFalse(isPublic("169.254.1.1"))    // 链路本地
        assertFalse(isPublic("172.16.0.1"))     // 私网
        assertFalse(isPublic("172.31.255.255")) // 私网上界
        assertFalse(isPublic("192.168.1.1"))    // 私网
        assertFalse(isPublic("192.0.0.2"))      // 特殊用途
        assertFalse(isPublic("192.0.2.9"))      // TEST-NET-1
        assertFalse(isPublic("192.88.99.1"))    // 6to4 中继
        assertFalse(isPublic("198.18.0.1"))     // 基准测试段
        assertFalse(isPublic("198.19.0.1"))     // 基准测试段
        assertFalse(isPublic("198.51.100.7"))   // TEST-NET-2
        assertFalse(isPublic("203.0.113.9"))    // TEST-NET-3
        assertFalse(isPublic("100.64.0.1"))     // CGNAT
        assertFalse(isPublic("100.127.255.255"))// CGNAT 上界
        assertFalse(isPublic("224.0.0.1"))      // 组播
        assertFalse(isPublic("255.255.255.255"))// 广播
    }

    @Test
    fun ipv6_onlyGlobalUnicastAllowed() {
        assertTrue(isPublic("2001:4860:4860::8888")) // Google 公网
        assertTrue(isPublic("2606:4700::1111"))      // Cloudflare 公网
        assertFalse(isPublic("::1"))                 // 回环
        assertFalse(isPublic("fe80::1"))             // 链路本地
        assertFalse(isPublic("fc00::1"))             // ULA
        assertFalse(isPublic("2001::1"))             // 2001:/32 特殊段
        assertFalse(isPublic("2001:db8::1"))         // 文档段
        assertFalse(isPublic("2001:db8:0:0:0:0:0:1"))
        assertFalse(isPublic("2002::1"))             // 6to4
        assertFalse(isPublic("2001:0db8:85a3::8a2e:0370:7334"))
    }

    @Test
    fun previewEligible_httpsNonIpNoQuery() {
        assertTrue(previewEligible("https://example.com/a/b"))
        assertFalse(previewEligible("http://example.com/a/b"))
        assertFalse(previewEligible("https://192.168.1.1/a"))
        assertFalse(previewEligible("https://localhost/a"))
        assertFalse(previewEligible("https://example.com/a?q=1")) // 带 query 不预览（签名链接）
        assertTrue(previewEligible("https://example.com/img.jpg?token=abc", image = true)) // 图片允许 query
        assertFalse(previewEligible("https://user@example.com/a"))
        assertFalse(previewEligible("https://" + "a".repeat(2100) + ".com/x"))
        assertFalse(previewEligible("https://example./a")) // host 以点结尾
        // M5：显式端口必须 443（对照 MyMaus uri.port == 443）
        assertTrue(previewEligible("https://example.com:443/a"))
        assertFalse(previewEligible("https://example.com:8443/a"))
        assertFalse(previewEligible("https://example.com:8080/a"))
    }

    @Test
    fun safeExternalHost_blocksUserinfoAndShortIp() {
        // N1：widget 链接与预览共用同一套主机白名单。
        assertTrue(isSafeExternalHost("https://example.com/a"))
        assertTrue(isSafeExternalHost("https://example.com:8443/a")) // 主机层不限端口（端口策略归调用方）
        assertFalse(isSafeExternalHost("https://user@example.com/a"))   // userinfo
        assertFalse(isSafeExternalHost("https://127.1/x"))              // 短写 IP
        assertFalse(isSafeExternalHost("https://10.0.0.1/x"))           // 点分 IPv4
        assertFalse(isSafeExternalHost("https://localhost/x"))          // 无点主机
        assertFalse(isSafeExternalHost("http://example.com/x"))         // 非 https
    }

    @Test
    fun firstPreviewableLink_prefersMarkdownThenBareAndSkipsCodeAndImages() {
        assertEquals(
            "https://docs.example.com/guide",
            firstPreviewableLink("见 [指南](https://docs.example.com/guide) 与正文。")
        )
        assertEquals(
            "https://example.com/plain",
            firstPreviewableLink("链接：https://example.com/plain。")
        )
        // B5：全角括号/中文标点紧贴链接也要裁干净
        assertEquals(
            "https://example.com/p",
            firstPreviewableLink("看（https://example.com/p）。")
        )
        assertEquals(
            "https://example.com/x",
            firstPreviewableLink("参考：https://example.com/x），如下。")
        )
        assertNull(firstPreviewableLink("```\nhttps://example.com/in-code\n```"))
        assertNull(firstPreviewableLink("![图](https://example.com/pic.jpg)"))
        assertNull(firstPreviewableLink("没有链接"))
        assertNull(firstPreviewableLink("内网不算 http://192.168.1.1/x"))
        // 代码块里的链接不选，正文里的可选
        assertEquals(
            "https://example.com/real",
            firstPreviewableLink("```https://example.com/fake```\nhttps://example.com/real")
        )
    }
}
