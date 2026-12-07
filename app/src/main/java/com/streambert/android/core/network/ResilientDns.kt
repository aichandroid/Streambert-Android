package com.streambert.android.core.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.URLEncoder
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Resolver DNS dengan fallback DNS-over-HTTPS (Cloudflare 1.1.1.1 dan Google 8.8.8.8)
 * ketika DNS sistem gagal menyelesaikan domain (misalnya pemblokiran/kegagalan DNS ISP).
 */
class ResilientDns(
    private val systemDns: Dns = Dns.SYSTEM,
    private val dohClient: OkHttpClient = defaultDohClient(),
    private val dohEndpoints: List<String> = DEFAULT_DOH_ENDPOINTS,
    private val clock: () -> Long = System::currentTimeMillis,
) : Dns {

    private data class CachedEntry(
        val addresses: List<InetAddress>,
        val expiresAtMs: Long,
    )

    private val cache = ConcurrentHashMap<String, CachedEntry>()

    override fun lookup(hostname: String): List<InetAddress> {
        val systemError = try {
            val resolved = systemDns.lookup(hostname)
            if (resolved.isNotEmpty()) return resolved
            UnknownHostException("System DNS returned empty list for $hostname")
        } catch (err: UnknownHostException) {
            err
        } catch (err: RuntimeException) {
            UnknownHostException("System DNS error for $hostname").apply { initCause(err) }
        }

        val normalizedHost = hostname.trim()
            .removePrefix("[")
            .removeSuffix("]")
            .lowercase()

        if (!shouldAttemptDoh(normalizedHost)) {
            throw systemError
        }

        val now = clock()
        cache[normalizedHost]?.let { cached ->
            if (now < cached.expiresAtMs && cached.addresses.isNotEmpty()) {
                return cached.addresses
            }
            cache.remove(normalizedHost)
        }

        val dohResult = resolveViaDoh(hostname, normalizedHost)
        if (dohResult != null && dohResult.addresses.isNotEmpty()) {
            cache[normalizedHost] = CachedEntry(
                addresses = dohResult.addresses,
                expiresAtMs = clock() + dohResult.ttlMs,
            )
            return dohResult.addresses
        }

        throw systemError
    }

    private data class DohResolution(
        val addresses: List<InetAddress>,
        val ttlMs: Long,
    )

    private fun resolveViaDoh(rawHostname: String, normalizedHost: String): DohResolution? {
        val encodedName = URLEncoder.encode(normalizedHost, StandardCharsets.UTF_8.name())
        for (endpoint in dohEndpoints) {
            val base = endpoint.trim().trimEnd('/')
            if (base.isEmpty()) continue
            val url = "$base?name=$encodedName&type=A"
            val req = Request.Builder()
                .url(url)
                .get()
                .header("Accept", "application/dns-json")
                .build()

            val bodyText = runCatching {
                dohClient.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use null
                    res.body?.string()
                }
            }.getOrNull() ?: continue

            val parsed = parseDohJson(rawHostname, bodyText)
            if (parsed != null && parsed.addresses.isNotEmpty()) {
                return parsed
            }
        }
        return null
    }

    private fun parseDohJson(rawHostname: String, jsonText: String): DohResolution? {
        val root = runCatching { dohJson.parseToJsonElement(jsonText) as? JsonObject }.getOrNull()
            ?: return null
        val status = (root["Status"] as? JsonPrimitive)?.intOrNull ?: -1
        if (status != 0) return null

        val answers = root["Answer"] as? JsonArray ?: return null
        val addresses = mutableListOf<InetAddress>()
        var minTtlSeconds = Long.MAX_VALUE

        for (element in answers) {
            val obj = element as? JsonObject ?: continue
            val rrType = (obj["type"] as? JsonPrimitive)?.intOrNull ?: continue
            val data = (obj["data"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val addr = parseRecordAddress(rawHostname, rrType, data) ?: continue
            addresses.add(addr)
            val ttl = (obj["TTL"] as? JsonPrimitive)?.longOrNull ?: DEFAULT_TTL_SECONDS
            if (ttl in 1L until minTtlSeconds) {
                minTtlSeconds = ttl
            }
        }

        if (addresses.isEmpty()) return null
        val effectiveTtlSec = if (minTtlSeconds == Long.MAX_VALUE) DEFAULT_TTL_SECONDS else minTtlSeconds
        val ttlMs = effectiveTtlSec.coerceIn(MIN_TTL_SECONDS, MAX_TTL_SECONDS) * 1000L
        return DohResolution(addresses = addresses, ttlMs = ttlMs)
    }

    private fun parseRecordAddress(hostname: String, rrType: Int, data: String): InetAddress? {
        return when (rrType) {
            DNS_TYPE_A -> {
                val match = IPV4_REGEX.matchEntire(data) ?: return null
                val bytes = ByteArray(4)
                for (i in 0 until 4) {
                    val octet = match.groupValues[i + 1].toIntOrNull() ?: return null
                    if (octet !in 0..255) return null
                    bytes[i] = octet.toByte()
                }
                runCatching { InetAddress.getByAddress(hostname, bytes) }.getOrNull()
            }

            DNS_TYPE_AAAA -> {
                if (':' !in data || !IPV6_LITERAL_REGEX.matches(data)) return null
                val parsed = runCatching { InetAddress.getByName(data) }.getOrNull() ?: return null
                runCatching { InetAddress.getByAddress(hostname, parsed.address) }.getOrNull()
            }

            else -> null
        }
    }

    private fun shouldAttemptDoh(normalizedHost: String): Boolean {
        if (normalizedHost.isEmpty()) return false
        if (normalizedHost == "localhost" || normalizedHost.endsWith(".localhost")) return false
        if (IPV4_REGEX.matches(normalizedHost)) return false
        if (':' in normalizedHost && IPV6_LITERAL_REGEX.matches(normalizedHost)) return false
        return true
    }

    companion object {
        val DEFAULT_DOH_ENDPOINTS: List<String> = listOf(
            "https://1.1.1.1/dns-query",
            "https://8.8.8.8/resolve",
        )

        private const val DNS_TYPE_A = 1
        private const val DNS_TYPE_AAAA = 28
        private const val MIN_TTL_SECONDS = 60L
        private const val MAX_TTL_SECONDS = 600L
        private const val DEFAULT_TTL_SECONDS = 300L

        private val IPV4_REGEX = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")
        private val IPV6_LITERAL_REGEX = Regex("^[0-9a-fA-F:.]+$")

        private val dohJson = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

        fun defaultDohClient(): OkHttpClient = OkHttpClient.Builder()
            .dns(Dns.SYSTEM)
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .writeTimeout(4, TimeUnit.SECONDS)
            .build()
    }
}
