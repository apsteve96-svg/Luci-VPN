# Luci-VPN

Luci-VPN is an Android-first VPN client and creator-access diagnostics platform.

## Current Android client

The app now embeds the official WireGuard Android tunnel library and supports:
- Importing a user-provided WireGuard `.conf` file through Android's document picker.
- Parsing the configuration with WireGuard's maintained parser.
- Requesting the system VPN consent dialog.
- Starting and stopping a WireGuard userspace tunnel through the official GoBackend, with the backend's reported UP/DOWN state checked before showing success.
- Rejecting empty, invalid, or oversized WireGuard profiles (maximum 1 MiB); failed imports do not replace a previously valid in-memory profile.
- Forcing full-tunnel IPv4 and IPv6 routes for WireGuard, with DNS resolver host routes through the WireGuard peer.
- Using Quad9 DNS by default and optional AdGuard DNS filtering for both IPv4 and IPv6.
- Adding OpenVPN full-tunnel IPv4/IPv6 routes and pinned DNS resolver routes at TUN creation.
- Providing a shortcut and live status for Android Always-on VPN + “Block connections without VPN” lockdown.
- Inspecting Android's active network transport, configured DNS servers, HTTP proxy, captive-portal state, and system lockdown status.
- Running an on-demand advanced diagnostic with two independent IPv4 exit-IP endpoints, an IPv6 endpoint, a DNS resolution probe, Android Private DNS mode, and before/after IP comparison when the user records a baseline.
- Performing a local static security audit of imported OpenVPN profiles: client/remote directives, server-certificate role verification, credential-cache setting, TLS minimum, legacy ciphers, and compression warnings.
- Loading the live public OpenVPN relay directory from the official VPN Gate CSV API over HTTPS.
- Selecting a country from the live relay catalogue and choosing an individual relay in that country.
- Connecting directly to the selected VPN Gate relay through the OpenVPN 3 Android service, using the public `vpn` / `vpn` credentials only when the profile requests username/password authentication.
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

WireGuard and OpenVPN are separate connection engines. WireGuard requires a valid .conf profile issued by a VPN server you control or are authorized to use; Luci-VPN does not provision, host, or promise free WireGuard servers. The profile is parsed and passed to the official GoBackend only after Android VPN consent. The UI reports success only after GoBackend reports the tunnel UP, and reports disconnection only after DOWN is confirmed.

The OpenVPN catalogue is a separate option: it loads volunteer relays from the official VPN Gate directory. Selecting a relay loads its OpenVPN profile in memory and starts the Android OpenVPN 3 service after system consent. VPN Gate relays are operated by volunteers, can disappear or refuse connections, and their published ping/speed values are not independently verified by Luci-VPN. Luci-VPN does not operate these exit servers or guarantee their availability.

Android kill switch: Luci-VPN opens the system VPN settings and reads the reported Always-on/lockdown status. The user must select Luci-VPN as the always-on VPN and manually enable “Block connections without VPN”; Android does not allow an ordinary VPN app to silently enable system lockdown. If enabled, Android blocks network access outside the VPN even while the tunnel is unavailable. Do not enable lockdown until a working VPN profile has been imported and tested.

DNS protection: Quad9 is the default resolver; enabling tracker filtering selects AdGuard DNS. The resolver addresses are explicitly routed through each tunnel. Apps that use their own encrypted DNS, a separate VPN, or hard-coded proxy can bypass the system resolver policy. The advanced diagnostic reports Android's DNS configuration and confirms that a DNS lookup works; it cannot by itself prove that no DNS query leaked to another resolver.

OpenVPN profile audit: import is rejected when the profile lacks a client declaration or a remote server. Missing `remote-cert-tls server`, missing `auth-nocache`, old ciphers, legacy compression, and an unspecified TLS minimum are reported as warnings, not silently rewritten. This is a static text review; it does not prove the negotiated TLS/cipher suite or replace server-certificate validation by OpenVPN 3.

IPv6 protection: both engines add full-tunnel IPv4 and IPv6 routes. If a remote VPN server does not support forwarding IPv6, IPv6 traffic may be unavailable rather than falling back to the local network. OpenVPN profiles requesting explicit route exclusions are rejected because they could bypass the full tunnel. This still needs physical-device leak testing.

A successful CI build is not proof of a working live VPN. Real-device tunnel tests, public-IP verification, DNS/IPv6 leak tests, Android lockdown tests, reconnection tests, and tests across Wi-Fi/mobile networks are still required before calling this release production-verified.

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
