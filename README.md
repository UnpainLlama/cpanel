# CPANEL Android app suite

CPANEL is the Android control-panel application for a family of participating replacement apps. The panel discovers installed participants through Android package metadata; installed package names are not hardcoded.

## Modules

- **cpanel-app** — CPANEL application, installed-participant dashboard and protocol client.
- **cpanel-contract** — shared discovery identifiers and framework-independent discovery/protocol display policy.
- **cpanel-shared** — participant-side Android library, process gate, durable gate records, protected command receiver, OFF screen and launcher-restore entry point.
- **cpanel-ui** — shared dark Material 3 theme tokens and theme.
- **participant-demo** — minimal test participant that uses the shared library. It is included so CPANEL discovery and the first NORMAL/OFF control path can be exercised before integrating replacement apps.
- **gate-library**, **receiver-probe**, **sender-probe** — isolated protected-receiver transport experiment; these are not the production gate implementation.

## Dashboard discovery and control

A participating app adds `:cpanel-shared` as a dependency. Its merged manifest exposes the CPANEL discovery marker and signature-protected command receiver. CPANEL queries matching broadcast receivers, validates their permission and contract version, and then sends explicit package-targeted `REPORT_STATE` and `TURN_OFF` commands.

The panel only shows **Confirmed NORMAL** or **Confirmed OFF** when the response is authoritative: readable supported gate storage, aligned acknowledgement journal, and a durable acknowledgement sequence. Reachability and authority are distinct. A timeout is not proof of state. A readable state from a provisional or ordering-unconfirmed response is shown as Last reported.

The app has exactly two persisted operating states: `NORMAL` and `OFF`. CPANEL has no remote ON command. A participating app can return from OFF only when the user deliberately launches that app through its own launcher entry and the shared library validates the launch. CPANEL does not offer an action to launch an OFF app as a substitute for its home-screen launcher.

## First NORMAL/OFF test increment

Install CPANEL and the participant demo from the same GitHub Actions artifact set so both use the same debug signing certificate. Install CPANEL first because it owns the signature-level CONTROL permission. If a debug build from an earlier Actions run is already installed, uninstall both older APKs before installing this pair; CI runners may generate a different debug signing key per run. Launch **CPANEL Gate Test** once from its launcher icon to clear Android's newly-installed stopped state, then open CPANEL and refresh.

The demo should appear automatically. CPANEL queries its current state; after the first successful durable report it should show Confirmed NORMAL. Select **Turn OFF** and confirm the action. The demo should close and CPANEL should show the reported result. To restore it, use the demo app's own home-screen/app-drawer icon. Return to CPANEL and refresh to query the new state.

Detailed manual steps and limitations are in [the first on/off increment test guide](docs/on-off-first-increment.md).

## Current implementation boundary

This is a first device-testing increment, not a claim that the complete Section 3/4 contract is implemented or release-verified.

Implemented in this increment:
- Device-protected, no-backup storage for a checksummed GateRecord, acknowledgement journal, panel binding and initialization sentinel.
- Initial NORMAL creation and conservative OFF recovery for missing/corrupt gate data; unsupported GateRecord schemas are not overwritten.
- Protected package-targeted TURN_OFF/REPORT_STATE transport, correlated responses and a persistent panel-instance ID.
- A process-local fail-closed gate latch, OFF persistence attempt/retry path, bounded app callbacks and durable pending callback flags.
- A library-owned OFF screen and launcher-validation gate activity. NORMAL is persisted before the runtime gate is opened.
- Panel authority/reachability display policy and an installable same-signature demo participant.

Still outstanding before integrating real replacement apps or treating the library as release-ready:
- Complete AlarmRegistry and AlarmManager adapter, WorkManager/service/receiver/background-entry wrappers and verified cleanup orchestration.
- Full recovery/receipt/coalescing/unsolicited-report behavior and the entire Section 4 field/edge-case matrix.
- Backup/device-transfer exclusions for both gate directories, merged-manifest/static-analysis checks and complete API compatibility coverage.
- Full Section 7 unit, instrumentation, physical-device, crash/reboot, force-stop/OEM, storage-failure and timing verification.
- Line-by-line reconciliation of the Section 3.14 public API declarations with the implementation.

A successful CI build proves compilation and the tests actually run by CI. It does not prove Android device behavior or the release acceptance criteria.

## Build

Prerequisites: JDK 17 and Android SDK Platform 37.2 (API 37).

```sh
sh ./gradlew :cpanel-contract:testDebugUnitTest :cpanel-app:assembleDebug :cpanel-shared:assembleDebug :cpanel-ui:assembleDebug :participant-demo:assembleDebug :gate-library:testDebugUnitTest :receiver-probe:assembleDebug :sender-probe:assembleDebug
```

GitHub Actions runs contract unit tests and builds CPANEL, the demo participant, shared UI/library modules and the transport probes.
