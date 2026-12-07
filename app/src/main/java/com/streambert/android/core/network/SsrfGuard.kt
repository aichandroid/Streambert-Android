package com.streambert.android.core.network

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI

object SsrfGuard {
    private val IPV4_REGEX = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")
    private val IPV6_SYNTAX_REGEX = Regex("^[0-9a-fA-F:.]+$")

    fun isPrivateIp(ip: String): Boolean {
        val clean = ip.trim()
            .removePrefix("[")
            .removeSuffix("]")
            .substringBefore('%')
            .lowercase()

        if (clean.isEmpty()) return true

        val ipv4Match = IPV4_REGEX.matchEntire(clean)
        if (ipv4Match != null) {
            val octets = ipv4Match.groupValues.drop(1).map { it.toIntOrNull() ?: return true }
            if (octets.any { it !in 0..255 }) return true
            val a = octets[0]
            val b = octets[1]
            return a == 0 ||
                a == 10 ||
                a == 127 ||
                (a == 100 && b in 64..127) ||
                (a == 169 && b == 254) ||
                (a == 172 && b in 16..31) ||
                (a == 192 && b == 168) ||
                a >= 224
        }

        if (':' in clean && IPV6_SYNTAX_REGEX.matches(clean)) {
            if (clean.startsWith("::ffff:")) {
                val mappedV4 = clean.removePrefix("::ffff:")
                if (IPV4_REGEX.matches(mappedV4)) {
                    return isPrivateIp(mappedV4)
                }
            }
            val parsed = runCatching { InetAddress.getByName(clean) }.getOrNull() ?: return true
            if (parsed is Inet4Address) {
                return isPrivateIp(parsed.hostAddress.orEmpty())
            }
            if (parsed is Inet6Address) {
                if (
                    parsed.isAnyLocalAddress ||
                    parsed.isLoopbackAddress ||
                    parsed.isLinkLocalAddress ||
                    parsed.isSiteLocalAddress ||
                    parsed.isMulticastAddress
                ) {
                    return true
                }
                val bytes = parsed.address
                val firstByte = bytes[0].toInt() and 0xFF
                // fc00::/7 (Unique Local Address) or fe80::/10 (link-local)
                if ((firstByte and 0xFE) == 0xFC) return true
                val secondByte = bytes[1].toInt() and 0xFF
                if (firstByte == 0xFE && (secondByte and 0xC0) == 0x80) return true
                return false
            }
        }

        return true
    }

    fun assertPublicUrl(
        url: String,
        dnsResolver: (String) -> List<InetAddress> = { InetAddress.getAllByName(it).toList() },
    ): URI {
        val uri = runCatching { URI(url) }.getOrNull()
            ?: throw SecurityException("Invalid url")

        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            throw SecurityException("Blocked protocol")
        }

        val host = uri.host?.lowercase()
            ?.removePrefix("[")
            ?.removeSuffix("]")
            ?.takeIf(String::isNotBlank)
            ?: throw SecurityException("Invalid host")

        if (host == "localhost" || host.endsWith(".localhost")) {
            throw SecurityException("Blocked address")
        }

        if (IPV4_REGEX.matches(host) || (':' in host && IPV6_SYNTAX_REGEX.matches(host))) {
            if (isPrivateIp(host)) throw SecurityException("Blocked address")
            return uri
        }

        val addrs = runCatching { dnsResolver(host) }.getOrElse { err ->
            if (err is SecurityException) throw err
            throw SecurityException("DNS lookup failed for $host", err)
        }
        if (addrs.isEmpty() || addrs.any { isPrivateIp(it.hostAddress.orEmpty()) }) {
            throw SecurityException("Blocked address")
        }
        return uri
    }
}
