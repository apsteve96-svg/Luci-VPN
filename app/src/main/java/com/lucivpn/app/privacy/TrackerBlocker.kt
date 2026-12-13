package com.lucivpn.app.privacy
import java.net.URI
import java.util.Locale
/** Request filter for the embedded browser only; not a system-wide app filter. */
object TrackerBlocker {
 private val blockedHosts = setOf("doubleclick.net","googlesyndication.com","googleadservices.com","googletagmanager.com","google-analytics.com","analytics.google.com","connect.facebook.net","pixel.facebook.com","ads-twitter.com","analytics.twitter.com","scorecardresearch.com","quantserve.com","hotjar.com","clarity.ms","bat.bing.com","adnxs.com","adsrvr.org","taboola.com","outbrain.com","criteo.com","branch.io","app-measurement.com")
 fun shouldBlock(rawUrl:String):Boolean {
  val host=runCatching { URI(rawUrl).host?.lowercase(Locale.ROOT) }.getOrNull() ?: return false
  return blockedHosts.any { host==it || host.endsWith(".$it") }
 }
 fun blockedDomainCount()=blockedHosts.size
}
