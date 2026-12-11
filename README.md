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

Imported configurations are held in process memory only. They are not persisted by Luci-VPN and private keys are never written to logs. Select a configuration issued by a VPN server you control or are authorized to use.

## Build

Requirements: JDK 17, Android SDK Platform 35, and Gradle 8.9.

```bash
gradle --no-daemon assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## Important limitations

This is a working WireGuard client integration with a read-only public relay catalogue; it is not yet a complete multi-protocol VPN service. Luci-VPN does not currently operate VPN exit servers or provision accounts. The VPN Gate directory is supplied by volunteer operators and its published ping/speed values are not independently verified by Luci-VPN. The current Android tunnel engine connects WireGuard profiles only; VPN Gate OpenVPN relays are listed for discovery but cannot yet be connected from the app. OpenVPN engine integration, per-relay tunnel verification, external IP checks, DNS leak tests, and physical-device verification remain in the roadmap.

A VPN changes the network route and public exit IP. It does not change a person's residence, identity, tax status, or platform eligibility.

## Security

- Never commit private keys, VPN credentials, API tokens, or signing keys.
- Use HTTPS and authenticated short-lived credentials for future server provisioning.
- Always obtain Android's VPN consent through `VpnService.prepare()`.
- Do not claim a tunnel is active until WireGuard reports the state change.
- Keep creator-program eligibility guidance separate from network-location diagnostics.
- VPN Gate is a volunteer relay service. Its official anti-abuse policy describes connection logs retained for at least three months and packet-header logs retained by relay operators for at least two weeks. Do not treat these relays as anonymous or suitable for sensitive traffic.

## License

All rights reserved for Luci-VPN application code. The embedded WireGuard tunnel library is Apache-2.0 licensed.
