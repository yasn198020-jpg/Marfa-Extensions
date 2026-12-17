# Marfa TV Control — управление приложениями Android TV / Google TV

**Status:** approved for implementation by the user's “делай” instruction  
**Date:** 2026-12-17  
**Target branch:** feature/tv-control-discovery  
**Existing baseline:** Java, minSdk 22, compileSdk 37, targetSdk 37

## Intent

Add a manufacturer-independent Apps screen to Marfa TV Control. The user can pair with a TV's ADB service, enumerate launchable apps installed on Android TV / Google TV, refresh the list, and launch an app. This must not disturb the already-working Android TV Remote v2 pairing and remote buttons.

## Goals

- Support Android TV and Google TV devices that expose Android Debug Bridge.
- Prefer Android 11+ Wireless debugging pairing using the TV's one-time pairing code.
- Discover the post-pairing ADB TLS connection service through mDNS; its port is dynamic.
- Offer legacy ADB TCP/IP as an explicit fallback for devices that expose it (commonly port 5555).
- Store the ADB identity in app-private storage so the user does not repeat pairing unless they revoke it on the TV or clear app data.
- Enumerate user-facing apps by querying both LEANBACK_LAUNCHER and LAUNCHER activities; fall back to third-party packages when those queries are unavailable.
- Launch a selected package using a validated package identifier.
- Keep all ADB work off the UI thread, use bounded socket timeouts, and show actionable connection errors.
- Keep the current TV selection and Android TV Remote v2 implementation intact.

## Non-goals

- Support Samsung Tizen, LG webOS, Roku OS, Apple tvOS, or proprietary systems in this ADB module.
- Install, uninstall, update, or clear application data.
- Run arbitrary shell commands from the UI.
- Require a PC, a USB cable, a separately running ADB server, or ADB binaries on the phone.
- Scan arbitrary network ports.
- Change the current remote-control protocol or pairing.
- Promise that every installed system package is launchable.

## Approaches considered

### 1. PC-hosted ADB server / JADB

JADB is a pure-Java ADB client, but its documented connection model talks to an already-running ADB server. That requires a computer or another local service and does not meet the standalone-phone requirement. Rejected.

### 2. DIAL or Android TV Remote v2 only

These protocols can expose some app-launch or media functions on selected TVs, but they do not provide a universal inventory of installed Android packages. The current Remote v2 channel is already used for keys and remains unchanged. Rejected as the sole app-management mechanism.

### 3. Native ADB client inside Marfa — selected

Implement the required ADB host-side protocol in the app. For Android 11+ Wireless debugging, use TLS 1.3, the ADB pairing-code exchange, and the paired host key. Discover the dynamic connection port via the _adb-tls-connect._tcp. mDNS service. For older devices that explicitly expose legacy TCP/IP, allow a manual host/port connection and standard ADB key authorization.

The implementation will be adapted from the MIT-licensed TinyKit ADB client where appropriate, with its license and attribution retained, and checked against AOSP ADB protocol documentation. It will not depend on JADB or a desktop ADB server.

## User experience

Add an **Приложения** action beside the existing TV remote controls. It opens a dedicated screen showing the selected TV, ADB connection state, pairing/connection actions, refresh, and the app list.

For modern pairing, the user enables Wireless debugging on the TV, opens “Pair device with pairing code”, and enters the displayed six-digit code. Marfa discovers the pairing service port via mDNS where possible; a manual port field remains available if discovery is blocked. After pairing, Marfa discovers the separate TLS connection port automatically.

For legacy devices, the user explicitly selects legacy ADB TCP/IP and supplies the port (default 5555). The TV may show a one-time authorization prompt.

The list contains launchable TV apps, with package ID shown for diagnostics. Known common package IDs may receive friendly labels; unknown apps use their package ID as the fallback label. A generic app icon is used initially because ADB package queries do not return remote launcher artwork.

## Compatibility and security constraints

- The app's existing minSdk remains 22; the ADB feature is capability-gated.
- Modern Wireless debugging pairing is available only when the TV exposes the Android 11+ ADB pairing service. TLS key export requires a compatible Android phone runtime; unsupported runtimes must show a clear explanation.
- Legacy TCP/IP is optional and must never be enabled or assumed automatically.
- The phone and TV must be on the same reachable local network; client isolation or multicast filtering may prevent discovery.
- Persist the ADB host key only in app-private storage; never persist the six-digit pairing code.
- Do not log pairing codes, private keys, or raw authentication payloads.
- Validate package identifiers before embedding them in a shell command. No free-form shell input is exposed.
- ADB operations run on a worker thread and have bounded connect/read timeouts.
- Existing Remote v2 pairing state and AndroidTvRemoteControl are not modified.

## Acceptance criteria

1. A separate Apps screen opens for the selected TV without breaking the existing remote panel.
2. On a TV exposing Wireless debugging, the user can pair using its one-time code and the discovered/manual pairing port.
3. After successful pairing, Marfa discovers the _adb-tls-connect._tcp. endpoint and executes a harmless package query.
4. The app list includes launchable Leanback and standard launcher apps, deduplicated by package name.
5. Refresh updates the list; selecting an app launches only its validated package.
6. If the TV revokes the host key, Wireless debugging is off, the network blocks mDNS, or ADB is unavailable, the UI explains the failure and offers the appropriate retry/fallback.
7. Legacy TCP/IP can be selected explicitly without changing the modern pairing flow.
8. No arbitrary shell console, install/uninstall action, background ADB service, or change to the working remote protocol is introduced.
9. DevBridge builds the configured branch successfully and unit tests pass before the APK is offered for manual installation.

## Known limitation for the first iteration

The ADB package query yields package/component identifiers, not a universal human-readable app label or remote icon. The first iteration uses a small known-package label map and package-name fallback with a generic icon. Accurate labels and artwork require a separate APK-metadata retrieval step and are deliberately not mixed into the first connectivity milestone.
