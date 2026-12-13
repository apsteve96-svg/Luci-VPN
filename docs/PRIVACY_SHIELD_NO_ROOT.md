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


## Optional system-wide DNS tracker filtering

When the user enables **Filtrage DNS des traqueurs**, the imported WireGuard profile is modified in memory only:
- Interface DNS is set to AdGuard public DNS IPv4 (94.140.14.14 and 94.140.15.15).
- Explicit /32 routes are added to the first peer so those DNS requests use the tunnel, including split-tunnel profiles.
- The OpenVPN 3 Android adapter replaces pushed DNS servers with the same resolver pair and adds matching routes while the option is enabled.

This sends DNS queries to AdGuard's public resolver, which can filter known ad/tracker domains. The resolver is a third-party service; DNS queries are visible to that provider. The feature is optional and disabled by default. A change applies on the next tunnel connection, not retroactively to an already-running tunnel.

Limitations: apps using their own DNS-over-HTTPS/DNS-over-TLS, hard-coded IP addresses, first-party analytics, or other custom transports may bypass DNS filtering. This is DNS-level tracking reduction, not app-level anti-fingerprinting and not a guarantee that every tracker is blocked. The embedded browser has its own separate request filter.
