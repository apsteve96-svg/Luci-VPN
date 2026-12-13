package com.lucivpn.app.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenVpnProfileAuditTest {
    @Test fun reportsMissingClientAndRemoteAsImportErrors() {
        val report = OpenVpnProfileAudit.inspect("dev tun\nproto udp\n")
        assertFalse(report.isImportable)
        assertEquals(2, report.errors.size)
    }

    @Test fun reportsSecurityWarningsWithoutRejectingLegacyButUsableProfiles() {
        val profile = """
            client
            dev tun
            proto udp
            remote vpn.example 1194
            comp-lzo yes
            cipher BF-CBC
        """.trimIndent()
        val report = OpenVpnProfileAudit.inspect(profile)
        assertTrue(report.isImportable)
        assertTrue(report.warnings.any { it.contains("Compression") })
        assertTrue(report.warnings.any { it.contains("remote-cert-tls") })
        assertTrue(report.warnings.any { it.contains("auth-nocache") })
        assertTrue(report.warnings.any { it.contains("chiffrement ancien") })
    }

    @Test fun recognizesExplicitServerCertificateAndCredentialProtections() {
        val profile = """
            client
            dev tun
            remote vpn.example 1194
            remote-cert-tls server
            auth-nocache
            tls-version-min 1.2
            data-ciphers AES-256-GCM:AES-128-GCM
        """.trimIndent()
        val report = OpenVpnProfileAudit.inspect(profile)
        assertTrue(report.isImportable)
        assertTrue(report.warnings.isEmpty())
        assertTrue(report.checks.any { it.contains("Rôle serveur") })
    }
}
