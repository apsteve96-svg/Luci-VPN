package com.lucivpn.app.vpn

import android.content.Context
import com.lucivpn.app.privacy.WireGuardDnsPolicy
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Owns the WireGuard userspace tunnel for this app process.
 * Configurations and private keys remain in memory; all backend mutations are
 * serialized so rapid connect/disconnect taps cannot race each other.
 */
class LuciVpnController(context: Context) {
    private val appContext = context.applicationContext
    private val backend = GoBackend(appContext)
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    @Volatile private var importedConfig: Config? = null
    @Volatile private var rawConfig: String? = null
    @Volatile private var trackerDnsFiltering = false
    @Volatile private var currentState: Tunnel.State = Tunnel.State.DOWN

    private val tunnel = object : Tunnel {
        override fun getName(): String = "luci-vpn"
        override fun onStateChange(newState: Tunnel.State) {
            currentState = newState
        }
    }

    @Synchronized
    fun importConfig(input: InputStream) {
        val bytes = input.use { stream ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                total += count
                require(total <= MAX_CONFIG_BYTES) { "Configuration trop volumineuse (maximum 1 Mio)." }
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
        require(bytes.isNotEmpty()) { "Configuration WireGuard vide." }
        val raw = String(bytes, Charsets.UTF_8)
        require(raw.isNotBlank()) { "Configuration WireGuard vide." }
        // Parse first; never replace a valid profile with a partially parsed one.
        val parsed = parseConfig(raw, trackerDnsFiltering)
        rawConfig = raw
        importedConfig = parsed
    }

    @Synchronized
    fun setTrackerDnsFiltering(enabled: Boolean) {
        val raw = rawConfig
        // Validate the transformed profile before committing the preference.
        val parsed = raw?.let { parseConfig(it, enabled) }
        trackerDnsFiltering = enabled
        if (parsed != null) importedConfig = parsed
    }

    private fun parseConfig(raw: String, filterDns: Boolean): Config {
        // DNS is always pinned and both IP families are full-tunnelled.
        // The switch only selects standard Quad9 or tracker-filtering AdGuard.
        val effective = WireGuardDnsPolicy.apply(raw, filterDns)
        return Config.parse(ByteArrayInputStream(effective.toByteArray(Charsets.UTF_8)))
    }

    fun hasConfig(): Boolean = importedConfig != null

    fun isConnected(): Boolean {
        val actualState = runCatching { backend.getState(tunnel) }.getOrDefault(currentState)
        currentState = actualState
        return actualState == Tunnel.State.UP
    }

    fun connect(onResult: (Result<Unit>) -> Unit) {
        val config = importedConfig
        if (config == null) {
            onResult(Result.failure(IllegalStateException("Importe d'abord une configuration WireGuard.")))
            return
        }
        executor.execute {
            val result = runCatching {
                backend.setState(tunnel, Tunnel.State.UP, config)
                val actualState = backend.getState(tunnel)
                currentState = actualState
                check(actualState == Tunnel.State.UP) {
                    "Le moteur WireGuard n'a pas confirmé l'état connecté."
                }
            }
            if (result.isFailure) {
                currentState = runCatching { backend.getState(tunnel) }.getOrDefault(Tunnel.State.DOWN)
            }
            onResult(result)
        }
    }

    fun disconnect(onResult: (Result<Unit>) -> Unit) {
        executor.execute {
            val result = runCatching {
                backend.setState(tunnel, Tunnel.State.DOWN, null)
                val actualState = backend.getState(tunnel)
                currentState = actualState
                check(actualState == Tunnel.State.DOWN) {
                    "Le moteur WireGuard n'a pas confirmé la déconnexion."
                }
            }
            if (result.isFailure) {
                currentState = runCatching { backend.getState(tunnel) }.getOrDefault(currentState)
            }
            onResult(result)
        }
    }

    companion object {
        private const val MAX_CONFIG_BYTES = 1024 * 1024
    }
}
