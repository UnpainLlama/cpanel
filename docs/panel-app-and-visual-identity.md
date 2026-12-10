# CPANEL panel app and visual identity

**Status:** Initial implementation baseline, December 2026  
**Platform:** Android, minimum API 24  
**Related normative contracts:** [Section 3 — Shared Library and App Integration Contract](section-03-shared-library.md) and [Section 4 — Panel/App Protocol and State Contract](section-04-protocol.md).

This document records the CPANEL-family visual identity and installed-participant discovery approach. It does not change Section 4 protocol commands, response fields, state authority or restoration rules.

## 1. Visual identity

### 1.1 Theme rule

The CPANEL family uses dark mode as its fixed product appearance. Apps do not switch to a light theme when Android's system appearance is set to light. Each app uses the shared dark foundation and may supply an app-specific accent colour.

Use Material 3 colour roles and shared tokens from `:cpanel-ui`. Avoid pure black as the general surface colour; layered charcoal surfaces preserve separation between the background, cards and elevated content. Android dynamic colour must not replace the fixed shared foundation.

### 1.2 Shared dark palette

| Role | Colour | Hex |
|---|---|---|
| Background | Deep charcoal | `#0C1016` |
| Surface | Charcoal | `#141B24` |
| Elevated surface / card | Blue charcoal | `#1B2531` |
| Primary text | Cool white | `#F3F6FA` |
| Secondary text | Muted slate | `#A9B4C2` |
| Outline / divider | Slate | `#536273` |

### 1.3 App accents

| App family role | Accent | Hex |
|---|---|---|
| CPANEL | Cobalt blue | `#8BA5FF` |
| Example productivity app | Violet | `#B69CFF` |
| Example media app | Coral | `#FF9A83` |

Accent assignments identify the app; they do not change the shared background, surface, text or status tokens. New accents must be checked for contrast on the dark surface and with text placed on accent-coloured controls.

### 1.4 Semantic status colours

| Meaning | Foreground | Container |
|---|---|---|
| NORMAL | `#65D6A0` | `#143A2B` |
| OFF | `#FFC96B` | `#3E3017` |
| ERROR / failed operation | `#FF8B91` | `#421F24` |

Every status must include a text label or other non-colour indicator. OFF is not an error; it is a distinct operating state and uses amber rather than error red. A transport timeout, unsupported schema or failed operation must not be presented as a confirmed app state.

### 1.5 Shared presentation rules

- Use Material 3 components and colour roles.
- Maintain the same typography scale, spacing rhythm, corner treatment and card hierarchy across the app family.
- Use app-specific accents sparingly for primary actions, selected navigation and small identity details.
- Use semantic status colours consistently across all apps.
- Keep text contrast high; never use accent colour alone to communicate status.
- Do not allow Android dynamic colour or system light mode to replace the fixed shared foundation.

## 2. Installed participating-app discovery

### 2.1 Requirement

The dashboard must show installed apps that participate in CPANEL. The app inventory must be discovered from Android's package manager, not maintained as package names in source code, resources, a database seed or a remote configuration file.

An app is a discoverable participant when its merged manifest exposes the supported CPANEL discovery marker contributed by `:cpanel-shared`.

### 2.2 Discovery marker

The panel app defines the signature-level CPANEL CONTROL permission as its sole permission owner. Participating apps receive the corresponding uses-permission declaration from the shared library. The shared library contributes an exported manifest receiver with:

- Action: `com.unpainllama.cpanel.action.DISCOVER_PARTICIPANT`
- Required receiver permission: `com.unpainllama.cpanel.permission.CONTROL`
- Metadata name: `com.unpainllama.cpanel.PARTICIPANT_CONTRACT_VERSION`
- Supported marker contract version: `1`

The discovery receiver is a no-op manifest marker. The panel finds it through `PackageManager.queryBroadcastReceivers()`; it must not send a discovery broadcast. Actual TURN_OFF and REPORT_STATE messages remain governed by Section 4.

Participating apps and CPANEL must use the same signing certificate for the shared signature permission. Discovery does not make an app authoritative or prove that it is reachable.

### 2.3 Package visibility and filtering

The panel declares an intent-based package-visibility query for the discovery action in its manifest's `<queries>` element. It does not request the broad `QUERY_ALL_PACKAGES` permission.

A package-manager result is accepted only when all of the following are true:

1. The receiver belongs to an installed package other than CPANEL itself.
2. The receiver is enabled and exported.
3. The receiver requires the exact CPANEL signature permission.
4. Android has granted that permission to the candidate package, confirming that its signing certificate matches the permission owner.
5. The application is enabled.
6. The receiver declares the supported marker contract version.

Results are de-duplicated by package name and sorted by displayed application label, with package name as a stable tie-breaker. The dashboard obtains the user-visible label and icon from Android package metadata.

### 2.4 Refresh behaviour

The panel performs discovery:
- when the dashboard enters the resumed/foreground state;
- after package-added, package-removed, package-changed or package-replaced broadcasts while the dashboard is active; and
- when the user requests a manual refresh.

The next foreground refresh picks up changes made while CPANEL was not running. The dashboard does not require the user to manually register, select or type a package name.

An installed app without the supported marker is not shown as a CPANEL participant. An unsupported marker version is ignored until the panel supports it.

### 2.5 Dashboard behaviour and authority boundary

Each discovered entry shows the installed app's label, package name and launcher icon. Selecting an entry launches that app through its launcher intent. The `DISCOVERED` label means only that the package exposes the supported marker.

Discovery is not a state query. It does not imply that the app is reachable, that its gate is NORMAL or OFF, or that a reported state is authoritative. The dashboard must use the Section 4 REPORT_STATE protocol and its authority/reachability rules before showing operating-state claims.

The initial dashboard implementation provides discovery, refresh, search and app launch. It does not enable TURN_OFF controls until the production shared library and protocol handling are implemented and validated. The transport probe is not a substitute for those capabilities.

## 3. Android implementation notes

- Minimum SDK remains API 24.
- Use an intent query rather than `QUERY_ALL_PACKAGES`, following [Android package visibility guidance](https://developer.android.com/training/package-visibility/declaring).
- Keep the same-signature permission definition consistent; see [Android custom permission guidance](https://developer.android.com/guide/topics/permissions/defining).
- Keep marker strings and contract version in `:cpanel-contract`; keep the manifest marker in `:cpanel-shared`.
- Keep theme tokens and the Material 3 dark colour scheme in `:cpanel-ui`.
- CI compiles all shared modules and the panel app, and runs participant-discovery policy unit tests.

## 4. Initial implementation status

| Capability | Status |
|---|---|
| Dark Material 3 theme and shared tokens | Implemented in `:cpanel-ui` |
| Participant discovery marker | Implemented in `:cpanel-shared` |
| Shared discovery identifiers and filtering policy | Implemented in `:cpanel-contract` |
| Installed-app discovery in panel | Implemented in `:cpanel-app` |
| Refresh on resume and package events | Implemented in `:cpanel-app` |
| Dashboard search and app launch | Implemented in `:cpanel-app` |
| Production REPORT_STATE / TURN_OFF protocol client | Not implemented yet |
| GateRecord authority, acknowledgements and recovery receipt handling | Not implemented yet |
| Production shared-library gate, adapters and OFF screen | Not implemented yet |
| Physical-device/API/OEM verification of the production app | Not run |
