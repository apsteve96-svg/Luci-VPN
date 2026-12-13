package com.lucivpn.app.privacy

object WireGuardDnsPolicy {
    const val FILTER_DNS_IPV4 = "94.140.14.14"
    const val FILTER_DNS_BACKUP_IPV4 = "94.140.15.15"

    fun apply(rawConfig: String): String {
        require(rawConfig.isNotBlank()) { "Configuration WireGuard vide." }
        val lines = rawConfig.lines().toMutableList()
        val interfaceStart = lines.indexOfFirst { it.trim().equals("[Interface]", ignoreCase = true) }
        require(interfaceStart >= 0) { "Section [Interface] introuvable." }
        val nextSection = (interfaceStart + 1 until lines.size).firstOrNull { isSection(lines[it]) } ?: lines.size
        val dnsLine = "DNS = $FILTER_DNS_IPV4, $FILTER_DNS_BACKUP_IPV4"
        val existingDns = findKey(lines, interfaceStart + 1, nextSection, "DNS")
        if (existingDns != null) {
            lines[existingDns] = dnsLine
        } else {
            lines.add(nextSection, dnsLine)
        }

        val peerStart = lines.indexOfFirst { it.trim().equals("[Peer]", ignoreCase = true) }
        require(peerStart >= 0) { "Aucune section [Peer] trouvée." }
        val peerEnd = (peerStart + 1 until lines.size).firstOrNull { isSection(lines[it]) } ?: lines.size
        val allowedIndex = findKey(lines, peerStart + 1, peerEnd, "AllowedIPs")
        if (allowedIndex == null) {
            lines.add(peerEnd, "AllowedIPs = $FILTER_DNS_IPV4/32, $FILTER_DNS_BACKUP_IPV4/32")
        } else {
            val key = lines[allowedIndex].substringBefore("=")
            val current = lines[allowedIndex].substringAfter("=").split(",")
                .map { it.trim() }.filter { it.isNotEmpty() }
            val merged = (current + listOf("$FILTER_DNS_IPV4/32", "$FILTER_DNS_BACKUP_IPV4/32")).distinct()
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
