# Architecture

Status: initial architecture proposal. This document is the design baseline, not an implementation claim.

## Components

1. **Marfa host** — the existing Android application. It owns application lifecycle, voice recognition, scenarios, MQTT, device registry/state and user settings.
2. **Extension catalog** — a versioned JSON index hosted in this repository. It describes available extensions and points to immutable release assets.
3. **Extension package** — an independently versioned optional component. It owns only its feature-specific UI and logic.
4. **Host integration contract** — a narrow, versioned interface through which an extension can request approved host capabilities.

## Boundary

Extensions must not copy or replace Marfa's voice, scenario, MQTT or device-state subsystems. They request actions from the host and publish feature-specific capabilities/events through the contract.

The host remains usable when the catalog is unreachable, an extension is absent, disabled, incompatible or crashes.

## Android 5.1.1 constraint

The first supported host is Android 5.1.1 / API 22. The implementation must avoid relying on newer platform APIs without a compatible fallback.

The preferred isolation direction is a separately installed Android package communicating through explicit IPC (for example, a bound service protected by a signature-level permission where signing arrangements allow it). The exact transport, package identity and signing model must be validated against the existing Marfa project before implementation.

Do not dynamically load downloaded executable code into the host process.

## Lifecycle

- Discover: fetch catalog metadata; validate schema and catalog version.
- Inspect: show description, version, host compatibility and requested permissions.
- Install: download an immutable release asset; verify SHA-256; validate package identity and compatibility; request Android installation/approval as required.
- Enable: register the extension entry point and granted capabilities.
- Run: communicate through the host contract; isolate failures.
- Update: compare versions, show release notes, verify the new asset, then replace using the platform-supported installation flow.
- Disable/remove: revoke host grants and unregister the extension; remove package only after user confirmation.

## Release and compatibility

Each extension has its own semantic version and declares:
- extension ID;
- manifest format version;
- host API range;
- Android min/target SDK;
- package identity;
- requested host capabilities;
- release asset URL and SHA-256.

The host API is versioned independently from the application version. A host must reject an extension whose required API is unsupported.

## Open design decisions

Before implementation, validate:
- whether a separate APK is the best UX on the target device and Android 5.1.1;
- Android package installer flow and user confirmation requirements;
- signature and IPC permission strategy;
- whether extensions need a background service or only on-demand UI;
- catalog caching, rollback and update policy.
