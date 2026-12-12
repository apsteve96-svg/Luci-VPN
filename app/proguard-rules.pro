# JNI method names must remain stable for the Rust OpenVPN bridge.
-keep class com.lucivpn.app.OpenVpnNative {
    *;
}

# Keep the official WireGuard backend service and its entry points.
-keep class com.wireguard.android.backend.GoBackend$VpnService { *; }
