# Universal TV inspection Implementation Plan

**Goal:** Add evidence-based multi-protocol TV inspection and user-initiated UPnP volume control.

**Architecture:** Keep existing SSDP and DNS-SD discovery. Enrich device records with endpoint and UPnP service metadata, parse SCPD actions, then expose a small UPnP RenderingControl adapter and capability report in the existing Activity.

**Tech Stack:** Java 8, Android framework APIs, DOM XML parser, HttpURLConnection, JUnit 4.13.2.

**Spec:** docs/superpowers/specs/2026-12-17-universal-tv-inspection-design.md

## Global Constraints
- minSdk 22; compileSdk/targetSdk 37; Java 8 source compatibility.
- No new runtime dependency.
- Network requests bounded to selected device, short timeouts, no redirects, bounded XML.
- No automatic state-changing probes; volume changes only on explicit user action.

## Review Focus
- Multiple mDNS names on one IP must merge without dropping protocol fingerprints.
- Missing/invalid service descriptions must produce partial results, not crash inspection.
- Relative URLs must resolve against the description URL and remain on the selected device host.
- A device advertising RenderingControl but omitting SetVolume must not show a writable slider.
- Network timeouts, malformed XML and non-2xx SOAP responses must produce readable status.

### Task 1: Enrich UPnP model and parsers

**Files:** DeviceDescription.java, UpnpDeviceDescriptionParser.java, new UpnpService.java, new UpnpServiceDescriptionParser.java and parser unit tests.

**Interfaces:** UpnpService carries serviceType, serviceId, scpdUrl, controlUrl and eventSubUrl. UpnpServiceDescriptionParser.parse(InputStream) returns immutable action metadata.

- [ ] Add tests for service descriptor extraction, action names and malformed/oversized XML.
- [ ] Implement bounded namespace-aware parsing and immutable results.
- [ ] Run testDebugUnitTest.

### Task 2: Merge endpoint advertisements and retain UPnP URL

**Files:** DiscoveredDevice.java, DiscoveryCoordinator.java, SsdpDiscovery.java and coordinator tests.

**Interfaces:** Device record retains description URL, discovered services and source types. Coordinator merges same endpoint records and preserves all evidence.

- [ ] Add deduplication tests.
- [ ] Implement endpoint merge without discarding UDN identity.
- [ ] Run testDebugUnitTest.

### Task 3: UPnP inspection and volume adapter

**Files:** new UpnpInspector.java, UpnpControlClient.java and capability/SOAP tests.

- [ ] Add tests requiring both GetVolume and SetVolume for writable volume.
- [ ] Fetch SCPD documents only from selected device and same-host HTTP URLs.
- [ ] Implement GetVolume/SetVolume SOAP calls with explicit user-triggered writes.
- [ ] Run testDebugUnitTest.

### Task 4: User-facing capability report and volume UI

**Files:** MainActivity.java and resources as needed.

- [ ] Show merged device and protocol/service inventory.
- [ ] Add explicit “Исследовать возможности” action.
- [ ] Show evidence status, auth requirement and unknown/not-advertised distinction.
- [ ] Show volume slider only when the UPnP action pair is available; read current volume and write on user release.
- [ ] Run full unit tests and assembleDebug.

### Task 5: Review and device validation

- [ ] Review changed code for LAN scope, XML safety, timeouts, lifecycle and truthful capability labels.
- [ ] Confirm DevBridge reports tests and APK build success.
- [ ] Install manually and test against selected TV; record unsupported/auth-required paths honestly.

## Execution note
The GitHub branch is the configured DevBridge source. Keep each complete implementation update on this branch; DevBridge detects commits automatically. The APK remains a manual-transfer artifact.
