package com.lucivpn.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private lateinit var statusText: TextView
    private lateinit var detailsText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        renderScreen()
        refreshDiagnostics()
    }

    private fun renderScreen() {
        val background = 0xFF101322.toInt()
        val panel = 0xFF1B2034.toInt()
        val white = 0xFFF4F5FA.toInt()
        val muted = 0xFFADB4CA.toInt()
        val accent = 0xFF8B80FF.toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(28), dp(22), dp(24))
            setBackgroundColor(background)
        }

        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scroll.addView(content)

        content.addView(TextView(this).apply {
            text = "Luci-VPN"
            textSize = 30f
            setTextColor(white)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        content.addView(TextView(this).apply {
            text = "CONNEXION PRIVÉE  •  DIAGNOSTIC RÉSEAU"
            textSize = 11f
            letterSpacing = 0.08f
            setTextColor(muted)
            setPadding(0, dp(5), 0, dp(24))
        })

        val statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackgroundColor(panel)
        }
        statusCard.addView(TextView(this).apply {
            text = "ÉTAT DE LA CONNEXION"
            textSize = 11f
            setTextColor(muted)
        })
        statusText = TextView(this).apply {
            text = "Analyse en cours…"
            textSize = 22f
            setTextColor(accent)
            setPadding(0, dp(9), 0, dp(5))
        }
        statusCard.addView(statusText)
        statusCard.addView(TextView(this).apply {
            text = "Le diagnostic observe le réseau Android. Aucun tunnel VPN n'est actif pour le moment."
            textSize = 13f
            setTextColor(muted)
        })
        content.addView(statusCard, marginParams(top = 0, bottom = 18))

        content.addView(TextView(this).apply {
            text = "DIAGNOSTIC DE L'APPAREIL"
            textSize = 12f
            setTextColor(white)
            setPadding(0, dp(5), 0, dp(10))
        })

        detailsText = TextView(this).apply {
            textSize = 14f
            setTextColor(white)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setBackgroundColor(panel)
            setLineSpacing(dp(7).toFloat(), 1f)
        }
        content.addView(detailsText, marginParams())

        val refresh = Button(this).apply {
            text = "Actualiser le diagnostic"
            isAllCaps = false
            setOnClickListener { refreshDiagnostics() }
            backgroundTintList = android.content.res.ColorStateList.valueOf(accent)
            setTextColor(white)
        }
        content.addView(refresh, marginParams(top = 18))

        content.addView(TextView(this).apply {
            text = "PROCHAINES ÉTAPES\nIP publique et fuites DNS • Sélection des pays • Tunnel WireGuard sécurisé"
            textSize = 13f
            setTextColor(muted)
            setPadding(0, dp(24), 0, 0)
        })

        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        setContentView(root)
    }

    private fun refreshDiagnostics() {
        val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork
        val capabilities = network?.let { manager.getNetworkCapabilities(it) }
        val link = network?.let { manager.getLinkProperties(it) }

        if (network == null || capabilities == null) {
            statusText.text = "Aucun réseau actif"
            detailsText.text = "Réseau : indisponible\nIP publique : non vérifiée\nDNS : non disponible\nVPN Android : non détecté"
            return
        }

        val transports = buildList {
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("Wi-Fi")
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("Données mobiles")
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("Ethernet")
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("VPN Android")
        }.ifEmpty { listOf("Autre / transport non identifié") }

        val dns = link?.dnsServers?.joinToString("\n") { it.hostAddress ?: "Adresse non disponible" }
            ?.ifBlank { "Non disponible" } ?: "Non disponible"
        val validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val internet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val vpn = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)

        statusText.text = if (validated) "Connexion Internet active" else "Réseau connecté, Internet non validé"
        detailsText.text = buildString {
            appendLine("Transport : ${transports.joinToString(", ")}")
            appendLine("Accès Internet : ${if (internet) "déclaré" else "non déclaré"}")
            appendLine("Internet validé : ${if (validated) "oui" else "non"}")
            appendLine("VPN système détecté : ${if (vpn) "oui" else "non"}")
            appendLine("DNS configurés :")
            append(dns)
            appendLine()
            append("Adresse IP publique : non vérifiée (contrôle HTTPS à intégrer)")
        }
    }

    private fun marginParams(top: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(top)
            bottomMargin = dp(bottom)
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
