package com.lucivpn.app

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Bundle
import android.os.Build
import android.provider.Settings
import android.view.ViewGroup
import android.graphics.drawable.GradientDrawable
import android.content.BroadcastReceiver
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.AdapterView
import android.widget.Spinner
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Switch
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.lucivpn.app.catalog.VpnGateCatalog
import com.lucivpn.app.catalog.VpnGateRelay
import com.lucivpn.app.privacy.PrivacyShieldPreferences
import com.lucivpn.app.security.OpenVpnProfileAudit
import com.lucivpn.app.vpn.LuciOpenVpnService
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var statusText: TextView
    private lateinit var killSwitchStatusText: TextView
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
    private var baselineIpv4: String? = null
    private var baselineIpv6: String? = null
    private var trackerDnsFiltering: Boolean = false
    private val catalogExecutor = Executors.newSingleThreadExecutor()
    private val controller get() = (application as LuciVpnApplication).vpnController
    private var openVpnReceiverRegistered = false
    private val navigationHistory = mutableListOf<String>()
    private var selectedPageKey: String = "home"
    private var pageNavigator: ((String, Boolean) -> Unit)? = null
    private val openVpnStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != LuciOpenVpnService.ACTION_STATE_CHANGED) return
            val state = intent.getStringExtra(LuciOpenVpnService.EXTRA_STATE).orEmpty()
            val detail = intent.getStringExtra(LuciOpenVpnService.EXTRA_DETAIL).orEmpty()
            val running = intent.getBooleanExtra(LuciOpenVpnService.EXTRA_RUNNING, false)
            displayOpenVpnState(state, detail, running)
        }
    }

    override fun onStart() {
        super.onStart()
        if (!openVpnReceiverRegistered) {
            ContextCompat.registerReceiver(this, openVpnStateReceiver, IntentFilter(LuciOpenVpnService.ACTION_STATE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
            openVpnReceiverRegistered = true
        }
        val prefs = getSharedPreferences(LuciOpenVpnService.STATE_PREFS, MODE_PRIVATE)
        val savedState = prefs.getString(LuciOpenVpnService.PREF_STATE, LuciOpenVpnService.STATE_DISCONNECTED).orEmpty()
        val savedDetail = prefs.getString(LuciOpenVpnService.PREF_DETAIL, "").orEmpty()
        val savedRunning = prefs.getBoolean(LuciOpenVpnService.PREF_RUNNING, false)
        displayOpenVpnState(savedState, savedDetail, savedRunning)
    }

    private fun displayOpenVpnState(state: String, detail: String, serviceRunning: Boolean) {
        openVpnStatusText.text = when (state) {
            LuciOpenVpnService.STATE_CONNECTED -> "Connecté • $detail"
            LuciOpenVpnService.STATE_CONNECTING -> "Connexion en cours • $detail"
            LuciOpenVpnService.STATE_STOPPING -> "Déconnexion en cours…"
            LuciOpenVpnService.STATE_ERROR -> "Échec • $detail"
            else -> "Déconnecté • $detail"
        }
        openVpnRequested = serviceRunning
        statusText.text = when (state) {
            LuciOpenVpnService.STATE_CONNECTED -> "VPN CONNECTÉ"
            LuciOpenVpnService.STATE_CONNECTING -> "Connexion en cours…"
            LuciOpenVpnService.STATE_STOPPING -> "Déconnexion…"
            LuciOpenVpnService.STATE_ERROR -> "Connexion échouée"
            else -> "VPN déconnecté"
        }
    }

    override fun onStop() {
        if (openVpnReceiverRegistered) {
            unregisterReceiver(openVpnStateReceiver)
            openVpnReceiverRegistered = false
        }
        super.onStop()
    }

    private val configPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            contentResolver.openInputStream(uri)?.use {
                controller.setTrackerDnsFiltering(trackerDnsFiltering)
                controller.importConfig(it)
            } ?: throw IllegalStateException("Impossible d'ouvrir ce fichier.")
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
            val audit = OpenVpnProfileAudit.inspect(profile)
            require(audit.isImportable) { audit.errors.joinToString("\n") }
            openVpnProfile = profile
            openVpnUseVpnGateCredentials = false
            openVpnConfigText.text = buildString {
                appendLine("Profil .ovpn importé en mémoire. Il ne sera pas enregistré par Luci-VPN.")
                appendLine()
                appendLine("AUDIT LOCAL DU PROFIL")
                audit.checks.forEach { appendLine("✓ $it") }
                audit.warnings.forEach { appendLine("⚠ $it") }
                if (audit.warnings.isEmpty()) append("Aucun avertissement statique détecté.")
            }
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
        trackerDnsFiltering = PrivacyShieldPreferences.trackerDnsEnabled(this)
        // Keep application startup independent from native VPN engine initialization.
        // The WireGuard backend is created only when the user imports or connects a profile.
        renderScreen()
        refreshDiagnostics()
        updateKillSwitchStatus()
        connectButton.isEnabled = false
        disconnectButton.isEnabled = false
        connectOpenVpnButton.isEnabled = openVpnProfile != null
    }

    @Deprecated("Use the system back dispatcher")
    override fun onBackPressed() {
        if (navigationHistory.isNotEmpty()) {
            val previous = navigationHistory.removeAt(navigationHistory.lastIndex)
            pageNavigator?.invoke(previous, false)
        } else {
            super.onBackPressed()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::killSwitchStatusText.isInitialized) updateKillSwitchStatus()
    }

    private fun updateKillSwitchStatus() {
        val alwaysOnPackage = Settings.Secure.getString(contentResolver, "always_on_vpn_app")
        val lockdown = Settings.Secure.getString(contentResolver, "always_on_vpn_lockdown") == "1"
        val configured = alwaysOnPackage == packageName && lockdown
        killSwitchStatusText.text = if (configured) {
            "Kill switch Android : ACTIVÉ • Luci-VPN est toujours actif et le trafic hors VPN est bloqué."
        } else {
            "Kill switch Android : NON ACTIVÉ • Le blocage système doit être confirmé dans les paramètres Android."
        }
    }

    private fun openAndroidVpnSettings() {
        try {
            startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
        } catch (_: Exception) {
            showMessage("Ouvre Paramètres Android > Réseau et Internet > VPN.")
        }
    }

    private fun renderScreen() {
        navigationHistory.clear()
        selectedPageKey = "home"
        val background = 0xFF090F1D.toInt()
        val panel = 0xFF151F32.toInt()
        val white = 0xFFF5F7FC.toInt()
        val muted = 0xFFA6B3C8.toInt()
        val accent = 0xFF72E0D1.toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(background)
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
        }
        val homePage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(24), dp(22), dp(24)) }
        val connectionPage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(20), dp(22), dp(24)) }
        val privacyPage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(20), dp(22), dp(24)) }
        val toolsPage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(20), dp(22), dp(24)) }
        val pages = linkedMapOf(
            "home" to homePage,
            "vpn" to connectionPage,
            "privacy" to privacyPage,
            "tools" to toolsPage
        )
        var activePage = homePage
        fun pageHeading(page: LinearLayout, title: String, subtitle: String) {
            page.addView(TextView(this).apply {
                text = title
                textSize = 25f
                setTextColor(white)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(0, dp(12), 0, dp(4))
            })
            page.addView(TextView(this).apply {
                text = subtitle
                textSize = 12f
                setTextColor(muted)
                setPadding(0, 0, 0, dp(20))
            })
        }
        pageHeading(connectionPage, "Connexion VPN", "Gère tes profils WireGuard, OpenVPN et les relais disponibles.")
        pageHeading(privacyPage, "Confidentialité", "Contrôle le verrouillage Android, le DNS et la protection du trafic.")
        pageHeading(toolsPage, "Diagnostic", "Vérifie le réseau, les moteurs et les éventuelles fuites.")
        scroll.addView(homePage, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        activePage.addView(TextView(this).apply {
            text = "Luci-VPN"
            textSize = 30f
            setTextColor(white)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        activePage.addView(TextView(this).apply {
            text = "PROTECTION DE VOTRE CONNEXION"
            textSize = 11f
            letterSpacing = 0.08f
            setTextColor(muted)
            setPadding(0, dp(5), 0, dp(24))
        })

        val statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackground(rounded(panel, 20))
        }
        statusCard.addView(TextView(this).apply {
            text = "ÉTAT DE LA CONNEXION"
            textSize = 11f
            setTextColor(muted)
        })
        statusText = TextView(this).apply {
            text = "VPN DÉCONNECTÉ"
            textSize = 22f
            setTextColor(accent)
            setPadding(0, dp(9), 0, dp(5))
        }
        statusCard.addView(statusText)
        statusCard.addView(TextView(this).apply {
            text = "Choisis un relais public ou importe ton profil VPN pour démarrer une connexion."
            textSize = 13f
            setTextColor(muted)
        })
        activePage.addView(statusCard, marginParams(bottom = 18))

        activePage = connectionPage
        activePage.addView(TextView(this).apply {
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
        activePage.addView(configText, marginParams(bottom = 12))

        val importButton = makeButton("Importer un fichier WireGuard .conf", accent, white) {
            configPicker.launch(arrayOf("text/plain", "application/octet-stream", "*/*"))
        }
        activePage.addView(importButton, marginParams(bottom = 10))

        connectButton = makeButton("Autoriser et connecter", 0xFF287D70.toInt(), white) {
            requestVpnPermission()
        }
        connectButton.isEnabled = false
        activePage.addView(connectButton, marginParams(bottom = 10))

        disconnectButton = makeButton("Déconnecter", 0xFF343A50.toInt(), white) {
            disconnectTunnel()
        }
        disconnectButton.isEnabled = false
        activePage.addView(disconnectButton, marginParams(bottom = 22))

        activePage.addView(TextView(this).apply {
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
        activePage.addView(openVpnConfigText, marginParams(bottom = 10))
        activePage.addView(makeButton("Importer un profil OpenVPN .ovpn", accent, white) {
            openVpnPicker.launch(arrayOf("application/x-openvpn-profile", "text/plain", "application/octet-stream", "*/*"))
        }, marginParams(bottom = 10))
        connectOpenVpnButton = makeButton("Autoriser et connecter OpenVPN", 0xFF287D70.toInt(), white) {
            requestOpenVpnPermission()
        }
        connectOpenVpnButton.isEnabled = false
        activePage.addView(connectOpenVpnButton, marginParams(bottom = 10))
        activePage.addView(makeButton("Arrêter le tunnel OpenVPN", 0xFF343A50.toInt(), white) {
            stopOpenVpnService()
        }, marginParams(bottom = 10))
        openVpnStatusText = TextView(this).apply {
            text = "OpenVPN déconnecté"
            textSize = 12f
            setTextColor(muted)
            setPadding(0, dp(4), 0, dp(18))
        }
        activePage.addView(openVpnStatusText)


        activePage = privacyPage
        activePage.addView(TextView(this).apply {
            text = "PROTECTION DE LA VIE PRIVÉE"
            textSize = 12f
            setTextColor(white)
            setPadding(0, dp(18), 0, dp(10))
        })
        killSwitchStatusText = TextView(this).apply {
            textSize = 13f
            setTextColor(white)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setBackground(rounded(panel, 14))
        }
        activePage.addView(killSwitchStatusText, marginParams(bottom = 8))
        activePage.addView(makeButton("Configurer le kill switch Android", accent, white) {
            openAndroidVpnSettings()
        }, marginParams(bottom = 8))
        activePage.addView(TextView(this).apply {
            text = "Dans les paramètres VPN, sélectionne Luci-VPN comme VPN toujours actif puis active « Bloquer les connexions sans VPN ». Android impose cette confirmation manuelle ; Luci-VPN ne peut pas activer le verrouillage système à ta place."
            textSize = 11f
            setTextColor(muted)
            setPadding(0, 0, 0, dp(12))
        })
        val trackerDnsSwitch = Switch(this).apply {
            text = "Filtrage DNS des traqueurs sur le téléphone"
            textSize = 14f
            setTextColor(white)
            isChecked = trackerDnsFiltering
            setOnCheckedChangeListener { _, enabled ->
                trackerDnsFiltering = enabled
                getSharedPreferences(PrivacyShieldPreferences.FILE, MODE_PRIVATE).edit()
                    .putBoolean(PrivacyShieldPreferences.KEY_TRACKER_DNS, enabled).apply()
                controller.setTrackerDnsFiltering(enabled)
                showMessage(if (enabled) {
                    "AdGuard DNS sera utilisé dans le tunnel au prochain démarrage. Les applications utilisant leur propre DNS chiffré ou leur propre VPN peuvent contourner le filtrage."
                } else {
                    "Filtrage des traqueurs désactivé. La protection DNS Quad9 reste active ; reconnecte le VPN pour appliquer le changement."
                })
            }
        }
        activePage.addView(trackerDnsSwitch, marginParams(bottom = 6))
        activePage.addView(TextView(this).apply {
            text = "La protection DNS reste active : Quad9 par défaut, ou AdGuard DNS si le filtrage est activé. Les adresses DNS sont routées dans le tunnel. Les deux moteurs forcent IPv4 et IPv6 dans le VPN ; un DNS chiffré propre à une application peut toutefois contourner ce résolveur."
            textSize = 11f
            setTextColor(muted)
            setPadding(0, 0, 0, dp(10))
        })
        activePage.addView(makeButton("Ouvrir la navigation privée", accent, white) {
            startActivity(Intent(this, PrivateBrowserActivity::class.java))
        }, marginParams(bottom = 8))
        activePage.addView(TextView(this).apply {
            text = "Le navigateur bloque certains domaines de suivi, refuse les cookies tiers et efface ses données à la fermeture. Cette protection concerne le navigateur Luci, pas les autres applications."
            textSize = 11f
            setTextColor(muted)
            setPadding(0, 0, 0, dp(10))
        })

        activePage = toolsPage
        activePage.addView(TextView(this).apply {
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
        activePage.addView(detailsText, marginParams())
        activePage.addView(makeButton("Actualiser le diagnostic", accent, white) {
            refreshDiagnostics()
        }, marginParams(top = 14))
        activePage.addView(makeButton("Vérifier l’IP publique", accent, white) {
            checkPublicIp()
        }, marginParams(top = 10))
        activePage.addView(makeButton("Enregistrer le réseau avant VPN", accent, white) {
            captureNetworkBaseline()
        }, marginParams(top = 10))
        activePage.addView(makeButton("Tester trafic, DNS et fuites IPv6", 0xFF287D70.toInt(), white) {
            runLeakDiagnostics()
        }, marginParams(top = 10))
        activePage.addView(TextView(this).apply {
            text = "Cette vérification envoie une requête HTTPS à api.ipify.org pour connaître l’adresse IP de sortie. Elle n’est effectuée que lorsque tu appuies sur ce bouton."
            textSize = 11f
            setTextColor(muted)
            setPadding(0, dp(6), 0, dp(4))
        })

        activePage = connectionPage
        activePage.addView(TextView(this).apply {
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
        activePage.addView(openVpnCoreText, marginParams(bottom = 10))
        openVpnCoreButton = makeButton("Vérifier le moteur OpenVPN 3", accent, white) {
            refreshOpenVpnCore()
        }
        activePage.addView(openVpnCoreButton, marginParams(bottom = 8))

        activePage.addView(TextView(this).apply {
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
        activePage.addView(relayCatalogText, marginParams(bottom = 10))

        activePage.addView(TextView(this).apply {
            text = "PAYS DE CONNEXION"
            textSize = 11f
            setTextColor(muted)
            setPadding(0, dp(4), 0, dp(6))
        })
        countrySpinner = Spinner(this)
        activePage.addView(countrySpinner, marginParams(bottom = 12))

        activePage.addView(TextView(this).apply {
            text = "RELAIS DISPONIBLES DANS CE PAYS"
            textSize = 11f
            setTextColor(muted)
            setPadding(0, dp(4), 0, dp(6))
        })
        relaySpinner = Spinner(this)
        activePage.addView(relaySpinner, marginParams(bottom = 12))
        connectSelectedRelayButton = makeButton("Se connecter au relais sélectionné", 0xFF287D70.toInt(), white) {
            connectSelectedRelay()
        }
        connectSelectedRelayButton.isEnabled = false
        activePage.addView(connectSelectedRelayButton, marginParams(bottom = 12))
        relayCatalogButton = makeButton("Charger les relais publics", accent, white) {
            refreshRelayCatalog()
        }
        activePage.addView(relayCatalogButton, marginParams(bottom = 8))
        activePage.addView(TextView(this).apply {
            text = "Attention : ces relais sont hébergés par des bénévoles. La liste et les mesures viennent de VPN Gate et ne prouvent pas qu'un serveur acceptera une connexion depuis ton réseau. Les opérateurs peuvent journaliser les connexions et le trafic. Ne les utilise pas pour des opérations sensibles."
            textSize = 11f
            setTextColor(muted)
            setPadding(0, 0, 0, dp(14))
        })

        activePage.addView(TextView(this).apply {
            text = "Sécurité : les clés privées du fichier importé ne sont ni enregistrées ni affichées par Luci-VPN. Utilise uniquement une configuration provenant d'un serveur VPN que tu es autorisé à utiliser."
            textSize = 11f
            setTextColor(muted)
            setPadding(0, dp(20), 0, 0)
        })

        // Persistent four-tab navigation; the scroll position is reset on
        // every destination so each screen starts at its own heading.
        val navBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(0xFF101A2B.toInt())
            elevation = dp(12).toFloat()
        }
        val navButtons = linkedMapOf<String, Button>()
        fun selectPage(key: String, addToHistory: Boolean = true) {
            val page = pages[key] ?: return
            if (addToHistory && key != selectedPageKey) {
                navigationHistory.add(selectedPageKey)
                if (navigationHistory.size > 20) navigationHistory.removeAt(0)
            }
            selectedPageKey = key
            activePage = page
            scroll.removeAllViews()
            scroll.addView(page, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            scroll.scrollTo(0, 0)
            navButtons.forEach { (id, button) ->
                val selected = id == key
                button.setTextColor(if (selected) 0xFF72E0D1.toInt() else 0xFFA6B3C8.toInt())
                button.background = rounded(if (selected) 0xFF20384A.toInt() else 0xFF101A2B.toInt(), 14)
                button.alpha = if (selected) 1f else 0.78f
            }
        }
        pageNavigator = { key, recordHistory -> selectPage(key, recordHistory) }
        homePage.addView(TextView(this).apply {
            text = "ACCÈS RAPIDE"
            textSize = 11f
            setTextColor(muted)
            setPadding(0, dp(8), 0, dp(10))
        })
        homePage.addView(makeButton("Configurer ou connecter un VPN", accent, background) {
            selectPage("vpn")
        }, marginParams(bottom = 9))
        homePage.addView(makeButton("Régler les protections", panel, white) {
            selectPage("privacy")
        }, marginParams(bottom = 9))
        homePage.addView(makeButton("Vérifier le réseau", panel, white) {
            selectPage("tools")
        }, marginParams(bottom = 12))
        listOf(
            "home" to "Accueil",
            "vpn" to "Connexion",
            "privacy" to "Sécurité",
            "tools" to "Outils"
        ).forEach { (key, label) ->
            val button = Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 11f
                minHeight = dp(52)
                minWidth = 0
                setPadding(dp(2), dp(8), dp(2), dp(8))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setOnClickListener { selectPage(key) }
            }
            navButtons[key] = button
            navBar.addView(button, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        root.addView(navBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        selectPage("home")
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

    private fun fetchPublicIp(endpoint: String): String? {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 7_000
            readTimeout = 7_000
            setRequestProperty("Accept", "text/plain")
            setRequestProperty("Cache-Control", "no-cache, no-store")
            setRequestProperty("Pragma", "no-cache")
            instanceFollowRedirects = false
        }
        return try {
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText().trim() }
                .takeIf { it.matches(Regex("[0-9a-fA-F:.]{3,45}")) }
        } finally {
            connection.disconnect()
        }
    }

    private fun checkPublicIp() {
        publicIpStatus = "vérification en cours…"
        refreshDiagnostics()
        catalogExecutor.execute {
            val result = try {
                fetchPublicIp("https://api.ipify.org") ?: "non disponible"
            } catch (error: Exception) {
                "échec : ${error.localizedMessage ?: error.javaClass.simpleName}"
            }
            runOnUiThread {
                publicIpStatus = result
                refreshDiagnostics()
            }
        }
    }

    private fun captureNetworkBaseline() {
        detailsText.text = "Mesure du réseau actuel avant VPN…"
        catalogExecutor.execute {
            val ipv4 = try { fetchPublicIp("https://api.ipify.org") } catch (_: Exception) { null }
            val ipv6 = try { fetchPublicIp("https://api6.ipify.org") } catch (_: Exception) { null }
            runOnUiThread {
                baselineIpv4 = ipv4
                baselineIpv6 = ipv6
                detailsText.text = buildString {
                    appendLine("RÉFÉRENCE AVANT VPN")
                    appendLine("IPv4 : ${ipv4 ?: "non accessible"}")
                    append("IPv6 : ${ipv6 ?: "non accessible"}")
                    appendLine()
                    appendLine()
                    append("Connecte-toi ensuite au VPN et lance le test complet. Ces adresses servent uniquement de comparaison locale et ne sont pas enregistrées sur un serveur.")
                }
            }
        }
    }

    private fun runLeakDiagnostics() {
        detailsText.text = "Diagnostic avancé en cours : sorties IPv4/IPv6, DNS Android, DNS privé, proxy, VPN et verrouillage système…"
        catalogExecutor.execute {
            val ipv4Primary = try { fetchPublicIp("https://api.ipify.org") } catch (_: Exception) { null }
            val ipv4Secondary = try { fetchPublicIp("https://ifconfig.me/ip") } catch (_: Exception) { null }
            val ipv6 = try { fetchPublicIp("https://api6.ipify.org") } catch (_: Exception) { null }
            val dnsProbe = try { java.net.InetAddress.getAllByName("example.com").isNotEmpty() } catch (_: Exception) { false }
            val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = manager.activeNetwork
            val capabilities = network?.let { manager.getNetworkCapabilities(it) }
            val link = network?.let { manager.getLinkProperties(it) }
            val isVpn = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            val dnsServers = link?.dnsServers?.mapNotNull { it.hostAddress }?.distinct().orEmpty()
            val proxy = link?.httpProxy?.let { "${it.host ?: "?"}:${it.port}" } ?: "aucun proxy HTTP déclaré"
            val captivePortal = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) == true
            val metered = manager.isActiveNetworkMetered
            val alwaysOnPackage = Settings.Secure.getString(contentResolver, "always_on_vpn_app")
            val lockdown = Settings.Secure.getString(contentResolver, "always_on_vpn_lockdown") == "1"
            val ownLockdown = alwaysOnPackage == packageName && lockdown
            val privateDnsMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Settings.Global.getString(contentResolver, "private_dns_mode") ?: "non communiqué"
            } else "non disponible sur cette version Android"
            val privateDnsHost = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Settings.Global.getString(contentResolver, "private_dns_specifier").orEmpty()
            } else ""
            val ipv4Assessment = when {
                !isVpn -> "VPN Android non détecté : aucune garantie de tunnel"
                ipv4Primary == null -> "test IPv4 indisponible"
                baselineIpv4 == null -> "sortie mesurée ; enregistre une référence hors VPN pour comparer"
                ipv4Primary != baselineIpv4 -> "différente de la référence hors VPN"
                else -> "identique à la référence hors VPN : fuite possible ou tunnel non utilisé"
            }
            val ipv6Assessment = when {
                ipv6 == null && baselineIpv6 == null -> "aucune IPv6 publique détectée"
                ipv6 == null -> "IPv6 non joignable pendant le test ; compatible avec un blocage, sans le prouver"
                !isVpn -> "IPv6 accessible sans VPN Android détecté : exposition possible"
                baselineIpv6 != null && ipv6 == baselineIpv6 -> "ALERTE : même IPv6 que hors VPN"
                else -> "IPv6 publique accessible via le chemin réseau actuel ; routage à confirmer"
            }
            val report = buildString {
                appendLine("ÉTAT DE SÉCURITÉ")
                appendLine("Tunnel Android : ${if (isVpn) "détecté" else "NON détecté"}")
                appendLine("Kill switch système : ${if (ownLockdown) "activé" else "non activé / non confirmé"}")
                appendLine("Profil WireGuard chargé : ${if (controller.hasConfig()) "oui" else "non"}")
                appendLine("Service OpenVPN demandé : ${if (openVpnRequested) "oui" else "non"}")
                appendLine()
                appendLine("SORTIE IPv4")
                appendLine("ipify : ${ipv4Primary ?: "échec"}")
                appendLine("ifconfig.me : ${ipv4Secondary ?: "échec"}")
                appendLine("Comparaison : $ipv4Assessment")
                appendLine()
                appendLine("SORTIE IPv6")
                appendLine("Adresse : ${ipv6 ?: "non accessible"}")
                appendLine("Comparaison : $ipv6Assessment")
                appendLine()
                appendLine("DNS ET RÉSOLUTION")
                appendLine(if (dnsServers.isEmpty()) "DNS Android : non exposés" else "DNS Android :\n" + dnsServers.joinToString("\n"))
                appendLine("Résolution DNS example.com : ${if (dnsProbe) "fonctionnelle" else "échec"}")
                appendLine("DNS privé Android : $privateDnsMode${if (privateDnsHost.isNotBlank()) " ($privateDnsHost)" else ""}")
                appendLine("Une résolution réussie et les DNS déclarés ne prouvent pas l'absence de fuite DNS.")
                appendLine()
                appendLine("RÉSEAU")
                appendLine("Proxy HTTP : $proxy")
                appendLine("Réseau mesuré : ${if (metered) "facturé / limité" else "non limité selon Android"}")
                appendLine("Portail captif : ${if (captivePortal) "détecté" else "non détecté"}")
                appendLine()
                appendLine("CONCLUSION")
                append("Diagnostic indicatif. Une certification DNS/IPv6 exige un test spécialisé indépendant et des essais réels sur Wi-Fi et données mobiles.")
            }
            runOnUiThread {
                publicIpStatus = ipv4Primary ?: "non accessible"
                detailsText.text = report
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
        val vpn = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        val proxy = link?.httpProxy?.let { "${it.host}:${it.port}" } ?: "aucun"
        val captive = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
        val lockdownPackage = Settings.Secure.getString(contentResolver, "always_on_vpn_app")
        val lockdown = lockdownPackage == packageName &&
            Settings.Secure.getString(contentResolver, "always_on_vpn_lockdown") == "1"

        detailsText.text = buildString {
            appendLine("Transport : ${transports.joinToString(", ")}")
            appendLine("Accès Internet : ${if (internet) "oui" else "non"} • validé : ${if (validated) "oui" else "non"}")
            appendLine("VPN système : ${if (vpn) "détecté" else "absent"}")
            appendLine("Kill switch Android : ${if (lockdown) "actif" else "non activé"}")
            appendLine("Portail captif : ${if (captive) "détecté" else "non détecté"}")
            appendLine("Proxy HTTP : $proxy")
            appendLine("DNS déclarés :")
            append(dns)
            appendLine()
            append("IP publique : $publicIpStatus")
        }
        // Do not initialize the native WireGuard backend during diagnostics/startup.
    }

    private fun makeButton(label: String, color: Int, textColor: Int, action: () -> Unit) =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            minHeight = dp(52)
            setPadding(dp(18), dp(12), dp(18), dp(12))
            elevation = dp(2).toFloat()
            setOnClickListener { action() }
            background = rounded(color, 14)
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

    private fun rounded(color: Int, radiusDp: Int): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
