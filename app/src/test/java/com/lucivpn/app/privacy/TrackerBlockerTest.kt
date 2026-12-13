package com.lucivpn.app.privacy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackerBlockerTest {
 @Test fun blocksKnownTrackerHostsAndSubdomains() {
  assertTrue(TrackerBlocker.shouldBlock("https://doubleclick.net/ads.js"))
  assertTrue(TrackerBlocker.shouldBlock("https://stats.google-analytics.com/collect"))
  assertTrue(TrackerBlocker.shouldBlock("https://pixel.facebook.com/tr"))
 }
 @Test fun allowsFirstPartyAndLookalikeDomains() {
  assertFalse(TrackerBlocker.shouldBlock("https://example.com/"))
  assertFalse(TrackerBlocker.shouldBlock("https://notgoogle-analytics.com/"))
  assertFalse(TrackerBlocker.shouldBlock("not a url"))
 }
}
