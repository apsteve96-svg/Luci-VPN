# Security and privacy requirements

- VPN use must be explicit, user-initiated, and preceded by Android's system consent.
- The app must not claim to be connected until the tunnel engine confirms the state.
- Tunnel private keys must be generated or provisioned securely, never embedded in the APK or repository.
- Backend endpoints must use HTTPS and authenticated, short-lived provisioning credentials.
- Do not collect browsing history or inspect app traffic beyond what is required for tunnel routing.
- Explain what network diagnostics collect, why they are needed, and whether any result leaves the device.
- Do not implement GPS, SIM, device-fingerprint, identity, or tax-data falsification.
- Country routing is a network feature, not proof of residence or monetization eligibility.
- Public IP and DNS test results must be timestamped and clearly attributed to their test provider.
- Secrets must be supplied through secure runtime configuration, never committed to Git.
