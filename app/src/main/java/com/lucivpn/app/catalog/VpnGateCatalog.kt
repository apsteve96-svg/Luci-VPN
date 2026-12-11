package com.lucivpn.app.catalog

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.Base64

data class VpnGateRelay(
    val hostName: String,
    val ipAddress: String,
    val country: String,
    val countryCode: String,
    val pingMs: Int,
    val speedBitsPerSecond: Long,
    val sessions: Int,
    val openVpnConfig: String
) {
    val speedMbps: Double
        get() = speedBitsPerSecond / 1_000_000.0
}

class VpnGateCatalog(
    private val endpoint: String = OFFICIAL_API
) {
    fun load(): List<VpnGateRelay> {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("Accept", "text/csv")
            setRequestProperty("User-Agent", "Luci-VPN-Android/0.2")
            instanceFollowRedirects = true
        }

        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                throw IllegalStateException("VPN Gate a répondu HTTP $status.")
            }
            val bytes = connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_RESPONSE_BYTES) {
                        throw IllegalStateException("La liste VPN Gate dépasse la taille autorisée.")
                    }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            return parse(bytes.toString(StandardCharsets.UTF_8))
        } finally {
            connection.disconnect()
        }
    }

    internal fun parse(csv: String): List<VpnGateRelay> {
        val lines = csv.lineSequence().toList()
        val headerLine = lines.indexOfFirst {
            it.trimStart().removePrefix("#").startsWith("HostName,", ignoreCase = true)
        }
        if (headerLine < 0) throw IllegalStateException("Format CSV VPN Gate non reconnu.")

        val rows = lines.drop(headerLine).mapNotNull { line ->
            val normalized = if (line.trimStart().startsWith("#")) {
                line.trimStart().removePrefix("#")
            } else line
            if (normalized.isBlank() || normalized.startsWith("*")) null else parseCsvRow(normalized)
        }
        if (rows.isEmpty()) throw IllegalStateException("La liste VPN Gate est vide.")

        val header = rows.first().mapIndexed { index, name ->
            name.trim().removePrefix("#").lowercase() to index
        }.toMap()

        fun field(row: List<String>, name: String): String {
            val index = header[name.lowercase()] ?: return ""
            return row.getOrNull(index)?.trim().orEmpty()
        }
        fun number(row: List<String>, name: String): Long =
            field(row, name).toLongOrNull() ?: 0L

        return rows.drop(1).mapNotNull { row ->
            val host = field(row, "HostName")
            val ip = field(row, "IP")
            val country = field(row, "CountryLong")
            val code = field(row, "CountryShort")
            val encodedConfig = field(row, "OpenVPN_ConfigData_Base64")
            val decodedConfig = try {
                if (encodedConfig.length < MIN_CONFIG_BASE64_LENGTH) null
                else String(Base64.getDecoder().decode(encodedConfig), StandardCharsets.UTF_8)
                    .takeIf { config ->
                        config.lineSequence().any { it.trim().startsWith("client") } &&
                            config.lineSequence().any { it.trim().startsWith("remote ") }
                    }
            } catch (_: IllegalArgumentException) {
                null
            }
            if (host.isBlank() || ip.isBlank() || country.isBlank() || decodedConfig == null) {
                null
            } else {
                VpnGateRelay(
                    hostName = host,
                    ipAddress = ip,
                    country = country,
                    countryCode = code,
                    pingMs = number(row, "Ping").coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                    speedBitsPerSecond = number(row, "Speed").coerceAtLeast(0L),
                    sessions = number(row, "NumVpnSessions").coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                    openVpnConfig = decodedConfig
                )
            }
        }.distinctBy { it.hostName to it.ipAddress }
            .sortedWith(
                compareBy<VpnGateRelay> { if (it.pingMs > 0) it.pingMs else Int.MAX_VALUE }
                    .thenByDescending { it.speedBitsPerSecond }
            )
    }

    private fun parseCsvRow(line: String): List<String> {
        val fields = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var index = 0
        while (index < line.length) {
            val char = line[index]
            when {
                char == '"' && quoted && index + 1 < line.length && line[index + 1] == '"' -> {
                    field.append('"')
                    index++
                }
                char == '"' -> quoted = !quoted
                char == ',' && !quoted -> {
                    fields += field.toString()
                    field.setLength(0)
                }
                else -> field.append(char)
            }
            index++
        }
        fields += field.toString()
        return fields
    }

    companion object {
        const val OFFICIAL_API = "https://www.vpngate.net/api/iphone/"
        private const val MAX_RESPONSE_BYTES = 25 * 1024 * 1024
        private const val MIN_CONFIG_BASE64_LENGTH = 150
    }
}
