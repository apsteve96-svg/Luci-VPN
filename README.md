# Luci-VPN

Luci-VPN is an Android-first VPN client and creator-access diagnostics platform.

## Current Android client

The app now embeds the official WireGuard Android tunnel library and supports:
- Importing a user-provided WireGuard `.conf` file through Android's document picker.
- Parsing the configuration with WireGuard's maintained parser.
- Requesting the system VPN consent dialog.
- Starting and stopping a WireGuard userspace tunnel through the official GoBackend.
- Inspecting Android's active network transport and configured DNS servers.
- Loading the live public OpenVPN relay directory from the official VPN Gate CSV API over HTTPS.
- Displaying relay country, host, IP address, and upstream-reported ping, speed, and session count.
- Packaging the source-built OpenVPN 3 Core native library for ARM64 and ARMv7 Android devices.
- Running OpenVPN 3 Core sessions inside a dedicated Android `VpnService` foreground service.
- Importing in-memory `.ovpn` profiles, routing IPv4/IPv6 and DNS through Android's TUN builder, and protecting the OpenVPN transport socket with `VpnService.protect(fd)`.
- Stopping the native OpenVPN session through its thread-safe Core control handle.
- Running the OpenVPN 3 native crypto self-test from the Android app.
- JVM unit tests for VPN Gate CSV parsing, malformed profiles, sorting, and duplicate relays.

Imported configurations are held in process memory only. They are not persisted by Luci-VPN and private keys are never written to logs. Select a configuration issued by a VPN server you control or are authorized to use.

## Build

Requirements: JDK 17, Android SDK Platform 35, Android NDK 27.2, Rust 1.89+, `cargo-ndk`, CMake, Clang/libclang, and Gradle 8.9.

```bash
cargo ndk -t arm64-v8a -t armeabi-v7a -o app/src/main/jniLibs build --release --manifest-path native/openvpn-bridge/Cargo.toml
gradle --no-daemon testDebugUnitTest assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## Important limitations

This is a working WireGuard client integration with a read-only public relay catalogue; it is not yet a complete multi-protocol VPN service. Luci-VPN does not currently operate VPN exit servers or provision accounts. The VPN Gate directory is supplied by volunteer operators and its published ping/speed values are not independently verified by Luci-VPN. The OpenVPN 3 Core library is built from source and packaged for ARM64/ARMv7. The Android adapter implements the Core `TunBuilder` and socket-protection callbacks through a dedicated foreground `VpnService`; imported `.ovpn` profiles can be passed to Core in memory and stopped through the native control handle. VPN Gate relays are still discovery-only: the app does not yet transform VPN Gate's published OpenVPN profiles into selectable one-tap sessions. Per-relay tunnel verification, external IP checks, DNS leak tests, and physical-device verification remain in the roadmap.

A VPN changes the network route and public exit IP. It does not change a person's residence, identity, tax status, or platform eligibility.

## Security

- Never commit private keys, VPN credentials, API tokens, or signing keys.
- Use HTTPS and authenticated short-lived credentials for future server provisioning.
- Always obtain Android's VPN consent through `VpnService.prepare()`.
- Do not claim a tunnel is active until the active protocol engine reports the state change.
- OpenVPN 3 Rust bindings and native Core are MPL-2.0; retain their notices and provide source for modifications to MPL-covered files when distributing the app.
- Keep creator-program eligibility guidance separate from network-location diagnostics.
- VPN Gate is a volunteer relay service. Its official anti-abuse policy describes connection logs retained for at least three months and packet-header logs retained by relay operators for at least two weeks. Do not treat these relays as anonymous or suitable for sensitive traffic.

## License

All rights reserved for Luci-VPN application code. The embedded WireGuard tunnel library is Apache-2.0 licensed.
