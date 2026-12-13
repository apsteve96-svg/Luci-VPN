package com.lucivpn.app.privacy

object WireGuardDnsPolicy {
 const val FILTER_DNS_IPV4 = "94.140.14.14"
 const val FILTER_DNS_BACKUP_IPV4 = "94.140.15.15"
 fun apply(rawConfig: String): String {
  require(rawConfig.isNotBlank()) { "Configuration WireGuard vide." }
  val lines = rawConfig.lines().toMutableList()
  val interfaceStart = lines.indexOfFirst { it.trim().equals("[Interface]", ignoreCase = true) }
  require(interfaceStart >= 0) { "Section [Interface] introuvable." }
  val nextSection = (interfaceStart + 1 until lines.size).firstOrNull { lines[it].trim().startsWith("[") && lines[it].trim().endsWith("]") } ?: lines.size
  val dnsLine = "DNS = " + FILTER_DNS_IPV4 + ", " + FILTER_DNS_BACKUP_IPV4
  val existingDns = (interfaceStart + 1 until nextSection).firstOrNull { lines[it].trim().startsWith("DNS", ignoreCase = true) && lines[it].contains("=") }
  if (existingDns != null) lines[existingDns] = dnsLine else lines.add(nextSection, dnsLine)
  val peerStart = lines.indexOfFirst { it.trim().equals("[Peer]", ignoreCase = true) }
  require(peerStart >= 0) { "Aucune section [Peer] trouvée." }
  val peerEnd = (peerStart + 1 until lines.size).firstOrNull { lines[it].trim().startsWith("[") && lines[it].trim().endsWith("]") } ?: lines.size
  val allowedIndex = (peerStart + 1 until peerEnd).firstOrNull { lines[it].trim().startsWith("AllowedIPs", ignoreCase = true) && lines[it].contains("=") }
  if (allowedIndex == null) {
   lines.add(peerEnd, "AllowedIPs = " + FILTER_DNS_IPV4 + "/32, " + FILTER_DNS_BACKUP_IPV4 + "/32")
  } else {
   val prefix = lines[allowedIndex].substringBefore("=")
   val current = lines[allowedIndex].substringAfter("=").split(",").map { it.trim() }.filter { it.isNotEmpty() }
   val merged = (current + listOf(FILTER_DNS_IPV4 + "/32", FILTER_DNS_BACKUP_IPV4 + "/32")).distinct()
   lines[allowedIndex] = prefix + "= " + merged.joinToString(", ")
  }
  return lines.joinToString("\n").trimEnd() + "\n"
 }
}
