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
