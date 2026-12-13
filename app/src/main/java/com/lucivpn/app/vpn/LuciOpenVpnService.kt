package com.lucivpn.app.vpn

import com.lucivpn.app.OpenVpnNative
import com.lucivpn.app.privacy.PrivacyShieldPreferences
import com.lucivpn.app.privacy.WireGuardDnsPolicy

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.net.IpPrefix
import androidx.core.app.NotificationCompat
import java.net.InetAddress
import java.util.concurrent.Executors

/**
 * OpenVPN 3 platform adapter. OpenVPN Core calls the native* methods from its
 * connection thread; all VpnService.Builder operations are serialized here.
 */
class LuciOpenVpnService : VpnService() {
    @Volatile private var tunnelBuilder: Builder? = null
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var running = false
    @Volatile private var stopRequested = false
    @Volatile private var engineErrorDetail: String? = null
    @Volatile private var privacyDnsApplied = false
    @Volatile private var fullTunnelRoutesApplied = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopRequested = true
                publishState(STATE_STOPPING, "Arrêt demandé")
                OpenVpnNative.stopOpenVpn()
                return START_NOT_STICKY
            }
            ACTION_CONNECT -> {
                val profile = intent.getStringExtra(EXTRA_PROFILE)
                if (profile.isNullOrBlank()) {
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                if (running) return START_NOT_STICKY
                stopRequested = false
                engineErrorDetail = null
                running = true
                publishState(STATE_CONNECTING, "Initialisation du moteur")
                startForeground(NOTIFICATION_ID, notification("Préparation du tunnel OpenVPN…"))
                worker.execute {
                    val result = try {
                        if (stopRequested) "SESSION_ENDED: Arrêt demandé avant le démarrage."
                        else OpenVpnNative.runOpenVpn(this, profile, intent.getBooleanExtra(EXTRA_VPNGATE_CREDENTIALS, false))
                    } catch (error: Throwable) {
                        "ERROR: ${error.localizedMessage ?: error.javaClass.simpleName}"
                    }
                    running = false
                    val eventError = engineErrorDetail
                    val failed = (result.startsWith("ERROR:") || eventError != null) && !stopRequested
                    val detail = (eventError ?: result.removePrefix("ERROR:").removePrefix("SESSION_ENDED:").trim()).take(180)
                    val finalState = if (failed) STATE_ERROR else STATE_DISCONNECTED
                    publishState(finalState, detail.ifBlank { "Tunnel arrêté." })
                    updateNotification(if (failed) "Échec : $detail" else "Déconnecté")
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                }
            }
        }
        return START_NOT_STICKY
    }

    @Synchronized fun nativeNewTunnel(): Boolean {
        return try {
            privacyDnsApplied = false
            fullTunnelRoutesApplied = false
            val builder = Builder().setSession("Luci-VPN • OpenVPN")
            // Fail closed for both IP families: IPv6 must never fall back to
            // the physical Wi-Fi/mobile network when the profile is IPv4-only.
            builder.addRoute("0.0.0.0", 0)
            builder.addRoute("::", 0)
            applyProtectedDns(builder)
            tunnelBuilder = builder
            fullTunnelRoutesApplied = true
            true
        } catch (_: Exception) { false }
    }

    fun nativeSetLayer(layer: Int): Boolean = layer == 3

    fun nativeSetRemoteAddress(address: String, ipv6: Boolean): Boolean =
        address.isNotBlank()

    @Synchronized fun nativeAddAddress(address: String, prefix: Int, gateway: String, ipv6: Boolean, net30: Boolean): Boolean {
        return try {
            val b = tunnelBuilder ?: return false
            b.addAddress(address, prefix)
            true
        } catch (_: Exception) { false }
    }

    @Synchronized fun nativeRerouteGateway(ipv4: Boolean, ipv6: Boolean, flags: Int): Boolean {
        return try {
            val b = tunnelBuilder ?: return false
            // The two default routes are installed before OpenVPN Core applies
            // profile routes. Do not let an IPv4-only profile leak IPv6.
            if (!fullTunnelRoutesApplied) {
                b.addRoute("0.0.0.0", 0)
                b.addRoute("::", 0)
                fullTunnelRoutesApplied = true
            }
            true
        } catch (_: Exception) { false }
    }

    @Synchronized fun nativeAddRoute(address: String, prefix: Int, metric: Int, ipv6: Boolean): Boolean {
        return try {
            tunnelBuilder?.addRoute(address, prefix) != null
        } catch (_: Exception) { false }
    }

    @Synchronized fun nativeExcludeRoute(address: String, prefix: Int, metric: Int, ipv6: Boolean): Boolean {
        return try {
            val builder = tunnelBuilder ?: return false
            // Never allow a profile to exclude either default route from the VPN.
            if (prefix == 0 && (address == "0.0.0.0" || address == "::")) return false
            if (Build.VERSION.SDK_INT >= 33) {
                builder.excludeRoute(IpPrefix(InetAddress.getByName(address), prefix))
                true
            } else {
                // Android < 13 cannot express this exclusion reliably. Refuse
                // instead of claiming success and silently risking a leak.
                false
            }
        } catch (_: Exception) { false }
    }

    @Synchronized private fun applyProtectedDns(builder: Builder) {
        val servers = if (PrivacyShieldPreferences.trackerDnsEnabled(this)) {
            listOf(
                WireGuardDnsPolicy.FILTER_DNS_IPV4,
                WireGuardDnsPolicy.FILTER_DNS_BACKUP_IPV4,
                WireGuardDnsPolicy.FILTER_DNS_IPV6,
                WireGuardDnsPolicy.FILTER_DNS_BACKUP_IPV6
            )
        } else {
            listOf(
                WireGuardDnsPolicy.QUAD9_PRIMARY_IPV4,
                WireGuardDnsPolicy.QUAD9_SECONDARY_IPV4,
                WireGuardDnsPolicy.QUAD9_PRIMARY_IPV6,
                WireGuardDnsPolicy.QUAD9_SECONDARY_IPV6
            )
        }
        servers.forEach { address ->
            val ipv6 = address.contains(":")
            builder.addRoute(address, if (ipv6) 128 else 32)
            builder.addDnsServer(address)
        }
        privacyDnsApplied = true
    }

    @Synchronized fun nativeSetDnsServer(address: String): Boolean {
        // Ignore pushed/profile DNS: only the protected resolvers installed
        // when creating the TUN are allowed, and each has an explicit tunnel route.
        return tunnelBuilder != null && privacyDnsApplied
    }

    @Synchronized fun nativeSetMtu(mtu: Int): Boolean {
        return try {
            if (mtu in 576..9000) tunnelBuilder?.setMtu(mtu) != null else false
        } catch (_: Exception) { false }
    }

    @Synchronized fun nativeSetSessionName(name: String): Boolean {
        return try {
            tunnelBuilder?.setSession(name.take(64)) != null
        } catch (_: Exception) { false }
    }

    @Synchronized fun nativeSetAllowFamily(family: Int, allow: Boolean): Boolean {
        return try {
            val builder = tunnelBuilder ?: return false
            // Do not call Builder.allowFamily(): Android documents that it
            // can release an otherwise unrouted family to the physical network.
            // Both families already have explicit full-tunnel routes.
            (family == 2 || family == 10) && fullTunnelRoutesApplied
        } catch (_: Exception) { false }
    }

    fun nativeSetAllowLocalDns(allow: Boolean): Boolean {
        // Android VpnService routes app DNS through this TUN; local DNS bypass
        // is not enabled by Luci-VPN.
        return true
    }

    @Synchronized fun nativeEstablish(): Int {
        return try {
            val descriptor = tunnelBuilder?.establish() ?: return -1
            tunnelBuilder = null
            descriptor.detachFd()
        } catch (_: Exception) { -1 }
    }

    @Synchronized fun nativeTeardown(disconnect: Boolean) {
        tunnelBuilder = null
    }

    fun nativeProtect(fd: Int): Boolean = protect(fd)

    fun nativeOnOpenVpnEvent(eventName: String) {
        val normalized = eventName.uppercase(java.util.Locale.ROOT)
        val state = when {
            normalized.contains("CONNECTED") && !normalized.contains("DISCONNECTED") -> STATE_CONNECTED
            normalized.contains("RECONNECT") || normalized.contains("CONNECTING") || normalized.contains("WAIT") || normalized.contains("AUTH_PENDING") -> STATE_CONNECTING
            normalized.contains("AUTH_FAILED") || normalized.contains("ERROR") -> {
                engineErrorDetail = eventName
                STATE_ERROR
            }
            normalized.contains("DISCONNECTED") || normalized.contains("EXITING") -> STATE_DISCONNECTED
            else -> null
        }
        if (state != null) publishState(state, eventName.take(140))
        updateNotification("OpenVPN : ${eventName.take(100)}")
    }

    private fun publishState(state: String, detail: String) {
        getSharedPreferences(STATE_PREFS, MODE_PRIVATE).edit()
            .putString(PREF_STATE, state)
            .putString(PREF_DETAIL, detail)
            .putBoolean(PREF_RUNNING, running)
            .apply()
        sendBroadcast(Intent(ACTION_STATE_CHANGED).setPackage(packageName).apply {
            putExtra(EXTRA_STATE, state)
            putExtra(EXTRA_DETAIL, detail)
            putExtra(EXTRA_RUNNING, running)
        })
    }

    override fun onRevoke() {
        stopRequested = true
        running = false
        publishState(STATE_DISCONNECTED, "Autorisation VPN Android révoquée.")
        OpenVpnNative.stopOpenVpn()
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        OpenVpnNative.stopOpenVpn()
        worker.shutdown()
        tunnelBuilder = null
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Luci-VPN", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun notification(message: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle("Luci-VPN • OpenVPN")
            .setContentText(message)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, notification(message))
    }

    companion object {
        const val ACTION_CONNECT = "com.lucivpn.app.OPENVPN_CONNECT"
        const val ACTION_STOP = "com.lucivpn.app.OPENVPN_STOP"
        const val EXTRA_PROFILE = "openvpn_profile"
        const val EXTRA_VPNGATE_CREDENTIALS = "vpngate_credentials"
        private const val CHANNEL_ID = "luci_openvpn"
        private const val NOTIFICATION_ID = 4207
        const val ACTION_STATE_CHANGED = "com.lucivpn.app.OPENVPN_STATE_CHANGED"
        const val STATE_PREFS = "openvpn_runtime_state"
        const val PREF_STATE = "state"
        const val PREF_DETAIL = "detail"
        const val PREF_RUNNING = "running"
        const val EXTRA_STATE = "state"
        const val EXTRA_DETAIL = "detail"
        const val EXTRA_RUNNING = "running"
        const val STATE_CONNECTED = "connected"
        const val STATE_CONNECTING = "connecting"
        const val STATE_STOPPING = "stopping"
        const val STATE_DISCONNECTED = "disconnected"
        const val STATE_ERROR = "error"
    }
}