package com.lucivpn.app.catalog

import org.apache.commons.csv.CSVFormat
import org.apache.commons.csv.CSVParser
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

data class VpnGateRelay(
    val hostName: String,
    val ipAddress: String,
    val country: String,
    val countryCode: String,
    val pingMs: Int,
    val speedBitsPerSecond: Long,
    val sessions: Int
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
            return parse(bytes.toString(StandardCharsets.UTF_8.name()))
        } finally {
            connection.disconnect()
        }
    }

    internal fun parse(csv: String): List<VpnGateRelay> {
        val headerStart = csv.lineSequence().indexOfFirst {
            it.trimStart().removePrefix("#").startsWith("HostName,", ignoreCase = true)
        }
        if (headerStart < 0) throw IllegalStateException("Format CSV VPN Gate non reconnu.")

        val data = csv.lineSequence().drop(headerStart).joinToString("\n")
            .replaceFirst(Regex("^\\s*#"), "")
        val format = CSVFormat.DEFAULT.builder()
            .setIgnoreEmptyLines(true)
            .setTrim(true)
            .build()

        CSVParser.parse(data, format).use { parser ->
            val records = parser.records
            if (records.isEmpty()) throw IllegalStateException("La liste VPN Gate est vide.")
            val header = records.first().mapIndexed { index, value ->
                value.trim().removePrefix("#").lowercase() to index
            }.toMap()

            fun column(name: String): Int = header[name.lowercase()]
                ?: throw IllegalStateException("Colonne VPN Gate manquante : $name")
            fun value(record: org.apache.commons.csv.CSVRecord, name: String): String {
                val index = column(name)
                return if (index < record.size()) record.get(index).trim() else ""
            }
            fun number(record: org.apache.commons.csv.CSVRecord, name: String): Long =
                value(record, name).toLongOrNull() ?: 0L

            val result = records.drop(1).mapNotNull { record ->
                val host = value(record, "HostName")
                val ip = value(record, "IP")
                val country = value(record, "CountryLong")
                val code = value(record, "CountryShort")
                val configIndex = header["openvpn_configdata_base64"]
                val hasOpenVpn = configIndex != null &&
                    configIndex < record.size() &&
                    record.get(configIndex).isNotBlank()
                if (host.isBlank() || ip.isBlank() || country.isBlank() || !hasOpenVpn) {
                    null
                } else {
                    VpnGateRelay(
                        hostName = host,
                        ipAddress = ip,
                        country = country,
                        countryCode = code,
                        pingMs = number(record, "Ping").coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                        speedBitsPerSecond = number(record, "Speed"),
                        sessions = number(record, "NumVpnSessions").coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    )
                }
            }
            return result.distinctBy { it.hostName to it.ipAddress }
                .sortedWith(compareBy<VpnGateRelay> { if (it.pingMs > 0) it.pingMs else Int.MAX_VALUE }
                    .thenByDescending { it.speedBitsPerSecond })
        }
    }

    companion object {
        const val OFFICIAL_API = "https://www.vpngate.net/api/iphone/"
        private const val MAX_RESPONSE_BYTES = 25 * 1024 * 1024
    }
}
