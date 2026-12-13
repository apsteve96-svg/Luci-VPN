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

/** WireGuard controller. Config and private keys stay in memory only. */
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
  override fun onStateChange(newState: Tunnel.State) { currentState = newState }
 }
 fun importConfig(input: InputStream) {
  val raw = input.bufferedReader(Charsets.UTF_8).use { it.readText() }
  require(raw.isNotBlank()) { "Configuration WireGuard vide." }
  rawConfig = raw
  importedConfig = parseCurrentConfig(raw)
 }
 fun setTrackerDnsFiltering(enabled: Boolean) {
  trackerDnsFiltering = enabled
  val raw = rawConfig ?: return
  importedConfig = parseCurrentConfig(raw)
 }
 private fun parseCurrentConfig(raw: String): Config {
  val effective = if (trackerDnsFiltering) WireGuardDnsPolicy.apply(raw) else raw
  return Config.parse(ByteArrayInputStream(effective.toByteArray(Charsets.UTF_8)))
 }
 fun hasConfig(): Boolean = importedConfig != null
 fun isConnected(): Boolean = currentState == Tunnel.State.UP
 fun connect(onResult: (Result<Unit>) -> Unit) {
  val config = importedConfig
  if (config == null) { onResult(Result.failure(IllegalStateException("Importe d'abord une configuration WireGuard."))); return }
  executor.execute {
   try { backend.setState(tunnel, Tunnel.State.UP, config); currentState = backend.getState(tunnel); onResult(Result.success(Unit)) }
   catch (error: Exception) { currentState = Tunnel.State.DOWN; onResult(Result.failure(error)) }
  }
 }
 fun disconnect(onResult: (Result<Unit>) -> Unit) {
  executor.execute {
   try { backend.setState(tunnel, Tunnel.State.DOWN, null); currentState = Tunnel.State.DOWN; onResult(Result.success(Unit)) }
   catch (error: Exception) { onResult(Result.failure(error)) }
  }
 }
 fun close() { executor.shutdown() }
}
