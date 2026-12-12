package com.lucivpn.app

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Bundle
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.AdapterView
import android.widget.Spinner
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.lucivpn.app.catalog.VpnGateCatalog
import com.lucivpn.app.catalog.VpnGateRelay
import com.lucivpn.app.vpn.LuciOpenVpnService
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var statusText: TextView
    private lateinit var detailsText: TextView
    private lateinit var configText: TextView
    private lateinit var connectButton: Button
    private lateinit var disconnectButton: Button
    private lateinit var openVpnCoreText: TextView
    private lateinit var openVpnCoreButton: Button
    private lateinit var relayCatalogText: TextView
    private lateinit var relayCatalogButton: Button
    private lateinit var countrySpinner: Spinner
    private lateinit var relaySpinner: Spinner
    private lateinit var connectSelectedRelayButton: Button
    private var availableRelays: List<VpnGateRelay> = emptyList()
    private var openVpnUseVpnGateCredentials: Boolean = false
    private lateinit var openVpnConfigText: TextView
    private lateinit var openVpnStatusText: TextView
    private lateinit var connectOpenVpnButton: Button
    private var openVpnProfile: String? = null
    private var openVpnRequested: Boolean = false
    private var publicIpStatus: String = "non vérifiée"
    private val catalogExecutor = Executors.newSingleThreadExecutor()
    private val controller get() = (application as LuciVpnApplication).vpnController

    private val configPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            contentResolver.openInputStream(uri)?.use { controller.importConfig(it) }
                ?: throw IllegalStateException("Impossible d'ouvrir ce fichier.")
            configText.text = "Configuration WireGuard importée (gardée en mémoire uniquement)."
            connectButton.isEnabled = true
            showMessage("Configuration prête. Tu peux demander la connexion.")
        } catch (error: Exception) {
            configText.text = "Configuration non importée."
            showMessage("Fichier invalide ou illisible : ${error.localizedMessage ?: "erreur inconnue"}")
        }
    }

    private val openVpnPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val profile = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?: throw IllegalStateException("Impossible de lire le profil.")
            require(profile.isNotBlank() && profile.length <= 2_000_000) { "Profil vide ou trop volumineux." }
            require(profile.contains("client") || profile.contains("<connection>")) { "Ce fichier ne ressemble pas à un profil client OpenVPN." }
            openVpnProfile = profile
            openVpnUseVpnGateCredentials = false
            openVpnConfigText.text = "Profil .ovpn importé en mémoire. Il ne sera pas enregistré par Luci-VPN."
            connectOpenVpnButton.isEnabled = true
            showMessage("Profil OpenVPN prêt.")
        } catch (error: Exception) {
            openVpnProfile = null
            openVpnConfigText.text = "Aucun profil OpenVPN valide importé."
            connectOpenVpnButton.isEnabled = false
            showMessage("Import OpenVPN impossible : ${error.localizedMessage ?: "erreur inconnue"}")
        }
    }

    private val openVpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) startOpenVpnService()
        else showMessage("Autorisation VPN Android refusée. OpenVPN n'a pas été démarré.")
    }

    private val vpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            connectTunnel()
        } else {
            showMessage("Autorisation VPN refusée. Aucun tunnel n'a été démarré.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        renderScreen()
        refreshDiagnostics()
        connectButton.isEnabled = controller.hasConfig()
        disconnectButton.isEnabled = controller.isConnected()
        connectOpenVpnButton.isEnabled = openVpnProfile != null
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
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)

        content.addView(TextView(this).apply {
            text = "Luci-VPN"
            textSize = 30f
            setTextColor(white)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        content.addView(TextView(this).apply {
            text = "WIREGUARD  •  CONNEXION PRIVÉE"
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
            text = "ÉTAT DU TUNNEL"
            textSize = 11f
            setTextColor(muted)
        })
        statusText = TextView(this).apply {
            text = "Déconnecté"
            textSize = 22f
            setTextColor(accent)
            setPadding(0, dp(9), 0, dp(5))
        }
        statusCard.addView(statusText)
        statusCard.addView(TextView(this).apply {
            text = "Le moteur WireGuard officiel est intégré. Importe une configuration fournie par ton serveur VPN."
            textSize = 13f
            setTextColor(muted)
        })
        content.addView(statusCard, marginParams(bottom = 18))

        content.addView(TextView(this).apply {
            text = "CONFIGURATION VPN"
            textSize = 12f
            setTextColor(white)
            setPadding(0, dp(5), 0, dp(10))
        })
        configText = TextView(this).apply {
            text = "Aucun fichier .conf importé."
            textSize = 13f
            setTextColor(muted)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setBackgroundColor(panel)
        }
        content.addView(configText, marginParams(bottom = 12))

        val importButton = makeButton("Importer un fichier WireGuard .conf", accent, white) {
            configPicker.launch(arrayOf("text/plain", "application/octet-stream", "*/*"))
        }
        content.addView(importButton, marginParams(bottom = 10))

        connectButton = makeButton("Autoriser et connecter", 0xFF287D70.toInt(), white) {
            requestVpnPermission()
        }
        connectButton.isEnabled = false
        content.addView(connectButton, marginParams(bottom = 10))

        disconnectButton = makeButton("Déconnecter", 0xFF343A50.toInt(), white) {
            disconnectTunnel()
        }
        disconnectButton.isEnabled = false
        content.addView(disconnectButton, marginParams(bottom = 22))

        content.addView(TextView(this).apply {
            text = "OPENVPN 3 • CONNEXION ANDROID"
            textSize = 12f
            setTextColor(white)
            setPadding(0, dp(5), 0, dp(10))
        })
        openVpnConfigText = TextView(this).apply {
            text = "Aucun profil .ovpn importé."
            textSize = 13f
            setTextColor(muted)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setBackgroundColor(panel)
        }
        content.addView(openVpnConfigText, marginParams(bottom = 10))
        content.addView(makeButton("Importer un profil OpenVPN .ovpn", accent, white) {
            openVpnPicker.launch(arrayOf("application/x-openvpn-profile", "text/plain", "application/octet-stream", "*/*"))
        }, marginParams(bottom = 10))
        connectOpenVpnButton = makeButton("Autoriser et connecter OpenVPN", 0xFF287D70.toInt(), white) {
            requestOpenVpnPermission()
        }
        connectOpenVpnButton.isEnabled = false
        content.addView(connectOpenVpnButton, marginParams(bottom = 10))
        content.addView(makeButton("Arrêter le tunnel OpenVPN", 0xFF343A50.toInt(), white) {
            stopOpenVpnService()
        }, marginParams(bottom = 10))
        openVpnStatusText = TextView(this).apply {
            text = "OpenVPN déconnecté"
            textSize = 12f
            setTextColor(muted)
            setPadding(0, dp(4), 0, dp(18))
        }
        content.addView(openVpnStatusText)


        content.addView(TextView(this).apply {
            text = "DIAGNOSTIC RÉSEAU"
            textSize = 12f
            setTextColor(white)
            setPadding(0, dp(5), 0, dp(10))
        })
        detailsText = TextView(this).apply {
            textSize = 13f
            setTextColor(white)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setBackgroundColor(panel)
            setLineSpacing(dp(6).toFloat(), 1f)
        }
        content.addView(detailsText, marginParams())
        content.addView(makeButton("Actualiser le diagnostic", accent, white) {
            refreshDiagnostics()
        }, marginParams(top = 14))
        content.addView(makeButton("Vérifier l’IP publique", accent, white) {
            checkPublicIp()
        }, marginParams(top = 10))
        content.addView(TextView(this).apply {
            text = "Cette vérification envoie une requête HTTPS à api.ipify.org pour connaître l’adresse IP de sortie. Elle n’est effectuée que lorsque tu appuies sur ce bouton."
            textSize = 11f
            setTextColor(muted)
            setPadding(0, dp(6), 0, dp(4))
        })

        content.addView(TextView(this).apply {
            text = "MOTEUR OPENVPN 3"
            textSize = 12f
            setTextColor(white)
            setPadding(0, dp(24), 0, dp(10))
        })
        openVpnCoreText = TextView(this).apply {
            text = "Le moteur OpenVPN 3 natif n'a pas encore été vérifié sur cet appareil."
            textSize = 13f
            setTextColor(muted)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setBackgroundColor(panel)
            setLineSpacing(dp(5).toFloat(), 1f)
        }
        content.addView(openVpnCoreText, marginParams(bottom = 10))
        openVpnCoreButton = makeButton("Vérifier le moteur OpenVPN 3", accent, white) {
            refreshOpenVpnCore()
        }
        content.addView(openVpnCoreButton, marginParams(bottom = 8))

        content.addView(TextView(this).apply {
            text = "RELAIS PUBLICS INTERNATIONAUX"
            textSize = 12f
            setTextColor(white)
            setPadding(0, dp(24), 0, dp(10))
        })
        relayCatalogText = TextView(this).apply {
            text = "Le catalogue officiel VPN Gate n'a pas encore été chargé."
            textSize = 13f
            setTextColor(muted)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setBackgroundColor(panel)
            setLineSpacing(dp(5).toFloat(), 1f)
        }
        content.addView(relayCatalogText, marginParams(bottom = 10))

        content.addView(TextView(this).apply {
            text = "PAYS DE CONNEXION"
            textSize = 11f
            setTextColor(muted)
            setPadding(0, dp(4), 0, dp(6))
        })
        countrySpinner = Spinner(this)
        content.addView(countrySpinner, marginParams(bottom = 12))

        content.addView(TextView(this).apply {
            text = "RELAIS DISPONIBLES DANS CE PAYS"
            textSize = 11f
            setTextColor(muted)
            setPadding(0, dp(4), 0, dp(6))
        })
        relaySpinner = Spinner(this)
        content.addView(relaySpinner, marginParams(bottom = 12))
        connectSelectedRelayButton = makeButton("Se connecter au relais sélectionné", 0xFF287D70.toInt(), white) {
            connectSelectedRelay()
        }
        connectSelectedRelayButton.isEnabled = false
        content.addView(connectSelectedRelayButton, marginParams(bottom = 12))
        relayCatalogButton = makeButton("Charger les relais publics", accent, white) {
            refreshRelayCatalog()
        }
        content.addView(relayCatalogButton, marginParams(bottom = 8))
        content.addView(TextView(this).apply {
            text = "Attention : ces relais sont hébergés par des bénévoles. La liste et les mesures viennent de VPN Gate et ne prouvent pas qu'un serveur acceptera une connexion depuis ton réseau. Les opérateurs peuvent journaliser les connexions et le trafic. Ne les utilise pas pour des opérations sensibles."
            textSize = 11f
            setTextColor(muted)
            setPadding(0, 0, 0, dp(14))
        })

        content.addView(TextView(this).apply {
            text = "Sécurité : les clés privées du fichier importé ne sont ni enregistrées ni affichées par Luci-VPN. Utilise uniquement une configuration provenant d'un serveur VPN que tu es autorisé à utiliser."
            textSize = 11f
            setTextColor(muted)
            setPadding(0, dp(20), 0, 0)
        })

        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        setContentView(root)
    }

    private fun refreshOpenVpnCore() {
        openVpnCoreButton.isEnabled = false
        openVpnCoreButton.text = "Vérification du moteur…"
        openVpnCoreText.text = "Chargement de la bibliothèque native et exécution de l'auto-test cryptographique."
        catalogExecutor.execute {
            val result = try {
                OpenVpnNative.coreStatus()
            } catch (error: Throwable) {
                "Moteur OpenVPN 3 indisponible : ${error.localizedMessage ?: error.javaClass.simpleName}"
            }
            runOnUiThread {
                openVpnCoreText.text = result
                openVpnCoreButton.isEnabled = true
                openVpnCoreButton.text = "Relancer l'auto-test OpenVPN 3"
            }
        }
    }

    private fun refreshRelayCatalog() {
        relayCatalogButton.isEnabled = false
        relayCatalogButton.text = "Chargement du catalogue…"
        relayCatalogText.text = "Récupération de la liste officielle VPN Gate. Cela peut prendre quelques secondes."
        catalogExecutor.execute {
            try {
                val relays = VpnGateCatalog().load()
                runOnUiThread {
                    availableRelays = relays
                    val countries = relays.map { it.country }.distinct().sorted()
                    relayCatalogText.text = buildString {
                        appendLine("${relays.size} relais OpenVPN actuellement publiés dans ${countries.size} pays.")
                        appendLine("Source : API officielle VPN Gate. Les relais changent selon leur disponibilité.")
                        appendLine("Choisis un pays, puis un serveur. Les vitesses et pings sont déclarés par les opérateurs, pas mesurés par Luci-VPN.")
                    }
                    countrySpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, countries).also {
                        it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                    }
                    countrySpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onNothingSelected(parent: AdapterView<*>?) {
                            relaySpinner.adapter = null
                            connectSelectedRelayButton.isEnabled = false
                        }
                        override fun onItemSelected(parent: AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                            countries.getOrNull(position)?.let { updateRelayChoices(it) }
                        }
                    }
                    countries.firstOrNull()?.let { updateRelayChoices(it) }
                    relayCatalogButton.isEnabled = true
                    relayCatalogButton.text = "Actualiser les relais publics"
                }
            } catch (error: Exception) {
                runOnUiThread {
                    relayCatalogText.text = "Impossible de charger le catalogue : ${error.localizedMessage ?: "erreur réseau inconnue"}. Réessaie lorsque la connexion Internet est disponible."
                    relayCatalogButton.isEnabled = true
                    relayCatalogButton.text = "Réessayer le chargement"
                }
            }
        }
    }

    private fun relaysForCountry(country: String): List<VpnGateRelay> =
        availableRelays.filter { it.country == country }

    private fun updateRelayChoices(country: String) {
        val relays = relaysForCountry(country)
        val labels = relays.map { relay ->
            val ping = if (relay.pingMs > 0) "${relay.pingMs} ms" else "ping inconnu"
            val speed = if (relay.speedBitsPerSecond > 0) String.format(java.util.Locale.US, "%.1f Mbps", relay.speedMbps) else "débit inconnu"
            "${relay.hostName} • ${relay.ipAddress} • ${ping} • ${speed}"
        }
        relaySpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, labels).also {
            it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        connectSelectedRelayButton.isEnabled = relays.isNotEmpty()
        relayCatalogText.append("\n\nPays sélectionné : ${country} • ${relays.size} relais.")
    }

    private fun connectSelectedRelay() {
        val country = countrySpinner.selectedItem as? String
        if (country.isNullOrBlank()) {
            showMessage("Charge d'abord la liste des pays et des relais.")
            return
        }
        val relay = relaysForCountry(country).getOrNull(relaySpinner.selectedItemPosition)
        if (relay == null) {
            showMessage("Aucun relais disponible dans ce pays pour le moment.")
            return
        }
        if (controller.isConnected()) {
            showMessage("Déconnecte d'abord le tunnel WireGuard : Android n'autorise qu'un VPN actif à la fois.")
            return
        }
        openVpnProfile = relay.openVpnConfig
        openVpnUseVpnGateCredentials = true
        openVpnConfigText.text = "Relais sélectionné : ${relay.country} (${relay.countryCode}) • ${relay.hostName} • ${relay.ipAddress}. Profil chargé en mémoire."
        openVpnStatusText.text = "Connexion demandée vers ${relay.country} • ${relay.hostName}."
        requestOpenVpnPermission()
    }

    private fun requestOpenVpnPermission() {
        val profile = openVpnProfile
        if (profile.isNullOrBlank()) {
            openVpnPicker.launch(arrayOf("application/x-openvpn-profile", "text/plain", "application/octet-stream", "*/*"))
            return
        }
        if (controller.isConnected()) {
            showMessage("Déconnecte d'abord le tunnel WireGuard : Android n'autorise qu'un VPN actif à la fois.")
            return
        }
        val permissionIntent = VpnService.prepare(this)
        if (permissionIntent != null) openVpnPermission.launch(permissionIntent) else startOpenVpnService()
    }

    private fun startOpenVpnService() {
        val profile = openVpnProfile ?: return
        val serviceIntent = Intent(this, LuciOpenVpnService::class.java).apply {
            action = LuciOpenVpnService.ACTION_CONNECT
            putExtra(LuciOpenVpnService.EXTRA_PROFILE, profile)
            putExtra(LuciOpenVpnService.EXTRA_VPNGATE_CREDENTIALS, openVpnUseVpnGateCredentials)
        }
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(serviceIntent) else startService(serviceIntent)
            openVpnRequested = true
            openVpnStatusText.text = "Démarrage demandé. L'état réel sera affiché dans la notification Luci-VPN."
            showMessage("Service VPN Android lancé. Le résultat de la négociation sera indiqué par notification.")
        } catch (error: Exception) {
            openVpnRequested = false
            showMessage("Impossible de démarrer le service VPN : ${error.localizedMessage}")
        }
    }

    private fun stopOpenVpnService() {
        val serviceIntent = Intent(this, LuciOpenVpnService::class.java).setAction(LuciOpenVpnService.ACTION_STOP)
        try {
            startService(serviceIntent)
            openVpnRequested = false
            openVpnStatusText.text = "Arrêt demandé au moteur OpenVPN."
        } catch (error: Exception) {
            showMessage("Arrêt OpenVPN impossible : ${error.localizedMessage}")
        }
    }

    private fun requestVpnPermission() {
        if (openVpnRequested) {
            showMessage("Arrête d'abord OpenVPN : Android n'autorise qu'un VPN actif à la fois.")
            return
        }
        if (!controller.hasConfig()) {
            configPicker.launch(arrayOf("text/plain", "application/octet-stream", "*/*"))
            return
        }
        val prepareIntent: Intent? = VpnService.prepare(this)
        if (prepareIntent != null) vpnPermission.launch(prepareIntent) else connectTunnel()
    }

    private fun connectTunnel() {
        connectButton.isEnabled = false
        statusText.text = "Connexion en cours…"
        controller.connect { result ->
            runOnUiThread {
                connectButton.isEnabled = true
                if (result.isSuccess) {
                    statusText.text = "Tunnel WireGuard actif"
                    disconnectButton.isEnabled = true
                    showMessage("WireGuard a confirmé l'activation du tunnel.")
                } else {
                    statusText.text = "Connexion échouée"
                    disconnectButton.isEnabled = false
                    showMessage("Échec WireGuard : ${result.exceptionOrNull()?.localizedMessage ?: "erreur inconnue"}")
                }
            }
        }
    }

    private fun disconnectTunnel() {
        disconnectButton.isEnabled = false
        statusText.text = "Déconnexion…"
        controller.disconnect { result ->
            runOnUiThread {
                statusText.text = if (result.isSuccess) "Déconnecté" else "État à vérifier"
                connectButton.isEnabled = controller.hasConfig()
                disconnectButton.isEnabled = false
                if (result.isFailure) showMessage("Erreur de déconnexion : ${result.exceptionOrNull()?.localizedMessage}")
            }
        }
    }

    private fun checkPublicIp() {
        publicIpStatus = "vérification en cours…"
        refreshDiagnostics()
        catalogExecutor.execute {
            val result = try {
                val connection = (URL("https://api.ipify.org").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8_000
                    readTimeout = 8_000
                    setRequestProperty("Accept", "text/plain")
                    setRequestProperty("Cache-Control", "no-cache")
                    instanceFollowRedirects = false
                }
                try {
                    if (connection.responseCode !in 200..299) {
                        throw IllegalStateException("Service IP indisponible (HTTP ${connection.responseCode}).")
                    }
                    connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText().trim() }
                        .takeIf { it.matches(Regex("[0-9a-fA-F:.]{3,45}")) }
                        ?: throw IllegalStateException("Réponse IP invalide.")
                } finally {
                    connection.disconnect()
                }
            } catch (error: Exception) {
                "échec : ${error.localizedMessage ?: error.javaClass.simpleName}"
            }
            runOnUiThread {
                publicIpStatus = result
                refreshDiagnostics()
            }
        }
    }

    private fun refreshDiagnostics() {
        val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork
        val capabilities = network?.let { manager.getNetworkCapabilities(it) }
        val link = network?.let { manager.getLinkProperties(it) }

        if (network == null || capabilities == null) {
            detailsText.text = "Réseau : indisponible\nIP publique : $publicIpStatus\nDNS : non disponible"
            return
        }

        val transports = buildList {
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("Wi-Fi")
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("Données mobiles")
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("Ethernet")
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("VPN Android")
        }.ifEmpty { listOf("Autre / non identifié") }

        val dns = link?.dnsServers?.joinToString("\n") { it.hostAddress ?: "Adresse indisponible" }
            ?.ifBlank { "Non disponible" } ?: "Non disponible"
        val validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val internet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)

        detailsText.text = buildString {
            appendLine("Transport : ${transports.joinToString(", ")}")
            appendLine("Accès Internet déclaré : ${if (internet) "oui" else "non"}")
            appendLine("Internet validé par Android : ${if (validated) "oui" else "non"}")
            appendLine("VPN système détecté : ${if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) "oui" else "non"}")
            appendLine("DNS configurés :")
            append(dns)
            appendLine()
            append("IP publique : $publicIpStatus")
        }
        if (controller.isConnected()) statusText.text = "Tunnel WireGuard actif"
    }

    private fun makeButton(label: String, color: Int, textColor: Int, action: () -> Unit) =
        Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { action() }
            backgroundTintList = android.content.res.ColorStateList.valueOf(color)
            setTextColor(textColor)
        }

    private fun showMessage(message: String) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show()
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
