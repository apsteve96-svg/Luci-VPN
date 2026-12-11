package com.lucivpn.app.vpn

import android.content.Context
import com.lucivpn.app.R
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import java.io.InputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Process-scoped WireGuard controller.
 *
 * Configurations are parsed from a user-selected document and kept in memory only.
 * No private key or imported configuration is written to app storage or logs.
 */
class LuciVpnController(context: Context) {
    private val appContext = context.applicationContext
    private val backend = GoBackend(appContext)
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()

    @Volatile
    private var importedConfig: Config? = null

    @Volatile
    private var currentState: Tunnel.State = Tunnel.State.DOWN

    private val tunnel = object : Tunnel {
        override fun getName(): String = "luci-vpn"

        override fun onStateChange(newState: Tunnel.State) {
            currentState = newState
        }
    }

    fun importConfig(input: InputStream) {
        input.use { stream ->
            importedConfig = Config.parse(stream)
        }
    }

    fun hasConfig(): Boolean = importedConfig != null

    fun isConnected(): Boolean = currentState == Tunnel.State.UP

    fun connect(onResult: (Result<Unit>) -> Unit) {
        val config = importedConfig
        if (config == null) {
            onResult(Result.failure(IllegalStateException("Importe d'abord une configuration WireGuard.")))
            return
        }

        executor.execute {
            try {
                backend.setState(tunnel, Tunnel.State.UP, config)
                currentState = backend.getState(tunnel)
                onResult(Result.success(Unit))
            } catch (error: Exception) {
                currentState = Tunnel.State.DOWN
                onResult(Result.failure(error))
            }
        }
    }

    fun disconnect(onResult: (Result<Unit>) -> Unit) {
        executor.execute {
            try {
                backend.setState(tunnel, Tunnel.State.DOWN, null)
                currentState = Tunnel.State.DOWN
                onResult(Result.success(Unit))
            } catch (error: Exception) {
                onResult(Result.failure(error))
            }
        }
    }

    fun close() {
        executor.shutdown()
    }
}
