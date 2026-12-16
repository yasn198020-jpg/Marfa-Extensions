# Marfa Extension Host API

Status: proposed contract, version 1. No production API is implemented yet.

## Ownership

Marfa remains the system host and source of truth for:
- voice recognition and speech output;
- scenario storage, scheduling and execution;
- MQTT connections and broker profiles;
- device registry and device availability/state;
- application notifications and user preferences.

An extension owns its feature-specific screens, device adapters and feature logic. It must not create parallel copies of host services.

## Integration model

The initial target is a separately installed Android package. The extension exposes a declared entry point; Marfa discovers and binds only to a package identity and service action explicitly declared by a validated manifest.

All IPC messages must be versioned, bounded in size, validated and asynchronous where work may take time. Calls must have timeouts and explicit error responses. The host must not block its main/UI thread waiting for an extension.

The concrete Android IPC mechanism and permission/signature policy are still subject to validation in the existing Android 5.1.1 project.

## Contract areas

### Extension registration

An extension provides:
- stable extension ID and version;
- supported host API range;
- display metadata and navigation entry;
- declared capabilities;
- health/availability response.

### Host services

Capabilities are granted individually. Planned capability groups:

| Capability | Host operation |
|---|---|
| `voice.commands` | Register/unregister intents and receive recognized command events |
| `scenarios.actions` | Publish named actions and execute validated action payloads |
| `mqtt.publish` | Request a publish through an approved host connection/topic policy |
| `mqtt.subscribe` | Request approved subscriptions; no direct broker credentials |
| `device.read` | Read approved device identity and current state |
| `device.events` | Receive online/offline and state-change events |
| `notifications.post` | Ask Marfa to display a user-visible notification |
| `navigation.entry` | Register a screen in the host's extension navigation area |

These names are provisional. The host must implement an explicit allowlist and per-extension grants; the manifest alone never grants access.

### Error model

Every request returns either a result or a structured error:
- `UNSUPPORTED_API`
- `PERMISSION_DENIED`
- `INVALID_ARGUMENT`
- `NOT_AVAILABLE`
- `TIMEOUT`
- `INTERNAL_ERROR`

Errors must not expose secrets, broker credentials or private device data.

### Events

Events include an API version, extension ID, event type, timestamp and bounded payload. The host may drop stale or malformed events. Extensions must tolerate reconnects and repeated delivery.

## Backward compatibility

A host advertises its supported API versions. An extension declares a minimum and maximum. Installation/activation is allowed only when the ranges overlap and all required capabilities are supported.

Breaking changes require a new major host API version. Additive optional fields should be safely ignored by older clients.
