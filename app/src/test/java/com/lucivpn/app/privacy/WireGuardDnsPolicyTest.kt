package com.lucivpn.app.privacy

import org.junit.Assert.assertTrue
import org.junit.Test

class WireGuardDnsPolicyTest {
    @Test fun replacesDnsAndRoutesFilteringResolversThroughFirstPeer() {
        val source = "[Interface]\nPrivateKey = test\nDNS = 1.1.1.1\n\n[Peer]\nPublicKey = test\nAllowedIPs = 10.0.0.0/8\n"
        val result = WireGuardDnsPolicy.apply(source)
        assertTrue(result.contains("DNS = 94.140.14.14, 94.140.15.15"))
        assertTrue(result.contains("10.0.0.0/8, 94.140.14.14/32, 94.140.15.15/32"))
    }

    @Test fun addsDnsAndAllowedIpsWhenMissing() {
        val source = "[Interface]\nPrivateKey = test\n\n[Peer]\nPublicKey = test\n"
        val result = WireGuardDnsPolicy.apply(source)
        assertTrue(result.contains("DNS = 94.140.14.14, 94.140.15.15"))
        assertTrue(result.contains("AllowedIPs = 94.140.14.14/32, 94.140.15.15/32"))
    }

    @Test fun doesNotMistakeLongerDirectiveNamesForDnsOrAllowedIps() {
        val source = "[Interface]\nPrivateKey = test\nDNSComment = keep\n\n[Peer]\nPublicKey = test\nAllowedIPsExtra = 192.0.2.0/24\n"
        val result = WireGuardDnsPolicy.apply(source)
        assertTrue(result.contains("DNSComment = keep"))
        assertTrue(result.contains("DNS = 94.140.14.14, 94.140.15.15"))
        assertTrue(result.contains("AllowedIPsExtra = 192.0.2.0/24"))
        assertTrue(result.contains("AllowedIPs = 94.140.14.14/32, 94.140.15.15/32"))
    }
}
