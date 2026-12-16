# TV Control: локальное обнаружение телевизора — design

**Status:** approved by user for implementation  
**Date:** 2026-12-16  
**Scope:** first standalone TV Control APK feature  
**Platform baseline:** Android 5.1.1 / API 22

## 1. Intent

The first usable feature of the separate Marfa TV Control application is discovering a television on the same local Wi-Fi network as the phone. The television is currently known only as a TCL; its exact model and TV operating system are not yet known.

The user starts discovery from the app screen, sees candidate devices and their available identifying information, and can select the intended television. This gives us real device/network evidence before choosing a control protocol.

## 2. Goals

- Discover likely Smart TVs on the phone's current local Wi-Fi network.
- Use both SSDP/UPnP and mDNS/DNS-SD discovery.
- Combine duplicate advertisements into one candidate where identity evidence supports it.
- Show the best available name, manufacturer, model, IP address and discovery source.
- Clearly distinguish a confirmed TV identity from an unclassified network device.
- Allow the user to rescan and select a device.
- Work on Android 5.1.1 / API 22.
- Run only while the user is on the discovery screen; no background service or periodic scanning.

## 3. Non-goals for this stage

- Sending remote-control commands.
- ADB pairing or ADB control.
- IR, HDMI-CEC or Bluetooth control.
- Android TV remote protocol sessions.
- Marfa voice, scenarios, MQTT, host IPC or background-service integration.
- Whole-subnet port scanning.
- Discovering devices outside the current local network.

The selected device information is local to the TV Control app. Later Marfa integration is a separate design.

## 4. Approaches considered

### A. SSDP/UPnP only

Send SSDP M-SEARCH requests to the standard multicast address and inspect responses and UPnP device descriptions.

**Trade-off:** useful for many network TVs and media devices, but misses devices that advertise useful services only through DNS-SD/mDNS.

### B. SSDP/UPnP + mDNS — selected

Run SSDP discovery and Android NSD (mDNS/DNS-SD) discovery together. Merge results using stable identifiers where available and retain the source/provenance of each observation.

For mDNS, query a curated set of relevant service types rather than treating every service on the network as a television. Initial candidates include Google Cast, Android TV remote, AirPlay and Roku ECP advertisements. The exact list can be refined after testing against the actual TCL device.

**Trade-off:** broader coverage with modest additional complexity. It still cannot guarantee discovery of every TCL model; TV operating systems and network settings vary.

### C. Full subnet scan

Probe local addresses and selected ports in addition to discovery protocols.

**Trade-off:** slower, noisier and more intrusive; open ports do not reliably identify a TV or its model. Rejected for the first version.

## 5. User experience

Initial screen:

- Title: “Поиск телевизора”
- Short explanation: phone and TV must be on the same Wi-Fi network.
- Primary action: “Найти телевизор”.
- While active: progress indicator and “Поиск в локальной сети…”.
- Results list: device name, manufacturer/model if available, IP address, and a concise status/source hint.
- A selected result can be saved as the current TV target.
- Empty state explains that the TV may be on another Wi-Fi network, discovery may be disabled, or the router may isolate wireless clients; offers “Повторить поиск”.

The scan is user-initiated and bounded by a timeout. The user can stop it or start another scan. Results discovered by either protocol appear in the same list.

## 6. Discovery and identification design

### SSDP/UPnP

- Send M-SEARCH requests to 239.255.255.250:1900 for broad UPnP discovery and relevant root/device targets.
- Receive unicast SSDP responses until the scan deadline.
- Parse response headers defensively; use LOCATION to retrieve the UPnP device-description XML with short connection/read timeouts.
- Extract friendlyName, manufacturer, modelName, modelNumber, modelDescription and UDN when present.
- Do not trust remote XML blindly: bound response size, disable external entity resolution and reject malformed data.

### mDNS/DNS-SD

- Use Android's NsdManager APIs available on API 22.
- Discover a curated list of TV-related service types (initially Google Cast, Android TV remote, AirPlay and Roku ECP).
- Resolve discovered services to host/address and port using NSD callbacks.
- Treat service names and TXT properties as hints, not proof of manufacturer or model.
- Stop each discovery listener reliably at scan completion or cancellation.

### Merging and classification

- Prefer UDN/UUID or another stable device identifier when present.
- Otherwise merge only when the available host/address and descriptive evidence make a duplicate likely; do not merge unrelated services merely because they share an IP.
- Preserve all discovery sources attached to a candidate.
- Classify results as “TV likely”, “TV identity confirmed by device description”, or “device type unknown”. Do not label a device as TCL unless the device itself reports that manufacturer or there is another strong, explicit identifier.
- Avoid presenting every generic UPnP service as a television. Unknown candidates may be shown in a secondary “Другие устройства” section if they are useful for diagnosing discovery.

## 7. Android 5.1.1 implementation constraints

- Minimum supported API: 22.
- Use platform APIs available at API 22; do not rely on newer Android discovery or permission APIs without a compatibility path.
- Expected manifest permissions: INTERNET, ACCESS_NETWORK_STATE, ACCESS_WIFI_STATE and CHANGE_WIFI_MULTICAST_STATE.
- Build baseline: minSdk 22, compileSdk 37, targetSdk 37; Android Gradle Plugin 9.5.0, Gradle 9.6.0 and JDK 17.
- Android 17+ requires the ACCESS_LOCAL_NETWORK permission to be declared and requested at runtime before local-network discovery. On older Android versions, do not request or reference this permission at runtime.
- Acquire a Wi-Fi multicast lock only for the active scan and release it on every completion, cancellation and error path.
- Check that Wi-Fi/network connectivity is available before scanning and show a useful message otherwise.
- No always-on service, scheduled work or background polling.
- Keep network operations off the UI thread; use bounded timeouts and cancellation.
- Account for router settings such as AP/client isolation, multicast filtering and guest Wi-Fi. These can prevent discovery even when the phone and TV appear to use Wi-Fi.

## 8. Data model and persistence

A discovered candidate should contain:
- stable internal key;
- display name;
- manufacturer/model fields when reported;
- IP address and optional port;
- identifiers such as UDN where available;
- discovery sources and service types;
- classification and confidence;
- last-seen time.

Persist only the user's explicitly selected TV target and the minimum connection metadata needed for the next stage. Do not retain a continuous history of network devices.

## 9. Failure handling

- No Wi-Fi: explain that the phone must join the TV's network.
- No results: explain same-network and router-isolation checks; offer rescan.
- Partial identity: show available name/IP and mark model as unknown.
- Descriptor timeout or malformed XML: keep the candidate if the SSDP response itself is useful; do not fail the whole scan.
- NSD/SSDP unavailable: continue with the other discovery mechanism and report partial discovery rather than a fatal error.
- App closes or scan is cancelled: release sockets, NSD listeners and multicast lock.

## 10. Acceptance criteria

1. App builds and launches on Android 5.1.1 / API 22.
2. Discovery starts only after the user taps the button.
3. SSDP and mDNS run in the same bounded scan session.
4. Results include IP address and source; model/manufacturer are shown only when actually obtained.
5. Duplicate advertisements do not create duplicate rows when a reliable identity match exists.
6. No-result and network-error states are understandable and allow retry.
7. All sockets, listeners and multicast locks are released after success, timeout, cancellation and error.
8. No background service, Marfa integration or remote-control command is introduced.

## 11. Open validation

The actual TCL model and TV operating system are unknown. Before selecting any control protocol, test discovery against the real television and record:
- which protocol(s) reveal it;
- reported manufacturer/model/friendly name;
- IP address and advertised service types;
- whether the router allows multicast between the phone and TV.

The discovery implementation must not assume that every TCL television runs Android/Google TV.
