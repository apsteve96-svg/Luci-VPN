package com.lucivpn.app

/**
 * JNI entry point for the source-built OpenVPN 3 Core bridge.
 *
 * The native library is built from source by the Android CI workflow for each
 * supported Android ABI and is packaged from app/src/main/jniLibs.
 */
object OpenVpnNative {
    init {
        System.loadLibrary("luci_openvpn")
    }

    external fun coreStatus(): String
}
