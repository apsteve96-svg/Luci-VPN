# Luci-VPN WireGuard server deployment

## First region

The initial region is **Paris, France (FR)**. This repository contains the reproducible server setup, but it does not create or pay for a VPS. Provision an Ubuntu 24.04 LTS VPS in a Paris region with a public IPv4 address and SSH access before running the playbook.

## Requirements

- Ubuntu Server 24.04 LTS
- A clean VPS with a static public IPv4 address
- SSH key access for an administrative user with sudo
- Ansible 2.15+ on the operator workstation
- UDP port 51820 reachable from the internet

Do not put SSH private keys, WireGuard private keys, or provider tokens in this repository.

## Deploy

1. Copy `inventory.ini.example` to `inventory.ini` and replace the example host/IP/user.
2. Copy `group_vars/all.yml.example` to `group_vars/all.yml` and set the real public IPv4 address. Keep these local files untracked.
3. Run:

```bash
ansible-playbook -i inventory.ini site.yml --ask-become-pass
```

The playbook installs WireGuard, enables IPv4 forwarding, configures a NAT-enabled `wg0` interface, opens UDP 51820 and enables the service at boot. It creates the server private key directly on the VPS with root-only permissions. The key is never printed by Ansible.

## Client provisioning

This bootstrap intentionally does not invent a client identity or publish a client configuration. The app must generate a client keypair locally; only the client public key should be sent to an authenticated provisioning service. The server then adds that peer and returns a configuration containing the server public key and endpoint. Never send a client private key to the server or commit a generated configuration.

## Verification

On the VPS:

```bash
sudo wg show
sudo systemctl status wg-quick@wg0
sudo ss -lunp | grep 51820
```

A running service alone does not prove that client traffic works. Validate handshake, DNS, IPv4 egress, IPv6 leak behavior, reconnect after network changes, and throughput from a physical Android device before advertising the region as available.

## Important

- This playbook is for a fresh Ubuntu 24.04 VPS. Review existing firewall rules before applying it to a server with other workloads.
- Keep SSH access restricted to trusted keys and provider firewall rules.
- Add IPv6 tunnel routing or explicitly block IPv6 inside the app before release; this initial server profile is IPv4-only.
- Monitor bandwidth, abuse reports, updates, and availability. A VPS provider and operating budget are required for a public VPN service.
