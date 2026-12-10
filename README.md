# CPANEL Android app suite

CPANEL is the Android control-panel application for a family of participating replacement apps. The panel discovers installed participants through Android package metadata; installed package names are not hardcoded.

## Modules

- **cpanel-app** — CPANEL application and installed-participant dashboard.
- **cpanel-contract** — shared discovery identifiers and framework-independent filtering policy.
- **cpanel-shared** — Android library included by participating apps; currently contributes the discovery marker and is the production shared-library implementation area.
- **cpanel-ui** — shared dark Material 3 theme tokens and theme.
- **gate-library**, **receiver-probe**, **sender-probe** — isolated protected-receiver transport experiment; these are not the production gate implementation.

## Dashboard discovery

A participating app adds `:cpanel-shared` as a dependency. Its merged manifest exposes the CPANEL discovery marker. CPANEL queries only packages matching that marker, validates its signature permission and contract version, then displays the installed app label and icon. Package add/remove/change events and dashboard resume trigger a refresh.

There is no hardcoded list, seed inventory, manual registration flow or `QUERY_ALL_PACKAGES` request. Apps without the CPANEL shared-library marker are not participants and are not shown.

## Theme

The suite uses a fixed dark Material 3 foundation from `:cpanel-ui`, independent of the Android system appearance. CPANEL uses cobalt blue; participating apps may supply their own accent while retaining shared charcoal surfaces, typography and semantic status colours. See [the panel app and visual identity specification](docs/panel-app-and-visual-identity.md).

## Implementation boundary

The first dashboard slice provides participant discovery, search, refresh and launching a selected participating app. It does not yet implement the production `REPORT_STATE`/`TURN_OFF` client, GateRecord authority, acknowledgements, recovery receipts or the production OFF gate. The transport probe does not establish these capabilities. Implementation must follow Sections 3 and 4 before CPANEL can display confirmed operating states or enable control actions.

## Build

Prerequisites: JDK 17 and Android SDK Platform 37.2 (API 37).

```sh
sh ./gradlew :cpanel-contract:testDebugUnitTest :cpanel-app:assembleDebug :cpanel-shared:assembleDebug :cpanel-ui:assembleDebug :gate-library:testDebugUnitTest :receiver-probe:assembleDebug :sender-probe:assembleDebug
```

GitHub Actions runs the discovery policy unit tests and builds the app, shared modules and probe APKs. Build success does not replace real-device verification.

## Transport probe

The protected receiver and force-stop experiment is documented in [docs/prototype/protected-receiver-force-stop.md](docs/prototype/protected-receiver-force-stop.md). It remains separate from the production shared library.
