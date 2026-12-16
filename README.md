# Marfa Extensions

Independent extension ecosystem for the Marfa application (ESP32-AI-Control).

## Purpose

This repository is the distribution source for optional Marfa extensions. The core application remains independently buildable and usable without any extension installed.

## Design principles

- **Optional:** extensions are never required for core application startup.
- **Independent lifecycle:** catalog metadata, extension releases, installation and updates are separate from core app releases.
- **Host-owned capabilities:** voice recognition, scenarios, MQTT, device state and notifications remain owned by Marfa. Extensions request access through a documented, permission-checked host contract.
- **Android 5.1.1 baseline:** the first implementation must remain compatible with API 22.
- **No arbitrary in-process code loading:** downloaded executable code must not be loaded into the Marfa process. Prefer separately installed Android packages communicating through explicit, permission-protected IPC.
- **Offline-safe:** the core app must continue working if GitHub or the extension catalog is unavailable.
- **Versioned and inspectable:** every extension has a manifest, compatibility declaration, permissions and release notes.

## Repository layout

```
catalog/
  catalog.json             # machine-readable extension index
docs/
  ARCHITECTURE.md          # system boundaries and lifecycle
  MANIFEST.md              # extension manifest format
  HOST-API.md              # Marfa-to-extension integration contract
  SECURITY.md              # trust, permissions and update rules
extensions/
  tv-control/              # first planned extension; implementation comes later
README.md
```

## Initial implementation status

This repository currently defines the architecture and metadata contract. No installable extension is published yet.

## Planned first extension

**TV Control** will be the reference extension used to validate discovery, installation, IPC, permissions, updates and integration with Marfa voice commands and scenarios.

## Compatibility policy

The initial host target is Marfa for Android 5.1.1 (API 22). Each extension must declare its minimum and maximum supported host API and Android SDK requirements. The host must reject incompatible packages before installation.

## Distribution

The default catalog is hosted on the `main` branch. Extension binaries should be published as versioned GitHub Releases; catalog entries point to immutable release assets and include SHA-256 checksums. The app must verify checksums before installation.

See the `docs/` directory for the normative contracts.
