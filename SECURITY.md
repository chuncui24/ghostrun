# Security Policy

## Supported Versions

Only the latest release on `main` receives security updates.

## Reporting a Vulnerability

Please **do not** report security vulnerabilities through public GitHub Issues, Discussions, or Pull Requests.

Instead, report them privately via **GitHub Security Advisories** (`Security` -> `Advisories` -> `New draft security advisory` on this repository).

When reporting, please include:
- Affected component (`app`, `editor`, or `core`) and version / commit hash
- Steps to reproduce or proof-of-concept
- Potential impact (e.g., privilege/scope bypass, local HTTP access, credential exposure)

## Security Architecture & Boundaries

- **Desktop Editor (`editor`)**: The local HTTP API and static UI server bind strictly to loopback (`127.0.0.1`), enforce loopback `Host` and `Origin`/`Referer`/`Sec-Fetch-Site` checks, and require a per-process bearer token (`X-GhostRun-Token`) on API and config routes.
- **Android / LSPosed IPC (`app`)**: `StepProvider` enforces caller UID/authorization checks so only user-authorized target apps can read live simulation state, and `libxposed` `RemotePreferences` is used instead of global system settings for sensitive runtime data.
- **Credentials & Keys**: Signing keystores (`keystore/`, `*.jks`), `local.properties`, and AMap Web keys are never committed to Git or bundled into release archives. Self-builders and fork maintainers must supply their own keystore and AMap Web keys.

### Known boundaries (documented, not vulnerabilities)

These are deliberate design trade-offs. They are listed so reports about them can be triaged quickly.

- **LAN pairing uses cleartext HTTP on port 8790.** The phone connects to a user-entered LAN address such as `http://192.168.x.x:8790/api/*`. Android forbids cleartext by default and the pairing address cannot be enumerated as a domain allowlist, so `app/src/main/res/xml/network_security_config.xml` sets `cleartextTrafficPermitted="true"` in `base-config`. The exposure is scoped by: external requests (AMap JS API, tiles) still go through HTTPS; the desktop side requires a sync token plus a 6-digit PIN; unpaired callers can only reach `/api/info`. Traffic on a hostile LAN can still be observed or tampered with — pair only on networks you trust. Tightening this would mean self-signed TLS with certificate pinning at pairing time.
- **`Settings.Global` fallback when no `XposedService` is bound.** Simulation state is normally published through `libxposed` `RemotePreferences`, which is scoped to authorized modules. When the Xposed service is not bound, the app falls back to writing a serialized state string to `Settings.Global` (throttled, requires `WRITE_SECURE_SETTINGS`). That key is readable by other privileged system components. It is a compatibility fallback, not the primary channel; once `RemotePreferences` succeeds, leftover `Settings.Global` entries are cleared.
- **Historical `ghostrun.jks` in Git history.** A development-era keystore entered the repository history before the project went public. It is treated as compromised and retired: all releases are signed with a newly generated key, and the old keystore is not a valid finding for any current release. History is intentionally not rewritten because packages are distributed only from this repository's Releases.

### Out of scope

- Issues requiring root or a compromised OS image, or that assume the user has already granted the module full scope.
- Weak default signing passwords (`ghostrun`) in `local.properties.example` — these are development placeholders; release signing requires your own keystore.
