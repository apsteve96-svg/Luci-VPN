# Luci-VPN production roadmap

## Phase 0 — Repository and Android baseline
- [x] Native Android application structure
- [x] Network transport, validation, VPN transport, and DNS diagnostics
- [x] Android VPN service entry point
- [ ] Build on CI and verify on a physical Android device

## Phase 1 — Real VPN tunnel
- Integrate the official WireGuard Android tunnel library after dependency and license review.
- Implement Android VPN consent via `VpnService.prepare()`.
- Add authenticated server inventory and configuration provisioning.
- Protect private keys; never log or commit tunnel credentials.
- Implement foreground notification, reconnect behavior, kill-switch policy, and explicit disconnect.
- Verify IPv4/IPv6 routing, DNS routing, leak behavior, sleep/wake, and network switching on Android 13–16.

## Phase 2 — Network diagnostics
- Add HTTPS public-IP lookup with provider and timestamp.
- Add DNS leak tests and IPv6 route checks.
- Distinguish device-reported transport from externally observed exit location.
- Show clear test limitations and stale-result timestamps.

## Phase 3 — Country and creator access intelligence
- Maintain a source-backed country/program matrix for Meta and TikTok.
- Store source URL, checked date, territory, program, account requirements, payout requirements, and confidence.
- Clearly distinguish network reachability from residence, identity, tax, and platform eligibility.
- Do not automate account creation or bypass identity/residency checks.

## Phase 4 — Accounts, payments, and operations
- Add secure backend authentication and VPN entitlement management.
- Add subscription and payment integrations only after country/provider compliance review.
- Add crash reporting, privacy disclosures, support, and operational monitoring.

## Release gates
- Reproducible CI build.
- Security review of VPN key handling and backend APIs.
- Physical-device tests on supported Android versions.
- Google Play VPN disclosures and policy review.
- No release claims until the tunnel and leak tests pass.
