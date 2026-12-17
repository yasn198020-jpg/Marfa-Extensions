# Universal TV inspection and volume control

## Intent
Turn Marfa TV Control from a discovery-only app into a generic LAN TV inspector. The app must explain what it actually learned about a selected device and expose safe controls that are proven to exist.

## Goals
- Merge multiple advertisements from the same LAN endpoint into one device record without losing service names or discovery sources.
- Read UPnP device descriptions and service control metadata; enumerate advertised services and actions from SCPD.
- Detect known mDNS service families (Google Cast, Android TV Remote, AirPlay, Roku ECP and common vendor discovery types) without assuming every service is a TV.
- Present evidence and confidence: confirmed identity, advertised service, action found, operation tested, authentication required, unknown, or not advertised.
- Provide volume read/write through UPnP RenderingControl when the service advertises the required actions.
- Bound network requests, XML size, redirects, host scope and concurrency. Never scan arbitrary internet hosts or send mutating probes automatically.

## Non-goals
- Claim universal control across every TV brand/model.
- Circumvent pairing, credentials, DRM or vendor access controls.
- Guess undocumented command endpoints or send mutating commands during inspection.
- Background discovery, remote access over the internet, IR or HDMI-CEC.

## Approaches
1. Manufacturer-only integrations: rejected as the primary architecture because discovery and control differ by model and firmware.
2. UPnP-only: useful generic baseline, but misses modern authenticated remote protocols and non-UPnP vendors.
3. Layered capability engine (chosen): combine SSDP/UPnP metadata, mDNS/DNS-SD protocol fingerprints and explicit protocol adapters. UPnP RenderingControl is the first writable volume adapter; authenticated protocols are reported as requiring pairing until implemented.

## Architecture
- Discovery coordinator deduplicates by stable UDN first and LAN endpoint second, retaining every service type and source.
- UPnP parser extracts root device identity and service descriptors. SCPD parser extracts actions and argument/state-variable metadata.
- Inspector produces evidence-based capability records. Advertised actions are not treated as proof that an action succeeds.
- Control adapters expose explicit operations and return structured success/unsupported/auth-required/error results.
- UI shows identity, service inventory, capability status and a volume slider only when GetVolume/SetVolume are both advertised.

## Constraints
- Android minSdk 22 / Java 8 source compatibility.
- Existing Gradle/DevBridge build pipeline and manually transferred APK workflow remain unchanged.
- No automatic APK installation.
- HTTP calls must use short connect/read timeouts, no redirects, bounded response bodies and same-device host validation.
- Volume changes occur only after a user action.

## Acceptance
- Unit tests cover XML parsing, action extraction, deduplication and capability classification.
- DevBridge unit tests and APK build pass.
- On a real TV, the app identifies available protocols/services and shows a meaningful explanation for volume control availability. If UPnP volume is absent, it clearly reports that another authenticated/vendor adapter is needed rather than claiming the TV lacks volume control.
