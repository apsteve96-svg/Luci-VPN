package com.lucivpn.app.catalog

import java.nio.charset.StandardCharsets
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnGateCatalogTest {
    // VPN Gate profiles contain certificates and options; keep this fixture above
    // the parser's minimum profile-size guard instead of testing with an invalid stub.
    private val profile = """
        client
        dev tun
        proto tcp
        remote 203.0.113.10 1194
        resolv-retry infinite
        nobind
        persist-key
        persist-tun
        remote-cert-tls server
        cipher AES-256-CBC
        auth SHA1
        verb 3
        <ca>
        MIIBszCCAVmgAwIBAgIUQ2hhbmdlVGhpc0ZpeHR1cmVUb0FSZWFsQ2VydA==
        MIIBszCCAVmgAwIBAgIUQ2hhbmdlVGhpc0ZpeHR1cmVUb0FSZWFsQ2VydA==
        MIIBszCCAVmgAwIBAgIUQ2hhbmdlVGhpc0ZpeHR1cmVUb0FSZWFsQ2VydA==
        </ca>
    """.trimIndent() + "\n"

    private fun encodedProfile(): String =
        Base64.getEncoder().encodeToString(profile.toByteArray(StandardCharsets.UTF_8))

    @Test
    fun parsesValidRelayAndSortsByReportedPing() {
        val csv = buildString {
            appendLine("#HostName,IP,Score,Ping,Speed,CountryLong,CountryShort,NumVpnSessions,OpenVPN_ConfigData_Base64")
            appendLine("slow.example,203.0.113.2,10,90,1000000,France,FR,12,${encodedProfile()}")
            appendLine("fast.example,203.0.113.3,20,20,2000000,Germany,DE,8,${encodedProfile()}")
        }

        val relays = VpnGateCatalog().parse(csv)

        assertEquals(2, relays.size)
        assertEquals("fast.example", relays.first().hostName)
        assertEquals("DE", relays.first().countryCode)
        assertEquals(profile, relays.first().openVpnConfig)
    }

    @Test
    fun ignoresRowsWithInvalidProfilesAndDeduplicatesHosts() {
        val csv = buildString {
            appendLine("#HostName,IP,Score,Ping,Speed,CountryLong,CountryShort,NumVpnSessions,OpenVPN_ConfigData_Base64")
            appendLine("invalid.example,203.0.113.4,10,10,1000,France,FR,2,not-base64")
            appendLine("valid.example,203.0.113.5,10,30,1000,France,FR,2,${encodedProfile()}")
            appendLine("valid.example,203.0.113.5,10,25,2000,France,FR,3,${encodedProfile()}")
        }

        val relays = VpnGateCatalog().parse(csv)

        assertEquals(1, relays.size)
        assertEquals("valid.example", relays.single().hostName)
        assertTrue(relays.single().openVpnConfig.contains("remote "))
    }

    @Test
    fun rejectsUnknownCsvFormat() {
        try {
            VpnGateCatalog().parse("#not-the-vpn-gate-header\n")
            throw AssertionError("Expected an unknown-format error")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message.orEmpty().contains("non reconnu"))
        }
    }
}
