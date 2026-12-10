# Section 3 — Shared Library and App Integration Contract

**Status:** Draft 0.7 — adapter gate-closure, registry-reconciliation and installed-participant discovery clarified; implementation verification outstanding
**Platform:** Android, minimum API 24  
**Related normative contract:** [Section 4 — Panel/App Protocol and State Contract](section-04-protocol.md)

This section defines the shared Android library boundary and the obligations of each participating replacement app. Section 4 remains authoritative for protocol envelopes, field names, enum values, ordering, authority, reachability, storage-record schemas, recovery rules and bounded protocol timing. This section must not create alternative names or semantics for those contracts.

The system has one purpose: allow the panel to request that a participating app enter OFF, so that library-managed background work is stopped. The panel cannot remotely restore an app. Restoration requires a deliberate, validated launcher launch on the device.

## 3.1 Scope and invariants

1. Each participating app has exactly two persisted operating states: `NORMAL` and `OFF`. There is no persisted intermediate, paused, suspended or partially-off state.
2. Only the app and its shared library enforce the gate. The panel requests OFF and displays reported outcomes; it does not control the app's process or directly cancel its work.
3. A panel request may cause an app to enter OFF. No panel command, notification, widget action, deep link, background receiver or external intent may restore NORMAL.
4. Restoration is allowed only after the library validates a deliberate launcher launch under the rules in Section 4.15.
5. The durable GateRecord is the source of truth for operating state. A process-local latch may close execution immediately, but it is not evidence that OFF was durably saved.
6. The gate must fail closed when initialization, storage readability or the supported GateRecord schema cannot be established.
7. The library must not kill its own process. It closes the gate, cancels registered work and closes the app's activities/task through supported lifecycle mechanisms.
8. App integrations must route background work through library-managed entry points. The guarantee applies to work the library can identify and control; it does not imply control over arbitrary third-party SDK processes or work that bypasses the library.
9. No privileged/system permission or device-owner role is assumed. The design uses ordinary Android app capabilities and a same-signature relationship between the panel and participating apps.

## 3.2 Component responsibilities

| Component | Owns | Must not own |
|---|---|---|
| Panel app | Installed-participant discovery from the CPANEL manifest marker (without a hardcoded package list or broad package visibility), user controls, consequence warnings, command dispatch, response validation, per-app display, local identity/order tracking and recovery-event receipt workflow | Directly enforcing another app's background gate or sending a restore command |
| Shared library | Gate persistence and reads, process-local gate latch, protocol receiver, storage recovery, background-work adapters, cleanup orchestration, OFF screen, launcher validation, restore orchestration, state reporting | App-specific business logic or assumptions about what user data must be saved |
| Participating app | App-specific callback logic, registration/configuration of managed work, consequence metadata, launcher activity and app-specific integration of library adapters | Duplicating the gate state machine, writing gate records independently or bypassing the gate for background work |
| Android platform | Process/activity lifecycle, protected broadcasts, package installation/update lifecycle, WorkManager and system scheduling primitives | Guaranteeing that arbitrary third-party SDK work is controlled by this library |

The app may provide app-specific information and behavior. The library owns the common OFF/restore enforcement path and the shared UI used when a user opens an app that remains OFF.

### 3.2.1 Installed-participant discovery

The panel must discover participating apps from the Android package manager. It must not maintain a hardcoded package-name inventory, seeded app list or remote package allowlist.

The panel app is the sole owner of the signature-level com.unpainllama.cpanel.permission.CONTROL permission. Participating apps request it through the shared library's merged manifest. The shared library contributes a no-op exported manifest receiver named ParticipantDiscoveryMarkerReceiver with the intent action com.unpainllama.cpanel.action.DISCOVER_PARTICIPANT, protected by that permission. The receiver declares metadata com.unpainllama.cpanel.PARTICIPANT_CONTRACT_VERSION = 1. Its purpose is package-manager discovery only; the panel must not broadcast the discovery action. The actual message receiver and protocol commands remain as defined in Section 4.

The panel declares an intent-based queries entry for the discovery action and queries matching broadcast receivers. It accepts only installed packages whose marker is enabled and exported, whose application is enabled, whose receiver requires the exact shared signature permission, for which PackageManager.checkPermission confirms that Android granted the permission to the candidate package, and whose marker contract version is supported. The panel excludes itself, de-duplicates by package name and obtains labels/icons from PackageManager. It must not request QUERY_ALL_PACKAGES.

The panel refreshes discovery when it becomes active, when it receives package add/remove/change/replace events while active, and on an explicit user refresh. Discovery identifies a candidate participant only. It does not establish reachability, operating state or authority; those are determined independently under Section 4. A discovered app's state must not be displayed as NORMAL or OFF until the required REPORT_STATE response has been processed under Section 4.7.

## 3.3 Required app integration

Every participating app must:

- Depend on the compatible shared-library version and declare the required library components and same-signature permission through its merged manifest.
- Include the shared library's installed-participant discovery marker in the merged manifest, including its enabled/exported receiver, exact signature permission and supported participant-contract metadata. The panel uses this marker for package-manager discovery; apps must not create a separate registration database.
- Extend the shared-library base `Application` class. A custom app `Application` must extend that base class rather than bypassing it.
- Use the device-protected gate initialization path before any app component can schedule or execute background work.
- Register the app's `GateCallbacks` implementation before any managed alarm registration is attempted. Gate initialization in `attachBaseContext()` must not invoke app callbacks or read the alarm inventory; inventory access occurs only after callback registration, as specified in Section 4.10.
- Use the library adapters for WorkManager, AlarmManager, services and receivers, and any other background entry points that the app uses.
- Mark the actual launcher activity so the library can validate the expected launcher component.
- Supply app-specific OFF consequence warning metadata/string resources where turning the app OFF has user-visible consequences.
- Avoid independent reads/writes of the GateRecord, AckJournal or PanelBindingRecord.
- Avoid direct background scheduling APIs where a library adapter exists. Static analysis must flag bypasses.
- Keep all participating components in the app's default process. Multiple-process operation is unsupported.

The merged manifest is the deployable contract. Build validation must inspect the merged manifest, not only the source manifest, because libraries and SDKs can contribute components and process declarations.

## 3.4 Application startup and gate initialization

The base `Application` performs gate initialization in `attachBaseContext()`:

1. Call `super.attachBaseContext(base)`.
2. Create the device-protected storage context with `createDeviceProtectedStorageContext()`.
3. Resolve the gate storage root from that context's `noBackupFilesDir`.
4. Load or initialize the gate synchronously before the override returns.
5. Publish the process-local gate view only after the storage outcome is known. If initialization is uncertain or storage cannot be read, keep the runtime gate closed.

This ordering is mandatory. Android initializes ContentProviders after `Application.attachBaseContext()` and before `Application.onCreate()`; therefore the initialized gate view must already be available to providers. A provider must not use that ordering as permission to perform ungated work. It must consult the gate before any operation that can schedule or execute background work.

The records must be in device-protected storage so the gate remains available during Direct Boot. Do not use credential-protected application storage for the gate records.

The startup path must not perform an unbounded disk wait. The initial initialization/read path is bounded by the storage rules in Section 4.8–4.11. When a retry is needed, startup recovery and pending-work retries must not block ordinary application startup. The gate remains enforced while those retries run.

A process must not treat a missing in-memory cache as NORMAL. Until a valid supported GateRecord has been loaded or created, protected entry points remain closed.

## 3.5 Durable state and process-local latch

The only persisted operating-state values are:

- `NORMAL`: the app may run its ordinary foreground and registered background behavior, subject to other app/platform restrictions.
- `OFF`: the app must not perform library-managed background work. A normal foreground experience is not entered until a validated launcher launch completes restoration.

The library maintains an in-memory runtime gate latch for immediate enforcement. The latch is process-local and is not an additional persisted operating state.

- When a TURN_OFF request is received, close the latch before beginning storage I/O.
- Keep the latch closed if the OFF write fails or storage remains unavailable.
- Do not report that OFF is confirmed unless the durable GateRecord and journal conditions make the response AUTHORITATIVE under Section 4.
- A later TURN_OFF request must retry the OFF persistence path even when the latch is already closed.
- After a validated restoration launch, do not open the gate until the NORMAL state has been durably written.
- A process restart reconstructs enforcement from the GateRecord; it does not inherit an in-memory latch from the previous process.

If the process dies after an OFF write failure, the on-disk GateRecord may still say NORMAL. The panel must retain the failed-transition warning and must not represent the failed OFF as confirmed. This is an unavoidable limit of non-privileged app control when durable storage is unavailable.

## 3.6 Persisted storage ownership

The shared library alone owns these records:

| Record | Purpose | Storage location |
|---|---|---|
| GateRecord | Persisted operating state, identity/revision, pending-work flags and recovery event | `control-state/` |
| AckJournal | Durable acknowledgement sequence reservation and installation identity alignment | `control-state/` |
| PanelBindingRecord | Currently bound panel installation identity | `control-state/` |
| AlarmRegistry | Deterministic inventory of app-managed AlarmManager PendingIntent identities, used to cancel alarms during OFF | `control-state/` |
| Initialization sentinel | Two-phase initialization marker | `initialization-state/` |

Both directories are siblings under the device-protected `noBackupFilesDir`. The library uses atomic replacement, integrity validation and per-record schema compatibility. AlarmRegistry is a separate versioned auxiliary record; it is not bound to GateRecord `installation_id` and is not a second source of operating state. Its entries identify alarms that may still be scheduled. The initialization sentinel is physically separate and is not deleted by ordinary cleanup, journal repair or GateRecord recovery.

The library must implement the five-step fresh initialization and the recovery matrix exactly as specified in Section 4.8–4.11. In particular:

- A valid supported GateRecord remains authoritative for operating state.
- A corrupt or missing GateRecord is recovered to OFF according to the sentinel matrix.
- An unsupported GateRecord is not interpreted, overwritten or migrated. The runtime gate remains closed and the app shows the update-required OFF screen.
- An unsupported AckJournal is left untouched. It must not by itself force the gate OFF when the GateRecord is valid.
- An unsupported AlarmRegistry is left untouched. The AlarmManager adapter must not overwrite it or claim that registered alarms were cancelled; while OFF, alarm receivers still enforce the closed gate. The resulting incomplete cancellation is represented through the existing cleanup pending/result contract, not a new storage or protocol enum.
- Missing/corrupt AlarmRegistry handling, inventory trust, and OFF cancellation are defined normatively in Section 4.10. The shared library must not infer an empty inventory when the callback is unregistered or the inventory declaration fails.
- An unsupported sentinel is left untouched; a valid GateRecord may still be used as specified in Section 4.10.
- Unsupported non-gate records must not be treated as ordinary corruption.

The application must exclude both `control-state/` and `initialization-state/` from backup and device transfer using the target-SDK-specific rules in Section 4.8. Uninstall/reinstall creates a fresh installation and starts in NORMAL after successful fresh initialization; app update preserves the existing operating state.

Apps must not create shadow copies of these records in preferences, databases, files, or SDK-managed storage.

## 3.7 Gate enforcement points

Every library-managed background entry point must check the gate immediately before starting work. A registration-time check alone is insufficient because the app may enter OFF after the work was registered.

The check must be applied to:

- WorkManager enqueue, execution and rescheduling paths.
- AlarmManager scheduling and alarm delivery.
- Started and bound services, including service restart paths.
- BroadcastReceivers, including manifest-declared receivers and dynamically registered receivers.
- JobScheduler or other scheduling mechanisms if an app uses them; direct use is prohibited unless a library adapter explicitly supports it.
- App-owned periodic work, retry loops, content observers, wake-lock acquisition and equivalent background triggers.
- Widget refresh/update work and ongoing-notification maintenance.
- Messaging entry points, including FCM where the app uses it.
- Any app-specific background component or SDK integration that can be routed through an app-owned wrapper.

If a work item is invoked while OFF, it must not perform the app's background operation. It should exit without rescheduling itself. A later deliberate restoration is responsible for re-registering the app's required work.

A work item already running when OFF begins must observe cancellation/gate closure and stop at the nearest safe cancellation point. Long-running app work must use cooperative cancellation and must not assume that a process kill will occur.

### 3.7.1 WorkManager

The library provides the supported WorkManager integration and a common library-owned tag for identifying managed work. The default OFF behavior cancels work registered through the library integration. A cancel-all-work behavior, where required by an app, is an explicit opt-in because it can affect work outside the gate's managed set.

The worker entry wrapper must check the gate before invoking app worker code. Work must not be re-enqueued while OFF. On restoration, the app's restore callback is responsible for scheduling the work it requires through the library integration.

Direct WorkManager enqueue paths that bypass the integration are prohibited and must be linted.

### 3.7.2 AlarmManager

The library provides an AlarmManager adapter backed by the versioned `AlarmRegistry` record in `control-state/`. The record contains its own schema version and integrity checksum, plus stable app-defined alarm keys mapped to the complete PendingIntent identity needed to recreate each cancellation token. The complete identity fields are defined in Section 4.8. See Section 4.10 for the normative inventory/rebuild and cancellation rules. For `getActivities()`, the adapter uses the final Intent as the documented matching key; Section 7.4 OFF-28 records retrieval and cancellation results by API level. A level where the recorded identity cannot recreate the original token must not enable this adapter path until the identity model is extended and verified.

Each app supplies `declaredAlarmInventory()` as a static set or deterministic pure function with no side effects, scheduling, background work, network or storage I/O. The declaration must have unique, non-blank keys and stable identities. It may be evaluated while OFF, after `GateCallbacks` registration, and its execution counts against the two-second cleanup budget. It must never be called during `attachBaseContext()`. An unregistered callback, thrown exception, invalid entry or deadline overrun means the inventory is unavailable, never an empty set.

The AlarmManager adapter checks the process-local runtime gate before inventory lookup or registry access. If the gate is closed, it immediately returns `GATE_CLOSED` and performs no inventory lookup, registry mutation or AlarmManager call. Otherwise, it accepts scheduling only for an identity that exactly matches an entry in the current declared inventory. Its adapter-local outcomes are `GATE_CLOSED`, `SCHEDULED`, `IDENTITY_NOT_DECLARED`, `INVENTORY_UNAVAILABLE`, `REGISTRY_REBUILD_PENDING`, `REGISTRY_UNSUPPORTED`, `REGISTRY_WRITE_FAILED`, and `PLATFORM_SCHEDULING_FAILED`. An undeclared identity, unavailable inventory, active registry rebuild, unsupported registry or registry-write failure prevents the platform scheduling call. `REGISTRY_REBUILD_PENDING` applies only while a rebuild attempt is active or its durable outcome has not yet been established. Once a rebuild attempt's durable write has failed, subsequent scheduling calls return `REGISTRY_WRITE_FAILED` until a new rebuild attempt begins; a failed attempt must not leave the adapter permanently reporting pending. The adapter durably writes/upserts the registry entry before invoking AlarmManager. A successful platform scheduling call returns `SCHEDULED`; a non-fatal platform scheduling exception returns `PLATFORM_SCHEDULING_FAILED` and leaves the durable registry entry intact. These are adapter API results, not protocol response enums. The rebuild behavior, trusted-inventory assumption, and OFF cancellation/cleanup flag transitions are defined only in Section 4.10.

The full `control-state/` directory, including AlarmRegistry, is excluded from backup and device transfer under Section 4.8. Alarm entries are not restored from backup. Alarms scheduled outside the library adapter are outside the guarantee and must be flagged by static analysis where detectable.

### 3.7.3 Services and receivers

Services and receivers must use library base classes or wrappers that gate their entry points before app code runs. The gate check applies to manifest and runtime registrations, service restarts, and receiver-triggered scheduling.

No service may declare a separate process. The merged manifest and runtime process inspection must detect unsupported multi-process declarations, including SDK- or WorkManager-introduced processes.

### 3.7.4 Third-party SDKs and unsupported work

The library cannot reliably stop work that a third-party SDK starts outside the app's registered adapters, uses its own process, or schedules through an unwrapped platform API. The app must disable or adapt such SDK functionality where possible.

The system does not claim to suspend all Android processes associated with an app, remove the package from memory, or prevent Android from delivering every platform callback. Its enforceable guarantee is that participating app code and background work routed through the library do not proceed while the gate is OFF.

## 3.8 TURN_OFF execution

The protocol receiver in the shared library accepts the package-targeted TURN_OFF request defined by Section 4. It validates the message and passes the command identifier into the OFF operation. The library does not expose a second app-specific implementation of the protocol state machine.

The required order is:

1. Validate the received command envelope and target package.
2. Close the process-local runtime gate immediately.
3. Attempt to persist `OFF` in the GateRecord.
4. Run the app's bounded `onTurnedOff()` callback and library cleanup according to the parallelism and retry rules below.
5. Close registered app activities and remove the app task.
6. Persist final pending-work flags/results when storage permits.
7. Build and return the protocol acknowledgement using the durable journal rules in Section 4.

The initial GateRecord state-write budget, storage retry schedule and overall receiver budget are defined only in Section 4.15. This section does not introduce alternative timeouts.

A repeated TURN_OFF is idempotent with respect to operating state. If the record is already OFF, the library still reports pending work and re-runs cleanup when `cleanup_pending = true`. An earlier failed OFF write must be retried even though the runtime latch is already closed.

If storage remains unavailable, the latch remains closed for the life of the process, but the library reports the persisted state and authority honestly. It must not fabricate a durable OFF record or durable acknowledgement sequence.

## 3.9 App callbacks and cleanup

Each app supplies a `GateCallbacks` implementation with two suspend functions:

- `onTurnedOff()`: save app-specific data that must be saved before OFF, stop app-specific background behavior, and perform app-specific preparation that should occur before library-managed resources are released.
- `onRestored()`: re-register app-specific background work and perform app-specific preparation required after NORMAL has been durably persisted.

The callback contract is bounded:

- `onTurnedOff()` has a one-second hard deadline and is cancelled when that deadline expires.
- `onRestored()` has the one-second hard deadline defined in Section 4.15.
- Callback code must be cancellation-cooperative and should save incrementally rather than defer all persistence until the end.
- Callback completion, failure or timeout is reported using the result vocabulary in Section 4.3. The library must not invent app-specific result enums for panel display.

The OFF callback begins immediately after the OFF state has been persisted. When the initial read/write path is unavailable and the bounded read-retry cycle is in progress, callback work may run in parallel with that retry, as specified in Section 4.15. It must not hold the GateRecord coordinator lock or read/write the GateRecord itself.

Library cleanup also runs in parallel with the storage retry. It cancels the library-managed resource set, with a default concurrency limit of eight concurrent cleanup operations. The limit is a library constant and may be tuned centrally; an app must not override it per operation. Cleanup has the two-second budget defined by Section 4.15. Activity closure follows cleanup and has its own 500 ms budget.

App callback code must not depend on resources that library cleanup may release. The callback is for app-specific save/stop work; the library cleanup phase is responsible for registered library-managed resources. Neither callback nor cleanup may block the other while holding a record lock.

A pending flag is cleared only after the corresponding work succeeds and the flag-clear write is durable. If clearing the flag fails, the flag remains true. A transient callback or cleanup return value must not override a durable pending flag. Startup retry of pending work is non-blocking and follows Section 4.16.

## 3.10 Activity and OFF-screen behavior

The library tracks app activities through `Application.ActivityLifecycleCallbacks`. The activity registry is process-local, tolerates an empty registry and is used only to close activities during OFF. It is not a source of operating-state truth.

When OFF is requested, the library closes registered activities and removes the app task within the bound in Section 4.15. It must not call process-kill APIs or require at least one activity to exist.

The shared library owns the OFF screen. It is the only foreground surface shown whenever normal app entry is blocked by the gate. Show it for each of these cases:

- The persisted GateRecord is OFF and the incoming launch is not accepted as a validated launcher restoration.
- Gate initialization or storage is unavailable, the GateRecord cannot be read, or a supported schema cannot be established. Fail closed and show the applicable storage/schema-specific message even if the incoming intent otherwise resembles a launcher launch.
- A launcher launch passes validation but persisting `NORMAL` fails. The gate remains closed and the OFF screen is shown; a valid launch token does not override failed persistence.
- A validated launch cannot proceed because the GateRecord or initialization sentinel has an unsupported schema. Show the specific update-required instruction and do not attempt a destructive reinstall or overwrite.

If `NORMAL` is durably persisted and only the subsequent restore callback/scheduling work fails, the persisted state is `NORMAL`; the app may enter its foreground experience while `restore_pending = true`. That case is shown as incomplete restoration, not as an OFF screen, because the state transition itself succeeded.

The OFF screen:

- Explains that the user must launch the app from its launcher to restore it when the persisted state is OFF.
- Provides a close action that finishes/removes the OFF screen task.
- Is excluded from normal gate enforcement so it can be displayed while OFF.
- Does not provide a restore button or any alternate restore action.
- Uses the specific update-required text for an unsupported GateRecord schema: “This app's stored gate format is newer than this app version. Update this app to continue; do not reinstall.”
- Uses the specific update-required text for an unsupported initialization sentinel as defined in Section 4.9–4.11.
- Uses the generic storage-unavailable guidance where the gate cannot be read or initialized: “Restart the device, or update this app, then try again.”

The OFF screen must not claim that OFF is durably confirmed when the GateRecord write failed. Where a distinction is useful, it must state that the app is not currently available and that its stored state could not be confirmed.

## 3.11 Validated restoration

A validated launcher launch is the only operation allowed to change persisted state from OFF to NORMAL. There is no remote restore API and no user-visible restore control on the OFF screen.

The shared library's `GateLaunchValidator` evaluates the incoming launch before allowing app entry:

- The intent action is `ACTION_MAIN`.
- The intent includes `CATEGORY_LAUNCHER`.
- The resolved component is the app's expected launcher activity component.
- The intent contains no unexpected extras.
- `savedInstanceState == null`.
- `FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY` may be considered as one signal, but is never sufficient by itself.
- Notification and widget entry points use distinct actions and do not qualify as launcher restoration.

Only the validator can construct a `ValidatedUserLaunch` token. The token is in-memory, one-time use and invalidated after use or process death. App code, an arbitrary activity or a received intent cannot construct or reuse it.

The restore sequence is:

1. Validate the launcher launch and issue the one-time token.
2. Read and validate the current GateRecord.
3. Persist `NORMAL` before opening the runtime gate.
4. If that write fails, keep the app OFF and show the OFF screen; do not execute normal app entry.
5. After durable NORMAL persistence, open the gate and invoke `onRestored()`.
6. If the callback fails or times out, retain `restore_pending = true`, report the incomplete restoration and retry non-blockingly on a later process start.
7. Re-register app-managed WorkManager work, alarms, services and other required background behavior through the library adapters as part of restoration.

A validated launcher launch does not bypass unsupported schema or unreadable storage. The app cannot restore until the library can safely read and write its supported GateRecord. Restoration failure does not create a third persisted operating state: the state remains OFF if the NORMAL write failed; if NORMAL was durably written but restore work is incomplete, the state is NORMAL and the durable `restore_pending` flag describes the incomplete work.

A process restart must not treat a previously issued token as valid. The user must make a new deliberate launcher launch if the app remains OFF.

## 3.12 Startup retries and app update behavior

At process startup, the library checks durable pending flags and retries eligible work without blocking ordinary startup. The gate is enforced before app entry points can run, regardless of whether retries are still in progress.

- `cleanup_pending`: retry library-managed cleanup.
- `off_callback_pending`: retry the unfinished OFF callback where the protocol's pending-work rules permit.
- `restore_pending`: retry the app's restore callback/scheduling work without requiring a new state transition.
- Clear each flag only after the work succeeds and its clear is durably saved.

An app update received through `MY_PACKAGE_REPLACED` preserves the existing GateRecord and does not change OFF to NORMAL. It must not automatically reschedule background work while OFF. If the app is NORMAL, ordinary app update behavior may proceed subject to the gate.

Uninstall/reinstall is treated as a new installation because the gate records are excluded from backup and removed with app data. A fresh successful initialization starts in NORMAL. Device backup/restore or device-to-device transfer must not transplant the old gate identity or OFF state.

## 3.13 Messaging integration

FCM is a future integration placeholder, not a requirement for the current shared-library release and not a prerequisite for freezing or accepting Sections 3 or 4. No participating app is currently required to adopt FCM-specific token or component lifecycle behavior.

When FCM integration is implemented for an app that uses it, the intended behavior is to delete the app's FCM token and disable its messaging service component while OFF, drop messages delivered while OFF without enqueueing follow-up work, and re-enable/re-register or refetch the token only after validated restoration. These are prospective integration requirements, not a claim that the current library already implements them. The same gate rule applies immediately to any messaging receiver that is already routed through the shared library.

This placeholder does not expand the guarantee to arbitrary vendor push SDKs or platform-managed delivery paths that the library cannot control.

## 3.14 API and ownership boundary

The following is the proposed source-level Kotlin API contract. It is sufficiently specific for implementation, but it is not implementation-verified: the repository currently contains no Kotlin source or Android project against which these declarations can be reconciled. Package names may be chosen by the implementation; names, types, nullability, suspend behavior and semantics below require explicit implementation review before release.

```kotlin
enum class PersistedState { NORMAL, OFF, UNKNOWN }
enum class StorageResult { AVAILABLE, UNAVAILABLE, UNSUPPORTED_SCHEMA }

data class GateSnapshot(
    val executionGateClosed: Boolean,
    val persistedState: PersistedState,
    val storageResult: StorageResult,
    val initialized: Boolean
)

data class AlarmIdentity(
    val key: String,
    val pendingIntentKind: PendingIntentKind, // BROADCAST, SERVICE, ACTIVITY or FOREGROUND_SERVICE
    val requestCode: Int,
    val action: String?,
    val dataUri: String?,
    val mimeType: String?,
    val intentIdentifier: String?, // null before API 29; otherwise exact Intent.identifier
    val packageName: String?,
    val componentName: String?,
    val categories: Set<String>
)

enum class PendingIntentKind {
    BROADCAST,
    SERVICE,
    ACTIVITY,
    FOREGROUND_SERVICE
}

enum class AlarmRegistrationResult {
    SCHEDULED,
    IDENTITY_NOT_DECLARED,
    INVENTORY_UNAVAILABLE,
    REGISTRY_WRITE_FAILED,
    REGISTRY_REBUILD_PENDING,
    REGISTRY_UNSUPPORTED,
    PLATFORM_SCHEDULING_FAILED
}

interface BackgroundGate {
    fun isOff(): Boolean
    fun snapshot(): GateSnapshot
    fun isInitialized(): Boolean

    suspend fun turnOff(commandId: String): TurnOffResult
    suspend fun restore(validatedLaunch: ValidatedUserLaunch): RestoreResult
    suspend fun retryPendingCleanup(): CleanupResult
    suspend fun reportState(
        queryId: String,
        panelInstanceId: String,
        recoveryReceiptId: String? = null
    ): StateReport
}

interface GateCallbacks {
    fun declaredAlarmInventory(): Set<AlarmIdentity>
    suspend fun onTurnedOff()
    suspend fun onRestored()
}
```

API semantics:

- `isOff(): Boolean` is a synchronous, non-blocking read of the **effective execution gate**, not a statement about durable persistence. It returns `true` whenever ordinary app/background execution is prohibited: persisted state is OFF, the process-local fail-closed latch is closed, or initialization/storage/schema uncertainty prevents safe entry. It must never return `false` merely because the last readable GateRecord says NORMAL when the runtime latch is closed.
- `snapshot(): GateSnapshot` exposes the distinction. `executionGateClosed` is the effective gate result; `persistedState` is the last trustworthy persisted state or UNKNOWN; `storageResult` uses exactly Section 4's values; `initialized` means a supported usable GateRecord was loaded/created and does not imply NORMAL or an open gate. A process can therefore report `executionGateClosed = true` and `persistedState = NORMAL` after an OFF write failure. That is not confirmed OFF.
- `isInitialized(): Boolean` is synchronous and non-blocking. It returns false until the library has established a usable supported GateRecord. It does not imply that the gate is open.
- `turnOff(commandId: String)` requires a non-null, non-blank opaque command ID and is suspendable. It returns a non-null `TurnOffResult`; operational/storage/callback/cleanup failure is represented in the result and correlated protocol acknowledgement, not by returning null.
- `restore(validatedLaunch: ValidatedUserLaunch)` requires a non-null, unused, unexpired in-memory token issued only by GateLaunchValidator. The token is consumed exactly once. An invalid/consumed token performs no state write and returns a failed restore result with `persistence_result = NOT_ATTEMPTED`.
- `retryPendingCleanup()` is suspendable and returns the non-null `CleanupResult` vocabulary from Section 4.3. Startup invokes it without blocking ordinary application entry; durable pending flags remain set until the work and flag-clear write both succeed.
- `reportState(queryId: String, panelInstanceId: String, recoveryReceiptId: String?)` requires non-null, non-blank query and panel-instance IDs; the receipt ID is nullable and, when present, must be non-blank. It is suspendable and returns a non-null `StateReport`. `panelInstanceId` is required for Section 4.5 binding and receipt eligibility. Receipt outcomes are represented by `receipt_result`, not thrown exceptions. `turnOff(commandId: String)` does not take a panel-instance ID; TURN_OFF is accepted independently of panel binding.
- `declaredAlarmInventory()` returns a non-null, immutable snapshot of the app's complete declared alarm identity set. It is a side-effect-free static declaration or deterministic pure function, may be called while OFF only after `GateCallbacks` registration, and must not start or schedule background work or perform I/O. It is never called from `attachBaseContext()`. Because it is a non-suspending app function and cannot be safely interrupted by the caller, the library invokes it on a dedicated bounded worker/executor and waits only for the remaining inventory/cleanup deadline. On timeout, the library abandons and permanently disregards that invocation's result, reports inventory unavailable, and does not block the main thread or create an unbounded new thread per call; a late return cannot retroactively validate the inventory. Its execution is included in the library's two-second cleanup budget. An unregistered callback, exception, invalid/duplicate key or deadline overrun means inventory unavailable, never an empty inventory; alarm scheduling returns `INVENTORY_UNAVAILABLE` and cleanup remains incomplete where durable storage permits. The worker pool is bounded: a still-running timed-out invocation is not force-killed or replaced by an unbounded worker; it occupies its worker slot until it exits, and subsequent inventory requests that cannot obtain a worker within their deadline return unavailable.
- The callback methods are suspend functions returning Kotlin `Unit` (non-null). Both `onTurnedOff()` and `onRestored()` have the one-second hard deadline defined in Section 4.15; the library cancels the callback at its deadline and maps callback completion/failure/timeout to Section 4's `callback_result` values. The inventory declaration is not a suspend callback and is governed by the separate two-second cleanup budget.

Exception and cancellation contract:

- Synchronous read methods `isOff()`, `snapshot()` and `isInitialized()` must not perform I/O and must not throw for storage or initialization failures; they return the fail-closed snapshot.
- A blank command/query/panel-instance/receipt identifier is a caller precondition violation and raises `IllegalArgumentException` before record mutation.
- Expected storage, callback and cleanup failures are contained in the defined result/report fields. The suspend API methods return non-null results and do not use null to mean failure.
- A caller-requested coroutine cancellation propagates as `CancellationException`. The library must first preserve gate closure and durable pending-work semantics. Internal deadline cancellation is distinguished from caller cancellation and is reported as `TIMED_OUT` where Section 4 defines that result.
- Non-fatal implementation exceptions are converted to the operation's existing FAILED/INCOMPLETE result and recorded in diagnostics. Fatal VM errors are not swallowed.
- Callback exceptions are caught by the library and mapped to `FAILED`; the callback deadline maps to `TIMED_OUT`. Neither result may clear its durable pending flag unless the completion and flag-clear write both succeed. An exception or invalid result from `declaredAlarmInventory()` is treated as incomplete cleanup, not as an empty inventory.

Result types are projections of Section 4's response contract, not independent enum vocabularies. `TurnOffResult`, `RestoreResult` and `StateReport` expose the applicable fields defined in Section 4.3–4.6. `CleanupResult` uses exactly `NOT_REQUIRED`, `COMPLETE` or `INCOMPLETE`, matching `cleanup_result`.

No Section 3 API may add a protocol command, persisted operating state, response kind, protocol result enum or restore path that is absent from Section 4. Adapter-local result values such as `AlarmRegistrationResult` are implementation API outcomes, not wire-protocol enums; their allowed values and effects are defined normatively in Section 4.10.


### Protocol vocabulary and reporting boundary

The library receiver handles exactly the two panel commands defined in Section 4.2: `TURN_OFF` and `REPORT_STATE`. It does not implement or accept a remote restore command. A `REPORT_STATE` may carry the optional `recovery_receipt_id`; the library processes it only under the binding and receipt rules in Section 4.5 and 4.13. Query-time writes are limited to the cases listed in Section 4.14.

The library must use Section 4's exact response kinds and field/result vocabulary, including `COMMAND_ACK`, `STATE_REPORT`, `UNSOLICITED_STATE`, `COMMAND_REJECTION`, `QUERY_REJECTION`, `persisted_state`, `storage_result`, `journal_aligned`, `persistence_result`, `callback_result`, `cleanup_result`, the three durable pending flags and the recovery/receipt fields. In particular, storage outcomes remain `AVAILABLE`, `UNAVAILABLE` or `UNSUPPORTED_SCHEMA`; the library must not map unsupported records to ordinary corruption or invent a fourth storage result. `NOT_ESTABLISHED` is a panel-derived authority value for unavailable or unsupported storage, not a value written into GateRecord or sent as an app-generated authority claim.

Authority and reachability are panel-derived indicators, not additional persisted app states. The panel derives authority as one of `AUTHORITATIVE`, `PROVISIONAL`, `ORDERING_UNCONFIRMED` or `NOT_ESTABLISHED` using the precedence in Section 4.7. The library supplies the underlying response fields, including `storage_result`, `journal_aligned` and `ack_sequence_durable`; it must not collapse these facts into a single Boolean. Reachability is also panel-local and follows the latest-request/valid-unsolicited rules in Section 4.7 and the 15-second command and query timeouts in Section 4.17.

A readable state in a non-authoritative response is not a confirmed state. The panel displays it as “Last reported”; the library must not add wording or a convenience API that implies a provisional, ordering-unconfirmed or not-established result is confirmed OFF or NORMAL.

## 3.15 Static analysis and runtime validation

The shared-library distribution must include lint/static-analysis checks for the following integration violations:

- The app's `Application` does not extend the shared-library base class.
- A component performs background work without a gate check.
- Direct WorkManager, AlarmManager, service or receiver scheduling bypasses the supported adapter.
- A worker, receiver, service or provider can execute app background code while OFF.
- A component declares a non-default process.
- The manifest declares unsupported multi-process WorkManager or SDK components.
- An app declares or uses an alternate restore entry point.
- App code attempts direct mutation of library-owned gate, journal, binding, AlarmRegistry or sentinel records.
- The merged manifest omits required library permissions/components or changes their required protection.
- An app's declared launcher component does not match the component used by launch validation.
- The app does not register its `GateCallbacks` implementation on the required startup path before managed adapter use.

A non-suspending inventory declaration cannot be forcibly cancelled safely. The implementation must execute it on a dedicated bounded worker/executor, wait no longer than the remaining inventory/cleanup deadline, abandon a timed-out invocation's result, and ignore any late return. It must not create an unbounded thread per invocation or block the main thread.

Runtime checks must fail closed where a required invariant cannot be established. Static analysis is not a substitute for runtime gate checks: reflection, manifest merging, SDK behavior and dynamic registration can evade static detection.

## 3.16 Explicit limitations

The integration contract does not promise to:

- Kill the app process or remove all of its memory.
- Stop arbitrary third-party SDK work that bypasses the shared library.
- Control components executing in another process.
- Prevent every Android system callback or platform-managed delivery attempt.
- Guarantee OFF persistence when device storage is unreadable or unwritable.
- Guarantee that a callback completes after its fixed deadline.
- Prove cancellation for a legacy or externally scheduled AlarmManager identity that the app does not supply through `declaredAlarmInventory()`; such an identity is outside the cancellation guarantee. Current-version scheduling through the library adapter cannot create an undeclared identity.
- Restore the app remotely or automatically after reboot/update.
- Preserve gate state across uninstall/reinstall, backup restore or device transfer.

The enforceable product guarantee is narrower: while the persisted gate is OFF, or while the process-local fail-closed latch is closed, participating app code and registered background work routed through the shared library must not proceed as ordinary background work. The user restores the app only by deliberately launching it from its launcher and passing validation.

## 3.17 Section 3 review checklist

Before this section can be frozen, implementation review must confirm:

- The base Application and ContentProvider ordering are valid on API 24 and later.
- The app's merged manifest enforces same-signature access and the single-process requirement.
- Every background entry point used by the app has a library adapter or a documented, testable exclusion.
- AlarmRegistry write-before-schedule; the `GATE_CLOSED` outcome before inventory, registry or platform work; explicit caller outcomes for undeclared/unavailable inventory, an active rebuild and a failed rebuild write (`REGISTRY_REBUILD_PENDING` versus `REGISTRY_WRITE_FAILED`), unsupported registry, registry-write failure and platform scheduling failure; PendingIntent identity round-trip; inventory-based rebuild for a missing/corrupt registry in NORMAL and OFF; valid-registry OFF completion based on cancellation of every recorded identity, with current-inventory cancellation best-effort; side-effect-free bounded inventory declaration; bounded OFF cancellation; durable `cleanup_pending` clearing after the applicable cancellation proof is complete; callback registration lint; and unsupported-schema handling are verified.
- OFF callback, cleanup, activity closure and final persistence follow the concurrency and time budgets in Section 4.15.
- The library owns all gate records, AlarmRegistry persistence and initialization/recovery behavior. GateCallbacks registration is required before managed adapter use. A closed runtime gate must produce `GATE_CLOSED` before any AlarmManager scheduling side effect.
- The OFF screen appears for every blocked foreground entry, including failed validated NORMAL persistence and unavailable/unsupported storage, and exposes no alternate restoration path.
- App update preserves OFF; validated launcher launch is the only restoration path.
- The proposed Kotlin signatures in 3.14 are reconciled line-by-line with actual source declarations and compiled callers before the shared library is released.
- Device-level verification covers API 24–30 backup behavior and API 31+ backup/device-transfer rules, plus the recovery and process-lifecycle cases assigned to the test plan.

Section 7 is expected to own the complete verification plan and test matrices. This checklist is an integration review aid, not a replacement for those tests.
