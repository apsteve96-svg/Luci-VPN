package com.lucivpn.app.privacy

import org.junit.Assert.assertTrue
import org.junit.Test

class WireGuardDnsPolicyTest {
    @Test fun defaultsToQuad9AndRoutesAllTrafficOverBothFamilies() {
        val source = "[Interface]\nPrivateKey = test\nDNS = 1.1.1.1\n\n[Peer]\nPublicKey = test\nAllowedIPs = 10.0.0.0/8\n"
        val result = WireGuardDnsPolicy.apply(source)
        assertTrue(result.contains("DNS = 9.9.9.9, 149.112.112.112, 2620:fe::fe, 2620:fe::9"))
        assertTrue(result.contains("10.0.0.0/8"))
        assertTrue(result.contains("0.0.0.0/0"))
        assertTrue(result.contains("::/0"))
        assertTrue(result.contains("9.9.9.9/32"))
        assertTrue(result.contains("2620:fe::fe/128"))
    }

    @Test fun trackerFilteringUsesAdGuardResolversAndTunnelRoutes() {
        val source = "[Interface]\nPrivateKey = test\n\n[Peer]\nPublicKey = test\n"
        val result = WireGuardDnsPolicy.apply(source, filterTrackers = true)
        assertTrue(result.contains("DNS = 94.140.14.14, 94.140.15.15, 2a10:50c0::ad1:ff, 2a10:50c0::ad2:ff"))
        assertTrue(result.contains("94.140.14.14/32"))
        assertTrue(result.contains("2a10:50c0::ad1:ff/128"))
        assertTrue(result.contains("0.0.0.0/0"))
        assertTrue(result.contains("::/0"))
    }

    @Test fun doesNotMistakeLongerDirectiveNamesForDnsOrAllowedIps() {
        val source = "[Interface]\nPrivateKey = test\nDNSComment = keep\n\n[Peer]\nPublicKey = test\nAllowedIPsExtra = 192.0.2.0/24\n"
        val result = WireGuardDnsPolicy.apply(source)
        assertTrue(result.contains("DNSComment = keep"))
        assertTrue(result.contains("DNS = 9.9.9.9, 149.112.112.112, 2620:fe::fe, 2620:fe::9"))
        assertTrue(result.contains("AllowedIPsExtra = 192.0.2.0/24"))
        assertTrue(result.contains("AllowedIPs = 0.0.0.0/0, ::/0"))
    }
}
