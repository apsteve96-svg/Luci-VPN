package com.lucivpn.app.security

/**
 * Local static review of an imported OpenVPN profile.
 * This is a warning-only audit: the server and the OpenVPN engine still
 * determine the actual negotiated cryptography and certificate validation.
 */
object OpenVpnProfileAudit {
    data class Report(
        val errors: List<String>,
        val warnings: List<String>,
        val checks: List<String>
    ) {
        val isImportable: Boolean get() = errors.isEmpty()
    }

    fun inspect(profile: String): Report {
        val directives = profile.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith(";") }
            .map { line -> line.substringBefore(" ").substringBefore("\t").lowercase() to line }
            .groupBy({ it.first }, { it.second })

        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val checks = mutableListOf<String>()

        if (!profile.contains(Regex("(?im)^\\s*client\\s*$")) &&
            !profile.contains(Regex("(?im)^\\s*<connection>\\s*$"))) {
            errors += "Le profil ne déclare pas un mode client OpenVPN."
        } else checks += "Mode client détecté"

        if (!profile.contains(Regex("(?im)^\\s*remote\\s+\\S+"))) {
            errors += "Aucun serveur remote n'est défini."
        } else checks += "Adresse de serveur présente"

        val compression = directives["comp-lzo"].orEmpty() +
            directives["compress"].orEmpty() +
            directives["allow-compression"].orEmpty()
        if (compression.any { line ->
                val value = line.substringAfter(" ", "").trim().lowercase()
                (line.trimStart().startsWith("comp-lzo") && value !in setOf("no", "stub")) ||
                    (line.trimStart().startsWith("compress") && value !in setOf("stub", "stub-v2")) ||
                    (line.trimStart().startsWith("allow-compression") && value == "yes")
            }) {
            warnings += "Compression OpenVPN détectée : risque historique de fuite par compression. Vérifie que le serveur peut fonctionner sans compression."
        } else checks += "Aucune compression active déclarée"

        if (directives["remote-cert-tls"].orEmpty().none { it.substringAfter(" ").trim().equals("server", true) }) {
            warnings += "La directive remote-cert-tls server est absente : la vérification du rôle serveur n'est pas explicitement demandée par le profil."
        } else checks += "Rôle serveur TLS explicitement vérifié"

        if (directives["auth-nocache"].isNullOrEmpty()) {
            warnings += "auth-nocache absent : les identifiants peuvent rester en mémoire plus longtemps que nécessaire."
        } else checks += "Cache d'identifiants désactivé par le profil"

        val cryptoLines = directives["cipher"].orEmpty() + directives["data-ciphers"].orEmpty()
        if (cryptoLines.any { line ->
                val value = line.substringAfter(" ", "").uppercase()
                listOf("BF-CBC", "DES-CBC", "3DES-CBC", "CAST5-CBC").any { value.contains(it) }
            }) {
            warnings += "Un chiffrement ancien ou faible est déclaré. Vérifie les suites réellement négociées avec le serveur."
        }

        if (directives["tls-version-min"].isNullOrEmpty()) {
            warnings += "Version TLS minimale non précisée dans le profil."
        } else checks += "Version TLS minimale déclarée"

        return Report(errors.distinct(), warnings.distinct(), checks.distinct())
    }
}
