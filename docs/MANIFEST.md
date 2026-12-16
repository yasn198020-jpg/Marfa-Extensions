# Extension manifest

Status: proposed format, schema version 1. Fields may be refined before the first installable extension is released.

Each extension release must contain a UTF-8 `manifest.json`. The catalog entry and package manifest must agree on extension ID, version and package identity.

## Example

```json
{
  "manifestVersion": 1,
  "id": "tv-control",
  "name": "TV Control",
  "description": "Control supported televisions and Android TV devices from Marfa.",
  "version": "0.1.0",
  "publisher": "yasn198020-jpg",
  "package": {
    "applicationId": "ru.yasn198020.marfa.extension.tvcontrol",
    "artifact": "tv-control-0.1.0.apk",
    "sha256": "REPLACE_WITH_64_HEX_CHARACTERS"
  },
  "compatibility": {
    "hostApi": {
      "min": 1,
      "max": 1
    },
    "android": {
      "minSdk": 22,
      "targetSdk": 22
    }
  },
  "entry": {
    "serviceAction": "ru.yasn198020.marfa.extension.tvcontrol.BIND"
  },
  "capabilities": [
    "voice.commands",
    "scenarios.actions",
    "device.events"
  ],
  "permissions": [
    {
      "name": "voice.commands",
      "reason": "Register television-related voice intents."
    },
    {
      "name": "scenarios.actions",
      "reason": "Expose television actions to Marfa scenarios."
    },
    {
      "name": "device.events",
      "reason": "Report connection and playback state."
    }
  ],
  "releaseNotes": "Initial development release."
}
```

The example is illustrative. The application ID, service action, checksum and capabilities must be finalized before a real package is published.

## Required validation

- `manifestVersion` must be supported by the host.
- `id` must be stable, lowercase, and unique in the catalog.
- `version` must be a valid semantic version.
- `package.applicationId` must match the installed APK identity.
- `package.sha256` must be exactly 64 hexadecimal characters.
- `compatibility.hostApi.min` must not exceed `max`.
- Android SDK requirements must be supported by the device.
- Every requested capability must be known to the host and explicitly approved.
- Unknown mandatory fields or unsupported manifest versions must cause a safe rejection, not a best-effort install.
