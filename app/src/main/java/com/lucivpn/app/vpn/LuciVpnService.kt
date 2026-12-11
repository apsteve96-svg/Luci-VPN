package com.lucivpn.app.vpn

import android.content.Intent
import android.net.VpnService

/**
 * Android VPN entry point.
 *
 * The tunnel is intentionally not started until the reviewed WireGuard engine,
 * authenticated configuration provisioning, and consent/foreground lifecycle
 * are implemented and tested. Never present this service as a connected VPN.
 */
class LuciVpnService : VpnService() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        stopSelf(startId)
        return START_NOT_STICKY
    }
}
