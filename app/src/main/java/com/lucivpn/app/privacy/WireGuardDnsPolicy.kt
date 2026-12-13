package com.lucivpn.app.privacy

/**
 * Enforces full-tunnel routing and pins the selected DNS resolvers to the
 * WireGuard peer. IPv6 is routed into the tunnel too, never left to the
 * underlying network as an accidental fallback.
 */
object WireGuardDnsPolicy {
    const val QUAD9_PRIMARY_IPV4 = "9.9.9.9"
    const val QUAD9_SECONDARY_IPV4 = "149.112.112.112"
    const val QUAD9_PRIMARY_IPV6 = "2620:fe::fe"
    const val QUAD9_SECONDARY_IPV6 = "2620:fe::9"

    const val FILTER_DNS_IPV4 = "94.140.14.14"
    const val FILTER_DNS_BACKUP_IPV4 = "94.140.15.15"
    const val FILTER_DNS_IPV6 = "2a10:50c0::ad1:ff"
    const val FILTER_DNS_BACKUP_IPV6 = "2a10:50c0::ad2:ff"

    fun apply(rawConfig: String, filterTrackers: Boolean = false): String {
        require(rawConfig.isNotBlank()) { "Configuration WireGuard vide." }
        val lines = rawConfig.lines().toMutableList()
        val interfaceStart = lines.indexOfFirst { it.trim().equals("[Interface]", ignoreCase = true) }
        require(interfaceStart >= 0) { "Section [Interface] introuvable." }
        val interfaceEnd = (interfaceStart + 1 until lines.size).firstOrNull { isSection(lines[it]) } ?: lines.size

        val dnsServers = if (filterTrackers) {
            listOf(FILTER_DNS_IPV4, FILTER_DNS_BACKUP_IPV4, FILTER_DNS_IPV6, FILTER_DNS_BACKUP_IPV6)
        } else {
            listOf(QUAD9_PRIMARY_IPV4, QUAD9_SECONDARY_IPV4, QUAD9_PRIMARY_IPV6, QUAD9_SECONDARY_IPV6)
        }
        val dnsLine = "DNS = ${dnsServers.joinToString(", ")}"
        val existingDns = findKey(lines, interfaceStart + 1, interfaceEnd, "DNS")
        if (existingDns != null) lines[existingDns] = dnsLine else lines.add(interfaceEnd, dnsLine)

        val peerStart = lines.indexOfFirst { it.trim().equals("[Peer]", ignoreCase = true) }
        require(peerStart >= 0) { "Aucune section [Peer] trouvée." }
        val peerEnd = (peerStart + 1 until lines.size).firstOrNull { isSection(lines[it]) } ?: lines.size
        val allowedIndex = findKey(lines, peerStart + 1, peerEnd, "AllowedIPs")
        val requiredRoutes = listOf(
            "0.0.0.0/0",
            "::/0",
            "${dnsServers[0]}/32",
            "${dnsServers[1]}/32",
            "${dnsServers[2]}/128",
            "${dnsServers[3]}/128"
        )
        if (allowedIndex == null) {
            lines.add(peerEnd, "AllowedIPs = ${requiredRoutes.joinToString(", ")}")
        } else {
            val key = lines[allowedIndex].substringBefore("=")
            val current = lines[allowedIndex].substringAfter("=").split(",")
                .map { it.trim() }.filter { it.isNotEmpty() }
            val merged = (current + requiredRoutes).distinct()
            lines[allowedIndex] = "$key= ${merged.joinToString(", ")}"
        }
        return lines.joinToString("\n").trimEnd() + "\n"
    }

    private fun findKey(lines: List<String>, start: Int, end: Int, key: String): Int? =
        (start until end).firstOrNull { index ->
            val line = lines[index].trim()
            !line.startsWith("#") && line.contains("=") &&
                line.substringBefore("=").trim().equals(key, ignoreCase = true)
        }

    private fun isSection(line: String): Boolean {
        val trimmed = line.trim()
        return trimmed.startsWith("[") && trimmed.endsWith("]")
    }
}
