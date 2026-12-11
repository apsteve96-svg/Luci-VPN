# Luci-VPN

Luci-VPN is an Android-first network privacy and creator-access diagnostics app. The initial release establishes a native Android foundation, clear network diagnostics, and a secure path toward a WireGuard-based VPN client.

## Product priorities

1. Reliable VPN connectivity with explicit user consent and transparent connection status.
2. IP, DNS, and Android network diagnostics to identify connectivity problems and leaks.
3. Country/program availability research for creator monetization, based on current official platform rules.
4. Payment-readiness guidance that distinguishes technical connectivity from legal eligibility, identity, residence, tax, and payout requirements.

A VPN changes the network route and public exit IP. It does not change a person's residence, identity, tax status, or platform eligibility. Luci-VPN does not falsify GPS, SIM identity, device fingerprints, identity documents, or tax/payment details.

## Repository layout

- `app/`: native Android application.
- `docs/`: architecture, security, and release notes.
- `.github/workflows/`: Android build verification.

## Build

Requirements: JDK 17, Android SDK Platform 35, and Gradle 8.9.

```bash
gradle assembleDebug
```

Install the generated APK from `app/build/outputs/apk/debug/app-debug.apk`.

## Current implementation status

The first commit is a buildable native Android foundation with an on-device network diagnostics screen and the Android VPN service declaration. It is not yet a production VPN service: a secure tunnel requires a reviewed WireGuard integration, authenticated server provisioning, key lifecycle management, and end-to-end device testing before release.

## Security

- Never commit private keys, VPN credentials, API tokens, signing keys, or user data.
- VPN configuration must be obtained through an authenticated backend and stored securely.
- Always request Android's VPN consent through `VpnService.prepare()`.
- Do not claim a connection is active until the tunnel reports a verified connected state.
- Keep platform eligibility guidance separate from network-location diagnostics.

## License

All rights reserved until a license is selected.
