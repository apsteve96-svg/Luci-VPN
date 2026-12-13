# Luci-VPN Privacy Shield — Android sans root

## Implémentable sans root
- Android VPN consent and one active VPN per Android user/profile.
- Network rules only inside the currently active VPN tunnel implementation.
- Per-app routing only where the selected tunnel engine exposes Android's allowed/disallowed application controls.
- DNS filtering only when the selected tunnel routes DNS to a filtering resolver or implements filtering inside that same tunnel.
- Embedded private browser with third-party cookies disabled, Safe Browsing, HTTP(S)-only navigation, mixed-content blocking, and ephemeral browser data.
- System settings shortcuts and clear explanations for permissions.

## Android platform constraint
Android normally permits one active VpnService per user/profile. A standalone local filtering VPN cannot simply run alongside the existing WireGuard or OpenVPN tunnel. Whole-device filtering plus an upstream VPN must be integrated into the same tunnel data path or provided by the VPN server/resolver. Do not ship a competing second VPN service and claim both protections are active.

## Not promised
- Universal anti-fingerprinting for third-party apps.
- Universal GPS, SIM, identity, or Android-ID spoofing.
- Blocking every tracker: encrypted DNS, hard-coded IPs, first-party analytics, certificate pinning, and app-specific protocols can bypass domain lists.
- Anonymity or changes to third-party platform eligibility.

## Browser scope
The embedded browser filters a starter list of tracker domains, blocks third-party cookies, enables Android Safe Browsing, rejects mixed content, disables file/content access, and clears cookies, cache, history, form data, and Web Storage when the user chooses **Effacer et quitter**. It does not protect other installed apps.
