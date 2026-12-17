# Universal Android TV App Management Implementation Plan

> **For agentic workers:** Implement task-by-task with test-driven development. Steps use checkbox syntax.

**Goal:** Add standalone ADB pairing/connection, installed launcher-app discovery, and app launch to Marfa TV Control for Android TV / Google TV devices.

**Architecture:** Add an isolated ADB package that handles modern Wireless debugging pairing, legacy TCP/IP authentication, and bounded shell commands. Add an mDNS resolver for dynamic ADB TLS ports and a dedicated Apps activity that uses the existing selected-TV store without changing Android TV Remote v2.

**Tech Stack:** Java 8 source compatibility, Android SDK 37, existing JUnit 4.13.2, Android NSD, Java TLS/crypto, ADB host protocol.

**Spec:** docs/superpowers/specs/2026-12-17-tv-app-management-design.md

## Global Constraints

- Preserve minSdk 22, compileSdk 37, targetSdk 37, Java 8 source compatibility.
- Modern ADB pairing is capability-gated to Android 11+ TV Wireless debugging; do not assume every TV exposes it.
- Legacy TCP/IP is an explicit user-selected fallback; never enable it remotely or assume it is active.
- Keep AndroidTvRemoteControl, AndroidTvRemotePairing, and their existing preference keys unchanged.
- No arbitrary shell console; only fixed commands and validated package identifiers.
- Keep private ADB identity app-private; never persist or log the pairing code.
- All network and crypto work stays off the UI thread and uses bounded timeouts.
- Preserve MIT attribution/license for any adapted TinyKit ADB implementation.
- Do not claim APK readiness until DevBridge reports a successful build and tests.

## Review Focus

- TV with Wireless debugging disabled or pairing code expired: show a clear retry instruction without corrupting the stored key.
- mDNS blocked by router: allow manual pairing port and explain that the dynamic connection service may remain undiscoverable.
- TV output contains malformed, duplicate, or unexpected component lines: parser must ignore unsafe rows and deduplicate packages.
- Package name contains shell metacharacters or whitespace: launch must reject it before constructing a command.
- TV revokes the paired host key or changes IP: connection must fail safely and offer re-pair/reselect rather than silently switching devices.

---

### Task 1: Launcher package parser

**Files:**
- Create: extensions/tv-control/app/src/main/java/ru/yasn198020/marfatv/adb/AdbAppParser.java
- Test: extensions/tv-control/app/src/test/java/ru/yasn198020/marfatv/adb/AdbAppParserTest.java

**Interfaces:**
- Produces: parseLauncherPackages(String leanbackOutput, String launcherOutput, String fallbackPackages) -> List<String>; isValidPackageName(String packageName) -> boolean; displayNameForPackage(String packageName) -> String.

- [ ] Write tests for component extraction, duplicate removal, fallback package parsing, malformed lines, and shell-metacharacter rejection.
- [ ] Run the focused JUnit test and confirm it fails because AdbAppParser is not implemented.
- [ ] Implement the smallest parser that accepts only valid package components, preserves discovery order, and uses the fallback list only when launcher queries yield no packages.
- [ ] Run the focused test and the full unit-test suite.
- [ ] Commit the parser and tests.

### Task 2: ADB identity, pairing, and shell transport

**Files:**
- Create: extensions/tv-control/app/src/main/java/ru/yasn198020/marfatv/adb/Spake2.java
- Create: extensions/tv-control/app/src/main/java/ru/yasn198020/marfatv/adb/AdbClient.java
- Create: extensions/tv-control/app/src/test/java/ru/yasn198020/marfatv/adb/Spake2Test.java
- Create: extensions/tv-control/third_party/tinykit-adb/LICENSE
- Modify: extensions/tv-control/app/src/main/AndroidManifest.xml only if a required permission is missing.

**Interfaces:**
- Produces: AdbClient(Context); pair(String host, int port, String sixDigitCode); shell(String host, int port, String command, boolean legacyTcp); getPublicKeyName() for diagnostics only (never the private key).
- Consumes: AdbAppParser.isValidPackageName.

- [ ] Write SPAKE2 peer-agreement and wrong-password-separation tests.
- [ ] Run the focused tests and verify the expected missing-class failure.
- [ ] Implement the ADB pairing-code exchange, TLS 1.3 key presentation, app-private persistent RSA identity, ADB CNXN/STLS/AUTH transport, and bounded shell stream.
- [ ] Support the Android 11 TLS exporter compatibility path without directly resolving newer platform classes on older API levels.
- [ ] Reject invalid host, port, code, and shell-command inputs; never log secrets.
- [ ] Run the focused tests and the full unit-test suite.
- [ ] Commit the ADB client and tests with the MIT license notice.

### Task 3: Dynamic ADB service discovery

**Files:**
- Create: extensions/tv-control/app/src/main/java/ru/yasn198020/marfatv/adb/AdbServiceDiscovery.java

**Interfaces:**
- Produces: discoverPairingService(String expectedHost, Listener); discoverConnectService(String expectedHost, Listener); stop().
- Listener receives resolved host, port, and service name; only exact expected-host matches are accepted.

- [ ] Implement NSD discovery for _adb-tls-pairing._tcp. and _adb-tls-connect._tcp.
- [ ] Resolve services asynchronously, filter by the selected TV IP, and stop listeners on success, timeout, cancellation, and destruction.
- [ ] Keep manual port entry available for pairing when mDNS is filtered.
- [ ] Run the full unit-test suite and validate compilation through DevBridge.
- [ ] Commit service discovery.

### Task 4: Apps screen and TV remote integration

**Files:**
- Create: extensions/tv-control/app/src/main/java/ru/yasn198020/marfatv/TvAppsActivity.java
- Modify: extensions/tv-control/app/src/main/java/ru/yasn198020/marfatv/MainActivity.java
- Modify: extensions/tv-control/app/src/main/AndroidManifest.xml
- Test: extensions/tv-control/app/src/test/java/ru/yasn198020/marfatv/adb/AdbAppParserTest.java

**Interfaces:**
- TvAppsActivity reads SelectedTvStore.SavedTv and uses AdbClient plus AdbServiceDiscovery.
- MainActivity exposes one action labelled “Приложения” for the currently selected TV.

- [ ] Add a test for parsing the real command-output fixtures used by the activity.
- [ ] Run tests and confirm the new fixture case fails before changing the parser.
- [ ] Implement the Apps screen with modern pairing dialog, manual pairing port, legacy TCP/IP fallback (default 5555), connection status, refresh, app list, and launch actions.
- [ ] Query LEANBACK_LAUNCHER and LAUNCHER activities; fall back to third-party package list only when both queries return no usable packages.
- [ ] Launch only package names accepted by AdbAppParser; run all ADB operations on a worker executor.
- [ ] Add the Apps action to the existing remote panel without changing existing key controls.
- [ ] Run the full unit-test suite and verify no changes to Remote v2 behavior.
- [ ] Commit the UI and manifest integration.

### Task 5: Final verification and device test

**Files:** no new production files unless a verified failure requires a test-first fix.

- [ ] Review the complete branch diff against the design spec.
- [ ] Verify tests and DevBridge build output.
- [ ] Manual test on the TCL BeyondTV2: enable Wireless debugging, pair, enumerate apps, launch one app, refresh, and confirm the existing remote buttons still work.
- [ ] Test the failure path with Wireless debugging disabled or a wrong pairing code.
- [ ] Report actual device-tested capabilities and any deferred limitations; do not infer success from compilation alone.
