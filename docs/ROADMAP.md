# Luci-VPN production roadmap

## Phase 0 — Android foundation
- [x] Native Android application structure
- [x] Network transport, validation, VPN transport, and DNS diagnostics
- [x] Automated Android debug-build workflow

## Phase 1 — WireGuard client foundation
- [x] Integrate the official WireGuard Android tunnel library from Maven Central.
- [x] Request Android VPN consent before activating a tunnel.
- [x] Import and parse a user-provided WireGuard .conf file.
- [x] Connect and disconnect through the official GoBackend.
- [x] Keep imported tunnel configuration in memory only; do not log private keys.
- [x] Add automated VPN Gate catalog parser tests and run them in CI.
- [ ] Complete a clean CI run with Rust 1.89 and resolve any remaining native build issues.
- [ ] Test real tunnel establishment and traffic routing on a physical Android device.
- [ ] Implement secure backend provisioning and a managed server inventory.

## Phase 2 — Production VPN operations
- [ ] Server health checks, capacity monitoring, region selection, and failover.
- [ ] Authenticated short-lived configuration delivery.
- [ ] Encrypted key lifecycle and rotation; no keys in source control.
- [ ] Connection recovery, Android lifecycle handling, and foreground/notification review.
- [ ] IPv4/IPv6 and DNS leak testing, including network switching and sleep/wake.
- [ ] Privacy policy, in-app VPN disclosure, support and incident response.

## Phase 3 — Network diagnostics
- [ ] HTTPS public-IP lookup with provider and timestamp.
- [ ] DNS leak tests and IPv6 route checks.
- [ ] Distinguish device-reported transport from externally observed exit location.
- [ ] Show test limitations and stale-result timestamps.

## Phase 4 — Creator access intelligence
- [ ] Maintain source-backed country/program matrices for Meta and TikTok.
- [ ] Store source URL, checked date, territory, program, account requirements, payout requirements, and confidence.
- [ ] Distinguish network reachability from residence, identity, tax, and platform eligibility.

## Release gates
- Reproducible CI build and signed release pipeline.
- Security review of VPN key handling and backend APIs.
- Physical-device tests on supported Android versions.
- Google Play VPN disclosures and policy review.
- No release claims until tunnel, routing, reconnect, and leak tests pass.
