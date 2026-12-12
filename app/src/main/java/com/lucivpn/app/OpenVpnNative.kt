package com.lucivpn.app

import android.net.VpnService

/**
 * JNI interface to the source-built OpenVPN 3 Core.
 * Profiles and credentials are passed in memory and are never logged or persisted.
 */
object OpenVpnNative {
    init {
        System.loadLibrary("luci_openvpn")
    }

    external fun coreStatus(): String
    external fun runOpenVpn(service: VpnService, profile: String, useVpnGateCredentials: Boolean): String
    external fun stopOpenVpn()
}
