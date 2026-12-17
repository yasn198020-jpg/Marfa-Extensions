# Marfa TV Control

Standalone Android application for manually discovering a television on the same local Wi-Fi network as the phone.

## Current scope

- User-started SSDP/UPnP discovery and DNS-SD discovery through Android NsdManager for Google Cast, Android TV Remote, AirPlay, Roku ECP, Samsung, LG webOS, Sony and DIAL service types.
- Merges advertisements from the same IP and retains DNS-SD TXT attributes and UPnP service types.
- Parses UPnP device identity, service descriptors and SCPD action lists with bounded XML input and external-entity protections.
- Shows an evidence-based capability report for a selected device.
- Reads and changes volume through UPnP RenderingControl only when both GetVolume and SetVolume are advertised. Volume writes require an explicit slider gesture.
- Shows when Android TV Remote, Cast, AirPlay or vendor services are detected but require a separate pairing/control adapter.
- Saves only the device explicitly selected by the user.
- Stops discovery after approximately 10.5 seconds, on manual cancellation, or when the Activity is destroyed.
- Acquires the Wi-Fi multicast lock only during an active scan.
- Minimum Android version: 5.1.1 / API 22.

This is not yet a universal remote for every manufacturer. Authenticated Android TV Remote v2, Samsung and LG webOS control adapters still require pairing workflows. Roku ECP is identified but is not used for third-party remote commands.

## Build requirements

- JDK 17
- Android Gradle Plugin 9.5.0
- Gradle 9.6.0
- Android SDK platform 37
- Android SDK Build Tools installed by the build environment

The repository currently contains the Gradle wrapper distribution properties but does not include the wrapper JAR/scripts. Use the configured Gradle 9.6.0 installation in DevBridge (or generate the standard Gradle wrapper locally before using `./gradlew`).

On Windows, run the included build script (it runs unit tests and creates the debug APK):

```powershell
.\\build.ps1
```

The script uses `$env:GRADLE_HOME\\bin\\gradle.bat` when available, otherwise Gradle from `PATH`.

The expected debug APK is:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## Manual network validation

1. Install the APK on an Android 5.1.1 device and connect it to the same Wi-Fi network as the television.
2. Open Marfa TV Control and tap **Найти телевизор**. Scanning does not start automatically.
3. Check whether a device appears through SSDP/UPnP or mDNS/DNS-SD.
4. Compare the reported name, manufacturer, model and IP address with the TV's network settings.
5. Select the intended device to save it locally.
6. Repeat with router client/AP isolation enabled or disabled if discovery does not work.

A router may filter multicast traffic or isolate Wi-Fi clients. Some TV models may not advertise any of the supported discovery services. An absent result does not prove that the TV cannot later be controlled; it only means these discovery methods did not identify it on this network.

## Android 17+

The app declares `ACCESS_LOCAL_NETWORK` and requests it at runtime only on API 37+. Older Android versions do not execute the runtime permission request.

## Verification status

Unit tests are included, but they have not been executed in this environment. A DevBridge build and a real-network test against the TCL television are still required.
