# Section 3 — Shared Library and App Integration Contract

**Status:** Draft 0.1 — for review; not frozen  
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
| Panel app | App discovery, user controls, consequence warnings, command dispatch, response validation, per-app display, local identity/order tracking and recovery-event receipt workflow | Directly enforcing another app's background gate or sending a restore command |
| Shared library | Gate persistence and reads, process-local gate latch, protocol receiver, storage recovery, background-work adapters, cleanup orchestration, OFF screen, launcher validation, restore orchestration, state reporting | App-specific business logic or assumptions about what user data must be saved |
| Participating app | App-specific callback logic, registration/configuration of managed work, consequence metadata, launcher activity and app-specific integration of library adapters | Duplicating the gate state machine, writing gate records independently or bypassing the gate for background work |
| Android platform | Process/activity lifecycle, protected broadcasts, package installation/update lifecycle, WorkManager and system scheduling primitives | Guaranteeing that arbitrary third-party SDK work is controlled by this library |

The app may provide app-specific information and behavior. The library owns the common OFF/restore enforcement path and the shared UI used when a user opens an app that remains OFF.

## 3.3 Required app integration

Every participating app must:

- Depend on the compatible shared-library version and declare the required library components and same-signature permission through its merged manifest.
- Extend the shared-library base `Application` class. A custom app `Application` must extend that base class rather than bypassing it.
- Use the device-protected gate initialization path before any app component can schedule or execute background work.
- Register the app's `GateCallbacks` implementation.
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
| Initialization sentinel | Two-phase initialization marker | `initialization-state/` |

Both directories are siblings under the device-protected `noBackupFilesDir`. The library uses atomic replacement, integrity validation and per-record schema compatibility. The initialization sentinel is physically separate and is not deleted by ordinary cleanup, journal repair or GateRecord recovery.

The library must implement the five-step fresh initialization and the recovery matrix exactly as specified in Section 4.8–4.11. In particular:

- A valid supported GateRecord remains authoritative for operating state.
- A corrupt or missing GateRecord is recovered to OFF according to the sentinel matrix.
- An unsupported GateRecord is not interpreted, overwritten or migrated. The runtime gate remains closed and the app shows the update-required OFF screen.
- An unsupported AckJournal is left untouched. It must not by itself force the gate OFF when the GateRecord is valid.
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

The library provides an AlarmManager adapter with a persisted, deterministic registry of app-managed alarms. OFF cancels the registered alarms. The registry must support deterministic reconstitution and must not depend on retaining an in-memory-only PendingIntent list.

On restoration, the app's restore callback re-registers the alarms it requires through the adapter. Alarms not registered through the library are outside the guarantee and must be flagged by static analysis where detectable.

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
- `onRestored()` has the bounded restore callback deadline defined by the shared callback contract; the same one-second limit applies.
- Callback code must be cancellation-cooperative and should save incrementally rather than defer all persistence until the end.
- Callback completion, failure or timeout is reported using the result vocabulary in Section 4.3. The library must not invent app-specific result enums for panel display.

The OFF callback begins immediately after the OFF state has been persisted. When the initial read/write path is unavailable and the bounded read-retry cycle is in progress, callback work may run in parallel with that retry, as specified in Section 4.15. It must not hold the GateRecord coordinator lock or read/write the GateRecord itself.

Library cleanup also runs in parallel with the storage retry. It cancels the library-managed resource set, with a default concurrency limit of eight concurrent cleanup operations. The limit is a library constant and may be tuned centrally; an app must not override it per operation. Cleanup has the two-second budget defined by Section 4.15. Activity closure follows cleanup and has its own 500 ms budget.

App callback code must not depend on resources that library cleanup may release. The callback is for app-specific save/stop work; the library cleanup phase is responsible for registered library-managed resources. Neither callback nor cleanup may block the other while holding a record lock.

A pending flag is cleared only after the corresponding work succeeds and the flag-clear write is durable. If clearing the flag fails, the flag remains true. A transient callback or cleanup return value must not override a durable pending flag. Startup retry of pending work is non-blocking and follows Section 4.16.

## 3.10 Activity and OFF-screen behavior

The library tracks app activities through `Application.ActivityLifecycleCallbacks`. The activity registry is process-local, tolerates an empty registry and is used only to close activities during OFF. It is not a source of operating-state truth.

When OFF is requested, the library closes registered activities and removes the app task within the bound in Section 4.15. It must not call process-kill APIs or require at least one activity to exist.

The shared library owns the OFF screen. The OFF screen:

- Appears only when an OFF app is opened through an unqualified launch that does not satisfy the validated-restore path.
- Explains that the user must launch the app from its launcher to restore it.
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

For an app that uses Firebase Cloud Messaging, the OFF integration is:

- Delete the app's FCM token when OFF is processed.
- Disable the app's messaging service component while OFF.
- Drop messages delivered to the app while OFF; do not enqueue follow-up work that violates the gate.
- Re-enable the component and re-register/refetch the token after validated restoration.

FCM support is conditional on the app using FCM. This subsection records the intended integration point; it does not expand the guarantee to arbitrary vendor push SDKs or platform-managed delivery paths that the library cannot control.

## 3.14 API and ownership boundary

The shared library exposes one supported gate view and one callback contract to participating app code. Method names below describe the required API surface; exact Kotlin package names and binary signatures are implementation details to be fixed before library release.

| API surface | Required behavior | Caller/owner |
|---|---|---|
| `BackgroundGate.isOff()` | Synchronous read of the initialized in-process gate view; returns the fail-closed result while initialization is uncertain | App code and library adapters |
| `BackgroundGate.turnOff(commandId)` | Execute the protocol-triggered OFF operation and return a `TurnOffResult` projection | Library protocol receiver |
| `BackgroundGate.restore(validatedLaunch)` | Execute restoration only with a valid, unused `ValidatedUserLaunch`; return `RestoreResult` | Library launcher integration |
| `retryPendingCleanup()` | Retry durable pending work without blocking ordinary startup | Library lifecycle integration |
| `reportState(queryId, recoveryReceiptId?)` | Produce the `StateReport` projection and process receipt/expiry rules | Library protocol receiver |
| `isInitialized()` | Report whether a supported, usable gate initialization has completed; it must not imply NORMAL | Library diagnostics and tests |
| `GateCallbacks.onTurnedOff()` | App-specific bounded OFF callback | Participating app |
| `GateCallbacks.onRestored()` | App-specific bounded restore callback | Participating app |

`isOff()` is a synchronous cached read. A separate blocking `isOffBlocking()` API is not part of the contract. The gate's initialization and persistence operations are owned by the library and must not be reimplemented by app modules.

The public result types are projections of Section 4's response contract:

- `TurnOffResult` carries the TURN_OFF command outcome, state-transition persistence result, callback/cleanup results, storage/pending-work information and correlated acknowledgement.
- `RestoreResult` carries the launch-triggered RESTORE outcome, state-transition persistence result and durable pending flags; restore outcomes may also be reported as `UNSOLICITED_STATE`.
- `StateReport` is the normalized projection used for `STATE_REPORT` and `UNSOLICITED_STATE`.
- `CleanupResult` uses exactly `NOT_REQUIRED`, `COMPLETE` or `INCOMPLETE`, matching Section 4's `cleanup_result`.

No Section 3 API may add a command, persisted operating state, response kind, result enum or restore path that is absent from Section 4.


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
- App code attempts direct mutation of library-owned gate, journal, binding or sentinel records.
- The merged manifest omits required library permissions/components or changes their required protection.
- An app's declared launcher component does not match the component used by launch validation.

Runtime checks must fail closed where a required invariant cannot be established. Static analysis is not a substitute for runtime gate checks: reflection, manifest merging, SDK behavior and dynamic registration can evade static detection.

## 3.16 Explicit limitations

The integration contract does not promise to:

- Kill the app process or remove all of its memory.
- Stop arbitrary third-party SDK work that bypasses the shared library.
- Control components executing in another process.
- Prevent every Android system callback or platform-managed delivery attempt.
- Guarantee OFF persistence when device storage is unreadable or unwritable.
- Guarantee that a callback completes after its fixed deadline.
- Restore the app remotely or automatically after reboot/update.
- Preserve gate state across uninstall/reinstall, backup restore or device transfer.

The enforceable product guarantee is narrower: while the persisted gate is OFF, or while the process-local fail-closed latch is closed, participating app code and registered background work routed through the shared library must not proceed as ordinary background work. The user restores the app only by deliberately launching it from its launcher and passing validation.

## 3.17 Section 3 review checklist

Before this section can be frozen, implementation review must confirm:

- The base Application and ContentProvider ordering are valid on API 24 and later.
- The app's merged manifest enforces same-signature access and the single-process requirement.
- Every background entry point used by the app has a library adapter or a documented, testable exclusion.
- OFF callback, cleanup, activity closure and final persistence follow the concurrency and time budgets in Section 4.15.
- The library owns all gate records and initialization/recovery behavior.
- The OFF screen and launcher validator expose no alternate restoration path.
- App update preserves OFF; validated launcher launch is the only restoration path.
- The API names and exact Kotlin signatures in 3.14 are reconciled with the implementation before the shared library is released.
- Device-level verification covers API 24–30 backup behavior and API 31+ backup/device-transfer rules, plus the recovery and process-lifecycle cases assigned to the test plan.

Section 7 is expected to own the complete verification plan and test matrices. This checklist is an integration review aid, not a replacement for those tests.
