# CPANEL Android prototype

This repository now contains a first Android implementation workspace for validating the protected command receiver and Android force-stop delivery behavior.

## Modules

- `:gate-library`: library-owned signature permission, explicit command receiver, protocol-envelope validation, and a device-protected delivery recorder.
- `:receiver-probe`: a small host app that installs the library receiver and displays its durable delivery count.
- `:sender-probe`: a separate app that sends explicit `TURN_OFF` and `REPORT_STATE` test broadcasts.

This is a **transport experiment**, not the production shared library. The receiver records valid/invalid envelopes but deliberately does not persist a GateRecord, close a runtime gate, cancel work, or send protocol acknowledgements.

## Build

Prerequisites: JDK 17 and Android SDK Platform 37.2 (API 37). The project pins Android Gradle Plugin 9.5.0 and Gradle 9.6.1.

On macOS/Linux, run:

```sh
sh ./gradlew :gate-library:testDebugUnitTest :receiver-probe:assembleDebug :sender-probe:assembleDebug
```

On Windows:

```bat
gradlew.bat :gate-library:testDebugUnitTest :receiver-probe:assembleDebug :sender-probe:assembleDebug
```

The checked-in wrapper JAR is stored as base64 text because this repository is initially documentation-only. The wrapper scripts reconstruct it locally and verify its published SHA-256 before execution. The generated binary JAR is ignored by Git.

## Continuous integration

GitHub Actions workflow `.github/workflows/android-ci.yml` runs on pushes to `main` and `prototype/**` branches, pull requests targeting `main`, and manual dispatch. It runs the library's debug unit tests, assembles both debug APKs, and uploads the APKs as a seven-day build artifact. A successful CI build does not replace signature-permission installation checks or physical-device force-stop delivery trials.

Install the receiver APK **before** the sender APK. Both debug APKs must be built on the same machine so they use the same default Android debug-signing certificate; the receiver declares a signature-level permission and the sender requests it.

See [the protected-receiver force-stop experiment](docs/prototype/protected-receiver-force-stop.md) for the manual device procedure and evidence template.

## Implementation boundary

The action names, permission name, package names and receiver class in this prototype are implementation choices for the transport probe. Section 4 remains authoritative for command fields and protocol outcomes. The probe does not claim that force-stop delivery is reliable: only the receiver's durably recorded event count demonstrates delivery in a test run.
