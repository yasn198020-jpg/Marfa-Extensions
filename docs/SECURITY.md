# Security and trust

## Trust model

A public catalog is a distribution index, not proof that an extension is safe. Every package is untrusted until its identity, compatibility and integrity are checked.

## Required safeguards

- HTTPS for catalog and release downloads.
- Immutable, versioned release assets; do not install from mutable branch URLs.
- SHA-256 verification before handing a package to Android's installer.
- Verify package ID and signing certificate against the extension's declared/pinned identity policy.
- Explicit user approval for installation, updates and sensitive capabilities.
- Per-extension capability allowlist and revocation.
- Never expose MQTT passwords, tokens, private keys or unrestricted broker access to extensions.
- Validate all IPC input; enforce size limits, timeouts and rate limits.
- Do not execute downloaded scripts or load downloaded code into the Marfa process.
- Keep catalog parsing and download failures isolated from core application startup.
- Log extension ID, version and error category without logging secrets or private payloads.

## Updates and rollback

An update must be downloaded and verified before the currently working extension is replaced. Preserve the previous known-good version where the Android package manager and available storage permit rollback. Never silently downgrade or replace a package with a different signing identity.

## User controls

The user can inspect requested capabilities, disable an extension, revoke grants and uninstall it. Removing an extension must not delete core Marfa data.

## Open security decisions

Before release, define certificate pinning/rotation, catalog authenticity/signing, release ownership, rollback retention and the exact Android 5.1.1 installation experience. SHA-256 detects corruption or mismatch against catalog metadata but does not independently authenticate a maliciously modified catalog.
