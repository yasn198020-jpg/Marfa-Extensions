# TV Control Discovery Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the first standalone Marfa TV Control APK feature: user-initiated local-network discovery using SSDP/UPnP and mDNS/DNS-SD, compatible with Android 5.1.1 / API 22.

**Architecture:** A single-activity Android app coordinates two foreground-only discovery adapters. SSDP uses bounded UDP multicast/unicast sockets and safe UPnP description parsing; mDNS uses API-22-compatible `NsdManager`. A coordinator normalizes and merges candidates, exposes observable scan state to the screen, and persists only the user's selected TV.

**Tech Stack:** Java 8 source, Android framework APIs, Android Gradle Plugin 9.5.0, Gradle 9.6.0, JDK 17, JUnit 4.13.2 for pure JVM tests. No third-party network-discovery dependency in the first version.

**Spec:** `docs/superpowers/specs/2026-12-16-tv-control-discovery-design.md`

## Global Constraints

- Minimum supported API: 22 (Android 5.1.1).
- `minSdk = 22`, `compileSdk = 37`, `targetSdk = 37`.
- Android 17+ local network access must be declared and requested at runtime with `ACCESS_LOCAL_NETWORK`; older Android versions must not reference the permission at runtime.
- Discovery starts only after the user taps the button and ends on timeout, cancellation, or screen teardown.
- SSDP multicast destination: `239.255.255.250:1900`.
- Use `NsdManager` with `NsdManager.PROTOCOL_DNS_SD` for mDNS/DNS-SD service browsing.
- Acquire the Wi-Fi multicast lock only during active discovery and release it on every exit path.
- Keep network operations off the main thread; use bounded timeouts, response-size limits and cancellation.
- No background service, periodic scanning, remote-control commands, ADB, IR, HDMI-CEC, MQTT, voice, scenarios or Marfa host IPC.
- Never label a candidate as TCL unless the device description explicitly reports TCL or an equally strong explicit identifier.
- Do not merge unrelated DNS-SD services merely because they share an IP address.
- Do not modify the ESP32-AI-Control repository.

## Review Focus

- Wi-Fi changes or disconnects while a scan is active: stop cleanly and release sockets/listeners/locks.
- Android 17+ local-network permission denied: show a clear explanation and allow retry after permission is granted.
- A malformed, oversized or slow UPnP description: retain useful SSDP response metadata without blocking the scan.
- Several services on one host: retain distinct services unless a stable device identifier proves they are the same device.
- A device reports IPv6, a link-local address, or no usable address: do not crash or show a misleading connectable result.

---

### Task 1: Standalone Android app shell and discovery screen

**Files:**
- Create: `extensions/tv-control/app/build.gradle`
- Create: `extensions/tv-control/build.gradle`
- Create: `extensions/tv-control/settings.gradle`
- Create: `extensions/tv-control/gradle.properties`
- Create: `extensions/tv-control/gradle/wrapper/gradle-wrapper.properties`
- Create: `extensions/tv-control/app/src/main/AndroidManifest.xml`
- Create: `extensions/tv-control/app/src/main/java/ru/yasn198020/marfatv/MainActivity.java`
- Create: `extensions/tv-control/app/src/main/res/layout/activity_main.xml`
- Create: `extensions/tv-control/app/src/main/res/values/strings.xml`
- Create: `extensions/tv-control/app/src/main/res/values/styles.xml`
- Create: `extensions/tv-control/app/src/test/java/ru/yasn198020/marfatv/ScanStateTest.java`

**Interfaces:**
- Produces: package `ru.yasn198020.marfatv`; `ScanState` values `IDLE`, `CHECKING_PERMISSION`, `SCANNING`, `COMPLETE`, `NO_NETWORK`, `PERMISSION_REQUIRED`, `ERROR`.

- [ ] Write `ScanStateTest` first, covering user-visible state labels and button enablement for idle, scanning, no-network and permission-required states.
- [ ] Run the focused JVM test and confirm it fails because `ScanState`/presentation mapping does not exist.
- [ ] Create the standalone Gradle Android application with Java 8 source compatibility, minSdk 22, compileSdk/targetSdk 37, AGP 9.5.0 and Gradle 9.6.0.
- [ ] Add network permissions `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE`; declare `ACCESS_LOCAL_NETWORK` for Android 17+ and request it only on API 37+.
- [ ] Build a simple Russian-language screen with title, same-Wi-Fi hint, “Найти телевизор” button, progress/cancel state, results container and retry/empty state.
- [ ] Run the focused JVM tests and `./gradlew testDebugUnitTest`; confirm all pass.
- [ ] Commit as `create standalone TV Control app shell`.

### Task 2: SSDP response and UPnP description parsing

**Files:**
- Create: `extensions/tv-control/app/src/main/java/ru/yasn198020/marfatv/discovery/SsdpResponseParser.java`
- Create: `extensions/tv-control/app/src/main/java/ru/yasn198020/marfatv/discovery/UpnpDeviceDescriptionParser.java`
- Create: `extensions/tv-control/app/src/main/java/ru/yasn198020/marfatv/discovery/DeviceDescription.java`
- Test: `extensions/tv-control/app/src/test/java/ru/yasn198020/marfatv/discovery/SsdpResponseParserTest.java`
- Test: `extensions/tv-control/app/src/test/java/ru/yasn198020/marfatv/discovery/UpnpDeviceDescriptionParserTest.java`

**Interfaces:**
- `SsdpResponseParser.parse(String raw, InetAddress sourceAddress)` returns a nullable `SsdpResponse` containing normalized headers, source address and LOCATION.
- `UpnpDeviceDescriptionParser.parse(InputStream xml)` returns `DeviceDescription` with friendlyName, manufacturer, modelName, modelNumber, modelDescription and UDN.

- [ ] Write parser tests first: case-insensitive headers, malformed response, missing LOCATION, valid UPnP XML, missing optional fields, malformed XML and external-entity payload.
- [ ] Run focused tests and confirm expected failures.
- [ ] Implement strict bounded parsing; disable external entities/DOCTYPE; cap descriptor bytes and reject unsupported URL schemes.
- [ ] Run focused tests and the complete JVM unit-test suite.
- [ ] Commit as `add safe SSDP and UPnP description parsers`.

### Task 3: Bounded SSDP discovery adapter

**Files:**
- Create: `extensions/tv-control/app/src/main/java/ru/yasn198020/marfatv/discovery/SsdpDiscovery.java`
- Create: `extensions/tv-control/app/src/test/java/ru/yasn198020/marfatv/discovery/SsdpDiscoveryTest.java`

**Interfaces:**
- `SsdpDiscovery.start(Listener listener)`, `SsdpDiscovery.cancel()`; listener reports parsed responses and terminal completion/error.
- Inject a small datagram transport/clock boundary so timeout, cancellation and socket cleanup can be tested without relying on a real LAN.

- [ ] Write tests first for sending M-SEARCH, accepting valid responses, ignoring malformed packets, respecting the scan deadline and closing sockets after completion/cancellation/error.
- [ ] Run tests and confirm they fail before implementation.
- [ ] Implement SSDP M-SEARCH to `239.255.255.250:1900`, bounded receive loop, short UPnP descriptor fetch timeout, maximum response size and cancellation.
- [ ] Ensure no network work runs on the main thread and every socket/stream is closed on all paths.
- [ ] Run focused tests and full JVM suite.
- [ ] Commit as `add bounded SSDP network discovery`.

### Task 4: mDNS/DNS-SD discovery adapter

**Files:**
- Create: `extensions/tv-control/app/src/main/java/ru/yasn198020/marfatv/discovery/NsdDiscovery.java`
- Create: `extensions/tv-control/app/src/main/java/ru/yasn198020/marfatv/discovery/ServiceTypeRegistry.java`
- Create: `extensions/tv-control/app/src/test/java/ru/yasn198020/marfatv/discovery/ServiceTypeRegistryTest.java`

**Interfaces:**
- `NsdDiscovery.start(Listener listener)`, `NsdDiscovery.stop()`; listener reports resolved service name/type/host/address/port and terminal status.
- Initial curated service types: `_googlecast._tcp.`, `_androidtvremote2._tcp.`, `_airplay._tcp.`, `_roku-ecp._tcp.`.

- [ ] Write tests first for the curated service-type registry and mapping service observations into neutral discovery records.
- [ ] Run focused tests and confirm they fail.
- [ ] Implement one API-22-compatible `NsdManager` discovery listener per service type, resolve each found service, guard duplicate callbacks and handle unsupported/failing service types independently.
- [ ] Stop all active listeners on timeout, cancellation and Activity teardown; tolerate late callbacks without updating a completed scan.
- [ ] Run focused tests and full JVM suite.
- [ ] Commit as `add Android NSD mDNS discovery`.

### Task 5: Candidate aggregation, classification and selected-TV storage

**Files:**
- Create: `extensions/tv-control/app/src/main/java/ru/yasn198020/marfatv/discovery/DiscoveredDevice.java`
- Create: `extensions/tv-control/app/src/main/java/ru/yasn198020/marfatv/discovery/DiscoveryCoordinator.java`
- Create: `extensions/tv-control/app/src/main/java/ru/yasn198020/marfatv/storage/SelectedTvStore.java`
- Test: `extensions/tv-control/app/src/test/java/ru/yasn198020/marfatv/discovery/DiscoveryCoordinatorTest.java`
- Test: `extensions/tv-control/app/src/test/java/ru/yasn198020/marfatv/storage/SelectedTvStoreTest.java`

**Interfaces:**
- `DiscoveredDevice` contains stable key, display name, manufacturer/model, IP/port, identifiers, service types, sources, classification and last-seen timestamp.
- `DiscoveryCoordinator` consumes SSDP and NSD observations and publishes a stable ordered list of candidates plus scan state.
- `SelectedTvStore.save(DiscoveredDevice)`, `SelectedTvStore.load()`, `SelectedTvStore.clear()`.

- [ ] Write tests first for UDN-based merging, safe non-merging of separate services on one IP, classification confidence, reported manufacturer/model only, and selected-device persistence.
- [ ] Run tests and confirm expected failures.
- [ ] Implement stable identity merging; keep unrelated services separate; classify as TV likely, confirmed by UPnP description, or unknown.
- [ ] Persist only the user's selected TV and minimum required metadata using Android SharedPreferences; do not retain scan history.
- [ ] Run focused tests and full JVM suite.
- [ ] Commit as `aggregate discovery results and save selected TV`.

### Task 6: Wire discovery into the screen and verify release build

**Files:**
- Modify: `extensions/tv-control/app/src/main/java/ru/yasn198020/marfatv/MainActivity.java`
- Modify: `extensions/tv-control/app/src/main/res/layout/activity_main.xml`
- Create: `extensions/tv-control/README.md` (replace placeholder with build and test instructions)
- Create: `extensions/tv-control/app/src/test/java/ru/yasn198020/marfatv/DiscoveryScreenStateTest.java`

**Interfaces:**
- MainActivity starts/stops a single `DiscoveryCoordinator` session, renders candidates and saves the explicitly selected TV.
- Scan session owns its multicast lock and releases it regardless of outcome.

- [ ] Write UI-state tests first for permission denied/granted, Wi-Fi unavailable, scan progress, partial results, no results, cancellation and retry.
- [ ] Run tests and confirm expected failures.
- [ ] Wire button, permission request, Wi-Fi/network checks, multicast lock lifecycle, result list, selection and retry.
- [ ] Confirm scan is never started automatically and no background component is declared.
- [ ] Run `./gradlew testDebugUnitTest` and `./gradlew assembleDebug`; inspect APK manifest and verify minSdk 22 / targetSdk 37.
- [ ] Document manual LAN validation: phone and TCL on same Wi-Fi, tap scan, record SSDP/mDNS sources, IP, friendly name/manufacturer/model and router isolation behavior.
- [ ] Commit as `wire TV discovery UI and verify APK build`.

---

## Self-review

- Spec coverage: SSDP, UPnP description parsing, mDNS/DNS-SD, merging, classification, user-selected persistence, permission handling, foreground-only lifecycle, cancellation, failure states and API 22 compatibility are each assigned to a task.
- Task interfaces are consistent: parser output feeds SSDP observations; both adapters feed the coordinator; the coordinator feeds MainActivity and SelectedTvStore.
- Runtime validation still requires the real TCL television and the user's Wi-Fi network; no automated unit test can prove multicast discovery through a particular router.
- No implementation code is included in this plan.
