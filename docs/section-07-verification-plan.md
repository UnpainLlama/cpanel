# Section 7 — Verification Plan and Acceptance Criteria

**Status:** Draft 0.6 — gate-closure and registry-reconciliation outcomes expanded; execution evidence not yet available  
**Platform:** Android, minimum API 24  
**Normative references:** Section 3 — Shared Library and App Integration Contract; Section 4 — Panel/App Protocol and State Contract

This section defines how the panel, shared library and participating replacement apps are verified. It is a test specification, not evidence that tests have passed. Test cases must be executed against the implementation and on physical Android devices before the relevant release is accepted.

Section 4 remains authoritative for command/response fields, enum values, state ordering, authority, reachability, storage semantics and timing limits. Section 3 remains authoritative for app integration, library ownership, gate enforcement, callback behavior, alarm registration and validated restoration. Section 7 defines tests and acceptance evidence only; it must not introduce new runtime behavior or relax either contract.

## 7.1 Test strategy and evidence rules

Verification is performed at four levels:

1. **Unit tests:** deterministic tests for pure state logic, validators, record codecs, ordering, registries and retry/coalescing decisions.
2. **Android instrumentation tests:** tests on an Android runtime for lifecycle ordering, application components, permissions, PendingIntent/AlarmManager behavior, WorkManager, activities, tasks and storage.
3. **Panel/app integration tests:** tests with separately installed, correctly signed panel and participating app packages, including negative authorization and protocol-corruption cases.
4. **Physical-device tests:** tests on actual devices for reboot, force-stop/process death, Direct Boot, backup/restore, device transfer, OEM behavior and measured timing.

Use deterministic clocks, injectable storage failures, controllable callback completion and explicit crash points in unit/instrumentation environments. Do not simulate a physical-device acceptance result with a mock. A simulated result and a physical-device result must be recorded separately.

Each executed test records:

- Test ID and contract subsection.
- App/library/panel build identifiers and source commit.
- Device manufacturer/model, Android release/API level, targetSdkVersion and relevant OEM configuration.
- Preconditions and exact action sequence.
- Expected result and observed result.
- Wall-clock and monotonic timing measurements where timing is relevant.
- Logs/diagnostics with secrets and personal data removed.
- Evidence artifact references (test report, log, screenshot or recording).
- Outcome: PASS, FAIL, BLOCKED or NOT_APPLICABLE, with a reason for the latter two.

A test is PASS only when the observable result matches every stated acceptance condition. A timeout, missing log, ambiguous status or unavailable test fixture is not a pass.

### 7.1.1 Global invariants checked by every relevant group

- Persisted operating state has exactly two values: NORMAL and OFF. UNKNOWN is a reporting value for unreadable/unestablished storage, not a third persisted operating state.
- A process-local closed execution gate is not equivalent to confirmed persisted OFF.
- The panel can request OFF but cannot remotely restore NORMAL.
- Only a deliberate, validated launcher launch can initiate restoration.
- Every managed background entry point checks the effective gate immediately before app work executes.
- Non-authoritative protocol responses cannot be displayed as confirmed OFF or NORMAL.
- A non-authoritative but readable state is displayed as Last reported.
- Reachability and authority remain separate indicators.
- An unsupported GateRecord is never overwritten, migrated or treated as ordinary corruption.
- Pending-work flags remain set until the work and the corresponding flag-clear write both succeed durably.
- No test may rely on process self-termination as the mechanism that enforces OFF.



### 7.1.2 Section 3 requirement traceability

Every Section 3 subsection has at least one verification destination. The detailed acceptance criteria remain in the referenced test rows; this table is a navigation matrix, not a substitute for those tests.

| Section 3 requirement | Verification coverage |
|---|---|
| 3.1 Scope and invariants | Global invariants in 7.1.1; API-01; RES-02–RES-10; PRO-09–PRO-12. |
| 3.2 Component responsibilities | INT-01–INT-09; PRO-01–PRO-04; OFF-16. |
| 3.3 Required app integration | INT-01–INT-09; INT-10–INT-20; OFF-01–OFF-16. |
| 3.4 Application startup and gate initialization | INT-01–INT-02; INIT-01–INIT-07; INIT-14; API-01. |
| 3.5 Durable state and process-local latch | API-01; REL-01–REL-03; REL-08; REL-22. |
| 3.6 Persisted storage ownership and recovery | INIT-01–INIT-18; REC-01–REC-16; REL-05, REL-07, REL-12. |
| 3.7 Gate enforcement and adapters | OFF-01–OFF-34; INT-11–INT-13, INT-20; REL-02–REL-03. |
| 3.8 TURN_OFF execution | PRO-01, PRO-06, PRO-13; REL-01–REL-03, REL-07–REL-08, REL-16–REL-17, REL-22. |
| 3.9 App callbacks and cleanup | OFF-13–OFF-14; RES-11–RES-12; REL-13–REL-14; API-06. |
| 3.10 Activities and OFF screen | OFF-15; OFF-21–OFF-24; REL-15. |
| 3.11 Validated restoration | RES-01–RES-12; PRO-20; REL-04, REL-13. |
| 3.12 Startup retries and app update | INIT-02, INIT-09, INIT-13; OFF-14; REL-02–REL-04, REL-09, REL-11–REL-12, REL-16. |
| 3.13 Messaging integration placeholder | Future scope only; no FCM-specific current-release acceptance test is required until messaging integration is promoted from placeholder to implementation scope. Existing routed messaging entry points are covered by OFF-09/OFF-16. |
| 3.14 API and ownership boundary | API-01–API-06; OFF-17–OFF-34; PRO-02, PRO-04, PRO-18. |
| 3.15 Static analysis and runtime validation | INT-10–INT-20; OFF-01–OFF-16; RES-02–RES-08. |
| 3.16 Explicit limitations | OFF-16, OFF-19; REL-10, REL-20; 7.8 physical-device scenarios. |
| 3.17 Section 3 review checklist | Aggregate evidence from INT, INIT, OFF, RES, PRO, REL and 7.8; source/build reconciliation remains blocked until those project files exist. |

## 7.2 Integration and packaging

**Purpose:** prove that each app is actually wired to the shared library and that Android enforces the intended package boundary.

| Test ID | Scenario | Required result |
|---|---|---|
| INT-01 | Participating app Application inheritance | The concrete Application extends the library base Application. Gate initialization runs after super.attachBaseContext() and before attachBaseContext() returns. |
| INT-02 | ContentProvider startup ordering | A provider initialized before Application.onCreate() observes the initialized gate view. It cannot perform background work when the gate is closed or initialization is uncertain. |
| INT-03 | Merged manifest inspection | The merged manifest contains the required receiver, signature-level permission declaration/use, expected exported/protection settings and launcher metadata. |
| INT-04 | Signature permission positive case | A correctly signed panel can send the package-targeted commands and receive permitted responses. |
| INT-05 | Signature permission negative case | An app signed with a different key cannot invoke the protected receiver. Rejection occurs at the Android permission boundary, before app-level protocol handling. No app-generated UNAUTHORIZED_SENDER rejection is expected. |
| INT-06 | Package targeting and discovery | Commands are explicitly targeted to the intended package. The panel can discover installed participating apps under Android package-visibility rules. |
| INT-07 | Single-process inspection | No participating app component, SDK component or WorkManager configuration declares or starts a secondary process. Static and runtime checks detect a deliberate violation. |
| INT-08 | App without a custom Application | The build/lint checks reject an app that does not extend the library base Application. |
| INT-09 | App update manifest merge | A normal build and an update build retain the required library components and do not accidentally remove or weaken their permission protection. |
| INT-10 | Lint rule: base Application inheritance | Negative fixture omitting the library base Application is flagged; compliant fixture passes. |
| INT-11 | Lint rule: ungated background entry point | Negative fixture with a worker/component lacking a gate check is flagged; compliant fixture passes. |
| INT-12 | Lint rule: direct scheduler bypass | Negative fixture calling a prohibited direct WorkManager/AlarmManager/service/receiver scheduling path is flagged; compliant adapter path passes. |
| INT-13 | Lint rule: app code reachable while OFF | Negative fixture permits worker/receiver/service/provider app logic while OFF and is flagged; compliant gate-first wrapper passes. |
| INT-14 | Lint rule: secondary process declaration | Negative fixture declaring a non-default process is flagged; compliant single-process fixture passes. |
| INT-15 | Lint rule: multi-process SDK/WorkManager component | Negative fixture introduces unsupported multi-process SDK/WorkManager configuration and is flagged; compliant merged manifest passes. |
| INT-16 | Lint rule: alternate restore entry point | Negative fixture adds a notification/deep-link/receiver restore path and is flagged; only validated launcher flow passes. |
| INT-17 | Lint rule: direct record mutation | Negative fixture directly mutates GateRecord/AckJournal/PanelBindingRecord/AlarmRegistry/sentinel and is flagged; library-owned access passes. |
| INT-18 | Lint rule: merged-manifest permission/component integrity | Negative fixture removes or weakens a required merged-manifest permission/component and is flagged; compliant merged manifest passes. |
| INT-19 | Lint rule: launcher component mismatch | Negative fixture's declared launcher differs from the validator's expected component and is flagged; matching fixture passes. |
| INT-20 | Lint rule: missing GateCallbacks registration | Negative fixture does not register a GateCallbacks implementation before managed adapter use and is flagged; compliant fixture registers the callbacks at the prescribed startup point before inventory or adapter calls. |

**Acceptance:** every participating app passes the positive integration tests and the negative permission/process checks. A source manifest inspection alone is insufficient; INT-03 and INT-09 use the final merged manifest from the packaged APK.



### 7.2.1 Public Kotlin API contract

| Test ID | Scenario | Required result |
|---|---|---|
| API-01 | `isOff()` and `snapshot()` after OFF write failure | Inject failure of the OFF state write while the last trustworthy GateRecord remains NORMAL. `isOff()` returns true and `snapshot()` returns `executionGateClosed = true`, `persistedState = NORMAL`, and the trustworthy storage result. Both accessors are synchronous, non-blocking and perform no I/O. No output claims durable OFF. |
| API-02 | Blank command ID | Call `turnOff("")` and a whitespace-only command ID. Each throws `IllegalArgumentException` before any GateRecord/journal mutation. |
| API-03 | Blank query and panel instance IDs | Call `reportState` with a blank query ID and with a blank panelInstanceId. Each throws `IllegalArgumentException` before binding, receipt or journal mutation. |
| API-04 | Blank recovery receipt ID | Supply a blank/whitespace recoveryReceiptId. The call throws `IllegalArgumentException` before receipt or GateRecord mutation. |
| API-05 | Caller coroutine cancellation | Cancel the caller's coroutine during a suspend operation. `CancellationException` propagates; gate closure and pending-work/durable-state semantics are preserved. |
| API-06 | Internal deadline cancellation | Force an app callback to exceed its deadline. The library maps its internal cancellation to TIMED_OUT, not caller `CancellationException`; the relevant durable pending flag remains set. |

## 7.3 Initialization and persisted-record recovery

**Purpose:** verify the device-protected record layout, five-step initialization, per-record schema behavior and Section 4.11 recovery matrix.

| Test ID | Scenario | Required result |
|---|---|---|
| INIT-01 | Fresh installation | The five initialization steps complete in the prescribed order. The initial GateRecord is NORMAL at revision zero and shares its installation_id with AckJournal. No authoritative acknowledgement is issued before initialization completes. |
| INIT-02 | Process death after each initialization step | Restart follows the INITIALIZING/INITIALIZED rules. A valid GateRecord is preserved where required; a missing GateRecord with INITIALIZING produces a new installation identity and OFF recovery. No stale identity is reused. |
| INIT-03 | Valid GateRecord with missing/corrupt sentinel | GateRecord state and identity are preserved; the sentinel is rebuilt using its two-phase write and the appropriate informational recovery event is reported. |
| INIT-04 | Unsupported sentinel with valid GateRecord | GateRecord is used as specified; unsupported sentinel bytes remain untouched and no sentinel-rebuild event is emitted. |
| INIT-05 | Missing or corrupt GateRecord | The matrix produces the prescribed OFF recovery for each sentinel condition. Any required stale supported journal deletion precedes identity regeneration. |
| INIT-06 | Unsupported GateRecord | Record bytes remain unchanged. No migration, overwrite or recovery occurs. Gate remains closed and the specific update-required OFF screen is shown. |
| INIT-07 | Unreadable GateRecord/storage | Gate remains closed. No fabricated NORMAL/OFF confirmation or authoritative identity/order update is produced. Storage-unavailable reporting follows Section 4. |
| INIT-08 | Unsupported AckJournal with valid GateRecord | Journal remains untouched. GateRecord state remains readable; journal_aligned is false and durable acknowledgement sequence is unavailable. The runtime gate is not closed solely due to this condition. |
| INIT-09 | Missing/corrupt AckJournal | Journal-loss recovery and installation identity reset follow Section 4.12. The old identity is not used for durable acknowledgements after reset. |
| INIT-10 | Missing, corrupt or unsupported PanelBindingRecord | Missing/corrupt records are treated as unbound and a valid receipt-free query can establish binding. Unsupported bytes remain untouched; rebind and receipt processing are unavailable until a compatible version runs. |
| INIT-11 | Missing/corrupt AlarmRegistry | With a valid supported GateRecord and registered callback, rebuild from the complete declared inventory in either NORMAL or OFF. NORMAL persists it as the scheduling baseline; OFF cancels every declared identity and clears cleanup_pending only after all cancellation and durable writes succeed. |
| INIT-12 | Unsupported AlarmRegistry | Record remains untouched. Alarm adapter refuses registry-backed scheduling/cancellation. storage_result and journal authority are not changed by this auxiliary-record problem. If OFF, cleanup remains pending and alarm deliveries remain gated. |
| INIT-13 | Atomic replacement interruption | Inject process death and write failures before, during and after record replacement. A partially written record is never accepted as valid; recovery follows the corresponding record rules. |
| INIT-14 | Direct Boot | With credential-protected storage unavailable, the library can read the device-protected gate and enforces OFF before protected components execute. |
| INIT-15 | Backup exclusion | GateRecord, AckJournal, PanelBindingRecord, AlarmRegistry and initialization sentinel are absent after cloud restore and device-to-device transfer. |
| INIT-16 | Unsupported-journal abort during recovery | With a missing or corrupt GateRecord and an unsupported AckJournal, recovery leaves journal bytes untouched, does not mint or adopt a new identity, closes the gate and reports storage_result = UNAVAILABLE. |
| INIT-17 | AlarmRegistry inventory rebuild in NORMAL and OFF | Missing/corrupt registry is rebuilt from declaredAlarmInventory() after callback registration in both states. NORMAL persists the trusted inventory as scheduling baseline; OFF cancels all declared identities and clears cleanup_pending after successful cancellation and durable flag/registry writes. |
| INIT-18 | AlarmRegistry across journal-loss identity reset | A valid registry is unchanged when journal loss resets GateRecord installation_id; there is no registry rebind or registry identity field. |

**Acceptance:** every GateRecord/sentinel combination in Section 4.11 is covered individually by REC-01 through REC-16. Record-level compatibility tests verify bytes before and after the operation to prove unsupported records were left untouched. INIT-15 must be run on actual supported Android backup/restore paths, not only by inspecting XML rules.

### 7.3.1 Section 4.11 recovery-matrix traceability

Every row in the normative Section 4.11 matrix has a distinct test ID. The expected results below are the row-level acceptance criteria; INIT-02/03/05 provide supporting process-interruption and codec coverage but do not replace these individual cases.

| Test ID | GateRecord condition | Sentinel condition | Required result |
|---|---|---|---|
| REC-01 | Valid, supported | INITIALIZING | Preserve GateRecord and matching journal; complete sentinel flip to INITIALIZED. |
| REC-02 | Valid, supported | INITIALIZED | Use GateRecord and journal unchanged. |
| REC-03 | Valid, supported | Missing or corrupt | Parameterize as two separate executions: sentinel Missing and sentinel Corrupt. For each, rebuild sentinel from the valid GateRecord with two-phase write and emit SENTINEL_REBUILT_FROM_VALID_GATE. |
| REC-04 | Valid, supported | Unreadable | Use valid GateRecord; defer sentinel repair and do not change gate identity/state. |
| REC-05 | Valid, supported | Unsupported schema | Use GateRecord; leave sentinel bytes unchanged. |
| REC-06 | Missing | INITIALIZING | Confirm journal supported, delete stale journal first, mint new identity, create fresh journal and OFF GateRecord, finish sentinel flip; unsupported journal aborts recovery. |
| REC-07 | Missing | INITIALIZED | Confirm journal supported, delete stale journal first, mint new identity, create fresh journal and OFF GateRecord, preserve sentinel. |
| REC-08 | Missing | Missing | Confirm any stale journal supported, delete it first, perform five-step fresh initialization to NORMAL revision zero. |
| REC-09 | Missing | Corrupt | Confirm journal supported, delete stale journal first, mint new identity, create fresh journal and OFF GateRecord, repair sentinel. |
| REC-10 | Missing | Unreadable | No initialization or identity adoption; no record mutation; report UNAVAILABLE and defer. |
| REC-11 | Missing | Unsupported schema | Leave sentinel untouched; do not initialize; gate remains closed and dedicated initialization-format OFF screen appears. |
| REC-12 | Corrupt | INITIALIZING, INITIALIZED, Missing or Corrupt | Parameterize as four separate executions, one for each listed sentinel condition. With supported journal, delete stale journal first, mint new identity and OFF GateRecord; repair missing/corrupt sentinel and preserve supported INITIALIZED sentinel. |
| REC-13 | Corrupt | Unreadable | Recover GateRecord to OFF with new identity after supported-journal check; defer sentinel repair. |
| REC-14 | Corrupt | Unsupported schema | Recover GateRecord to OFF with new identity after supported-journal check; leave unsupported sentinel untouched. |
| REC-15 | Unreadable | Any sentinel condition | Do not infer or mutate records; keep gate closed and defer. |
| REC-16 | Unsupported schema | Any sentinel condition | Do not interpret, overwrite, migrate or recover GateRecord; leave it byte-for-byte unchanged. |

Additional recovery guard: INIT-16 verifies the Section 4.10 unsupported-AckJournal abort rule for missing/corrupt GateRecord recovery; it is not a separate row in the Section 4.11 GateRecord/sentinel matrix.

## 7.4 OFF enforcement and managed background work

**Purpose:** demonstrate that every supported background entry point is blocked while OFF and that cleanup is safe, bounded and retryable.

| Test ID | Scenario | Required result |
|---|---|---|
| OFF-01 | WorkManager work queued before OFF | Library-tagged work is cancelled as specified. A worker that is nevertheless invoked checks the gate before app code and exits without re-enqueueing. |
| OFF-02 | WorkManager work running during OFF | Cooperative cancellation is requested. The worker stops app work at its safe cancellation point and cannot schedule a continuation while OFF. |
| OFF-03 | WorkManager restart/reschedule while OFF | Restarted or rescheduled workers hit the gate before app logic and do not create additional work. |
| OFF-04 | AlarmManager registration | AlarmRegistry entry is durably written before scheduling. A registry-write failure returns REGISTRY_WRITE_FAILED to the caller and prevents platform scheduling. Stable identities reproduce the same cancellation token after process death. |
| OFF-05 | AlarmManager OFF cancellation | Registered alarms are cancelled. Entries are removed only after successful cancellation. Repeated cancellation is harmless. |
| OFF-06 | AlarmManager interruption | Kill the process after platform cancellation but before registry update. Retry repeats cancellation and eventually durably clears the registry and pending flag. |
| OFF-07 | AlarmRegistry unsupported | Unsupported registry bytes remain untouched and registry-backed scheduling/cancellation returns REGISTRY_UNSUPPORTED. While OFF, cleanup_pending is durably set and cleanup_result is INCOMPLETE; if the pending-flag write fails, the operation reports INCOMPLETE as a secondary diagnostic without fabricating a durable flag. GateRecord/AckJournal authority is unchanged; alarm deliveries while OFF remain gated. |
| OFF-08 | Started/bound services | Service entry and restart paths check the gate before app code. OFF prevents ordinary service work. |
| OFF-09 | Manifest and dynamic receivers | Receivers check the gate before app logic or follow-up scheduling. Delivery while OFF exits without app work. |
| OFF-10 | JobScheduler or other app scheduler | Any supported adapter gates execution. Direct unsupported use is detected by lint and rejected from the integration baseline. |
| OFF-11 | Widget and ongoing notification work | Refresh/update work and notification-maintenance code do not execute while OFF. A widget or notification action does not restore NORMAL. |
| OFF-12 | Content observers, retry loops and wake locks | Registered observers/retry triggers are disabled or gated; no new app work or wake-lock activity begins while OFF. |
| OFF-13 | App callback failure/timeout | Failure or timeout is represented by the defined callback result; off_callback_pending remains durable until callback completion and flag-clear persistence both succeed. |
| OFF-14 | Cleanup failure/timeout | cleanup_pending remains true; cleanup_result is INCOMPLETE; later startup/command retry repeats cleanup safely. |
| OFF-15 | Activity registry empty/non-empty | OFF closes all registered activities and removes the app task within the time budget. An empty registry is handled without error. No process-kill API is called. |
| OFF-16 | Third-party SDK bypass | Known SDK work that cannot be routed through the library is documented as a limitation or disabled/adapted. The test must not claim the library controls unwrapped SDK processes. |
| OFF-17 | Missing/corrupt AlarmRegistry rebuild | After GateCallbacks registration, rebuild from declaredAlarmInventory() in NORMAL and OFF. In NORMAL persist identities without cancellation; in OFF cancel every declared identity. |
| OFF-18 | OFF inventory declaration safety | Invoke declaredAlarmInventory() only after GateCallbacks registration while OFF; prove it is deterministic/side-effect-free and starts no background work or I/O. Its elapsed time is included in the two-second cleanup budget. |
| OFF-19 | Legacy undeclared alarm limitation | Arrange an alarm from an older app version that was never included in the current declaration, then remove/corrupt AlarmRegistry. Verify the library cannot discover/prove cancellation of that legacy identity; after every identity in the trusted current inventory is cancelled and writes are durable, cleanup_pending clears rather than remaining stuck. Record the legacy identity as outside the guarantee. |
| OFF-20 | Registry-write failure surfaced | Force the AlarmRegistry write to fail and assert the caller receives REGISTRY_WRITE_FAILED and AlarmManager scheduling is not invoked. |
| OFF-21 | Ordinary OFF-screen wording | An app persisted OFF and entered through an unqualified launch shows the library-owned screen explaining that only a deliberate launcher launch restores NORMAL; no secondary restore action is present. |
| OFF-22 | Storage-unavailable OFF-screen wording | An unreadable/unavailable gate displays the exact generic recovery instruction: “Restart the device, or update this app, then try again.” It does not imply a successful restore. |
| OFF-23 | Unsupported-schema OFF-screen wording | Unsupported GateRecord and unsupported initialization sentinel each display their own exact update-required “do not reinstall” message from Section 4.10/4.11; neither record is changed. |
| OFF-24 | OFF-screen close removes task | Closing the library-owned OFF screen finishes/removes the app task; the task switcher does not retain an ordinary app activity behind it. |
| OFF-25 | Missing/corrupt registry rebuild by operating state | With a missing or corrupt registry, rebuild in NORMAL from the validated current inventory without setting cleanup_pending. In OFF, no valid prior registry exists: cancel only the validated current inventory, persist the resulting empty registry and durable cleanup_pending=false, then report COMPLETE while persisted_state remains OFF. An unavailable inventory or failed cancellation/persistence remains INCOMPLETE. |
| OFF-26 | Registration outside declared inventory | Attempt to schedule an identity not present in the validated inventory. Adapter returns IDENTITY_NOT_DECLARED and does not invoke AlarmManager. |
| OFF-27 | Inventory unavailable, invalid or over deadline | With a missing/corrupt registry, attempt rebuild/scheduling before callback registration; with declaredAlarmInventory() throwing or returning invalid data; and with a deliberately blocking non-suspending declaration that exceeds the remaining inventory/cleanup deadline. Treat each as INVENTORY_UNAVAILABLE, never as an empty set; refuse scheduling and, when OFF has no valid registry to cancel, report incomplete cleanup. Verify the call runs on a dedicated bounded worker, the timed-out result is abandoned/ignored if it later returns, the main thread is not blocked, and no unbounded replacement thread is created. OFF-32 separately verifies that inventory unavailability does not block completion from a valid registry. |
| OFF-28 | PendingIntent identity round-trip | Round-trip and cancel each supported PendingIntent kind. Verify requestCode and all Intent filter identity fields including identifier; identifier is null on API 24–28 and exact from API 29 onward. For `getActivities()`, create a multi-Intent PendingIntent and verify reconstruction/cancellation using the recorded final Intent matching key. Execute this test on API 24, 26, 28, 29, 30, 31, and the current supported API; record the exact API level, build fingerprint, retrieval/equality result and cancellation result for each, and do not infer behavior across API levels. ACTIVITY covers both `getActivity()` and `getActivities()`; FOREGROUND_SERVICE is exercised only on API 26+. If reconstruction from the final Intent does not match on an API level, the adapter must not enable that path there until the identity representation is extended and verified. |
| OFF-29 | Platform scheduling failure retains registry entry | Persist the identity, then inject an AlarmManager scheduling failure. For exact-alarm scheduling on API 31+ when required special access is absent/revoked, exercise the real SecurityException path where test permissions permit. Adapter returns PLATFORM_SCHEDULING_FAILED, keeps the registry entry, does not claim SCHEDULED, and a later retry/cancellation using the same identity remains idempotent. |
| OFF-30 | Registry rebuild pending outcome | Hold a registry rebuild between inventory validation and durable completion. A schedule request during this window returns REGISTRY_REBUILD_PENDING and does not invoke AlarmManager. After durable rebuild, the same declared identity may proceed through normal registration. |
| OFF-31 | Valid registry OFF cancellation of prior-version entries | Populate a valid registry with identities no longer declared by the current version. On OFF, cancel every registered identity, including prior-version entries; remove only successfully cancelled entries. Current-inventory cancellation is best-effort and is not part of the completion proof. Report COMPLETE only after the registry is durably empty and cleanup_pending=false is durably written. |
| OFF-32 | Valid registry completion when inventory is unavailable | Populate a valid registry, then make `declaredAlarmInventory()` unregistered, throwing, invalid or over deadline. Prioritize cancellation of all recorded registry identities. If each is cancelled, the registry is durably empty and cleanup_pending=false is durably written, report COMPLETE despite inventory unavailability; verify inventory evaluation cannot delay registry cancellation. Also verify that failure cancelling an inventory-only identity does not change this result. |
| OFF-33 | Failed registry rebuild exits pending state | Hold a rebuild in progress and verify a concurrent schedule request returns REGISTRY_REBUILD_PENDING. Then fail the durable rebuild write; subsequent schedule requests return REGISTRY_WRITE_FAILED, not REGISTRY_REBUILD_PENDING. A later retry may return pending only while that new attempt is active. No AlarmManager scheduling occurs until a durable rebuild succeeds. |
| OFF-34 | Scheduling while the runtime gate is closed | From a late receiver/callback, request an alarm while the gate is closed, including persisted OFF and fail-closed initialization cases. The adapter immediately returns GATE_CLOSED without inventory lookup, registry mutation or AlarmManager invocation. |

**Acceptance:** while OFF, no test-managed entry point invokes app background logic or schedules replacement work. A callback/cleanup failure remains visible through the durable pending flags. The test report distinguishes successful cancellation from a delivery that was merely blocked by the runtime gate.

## 7.5 Launcher validation and restoration

**Purpose:** prove that only a deliberate launcher launch restores the app and that failed NORMAL persistence never opens the gate.

| Test ID | Scenario | Required result |
|---|---|---|
| RES-01 | Valid launcher intent | ACTION_MAIN, CATEGORY_LAUNCHER, expected launcher component, no unexpected extras and savedInstanceState == null produce a one-time ValidatedUserLaunch token. |
| RES-02 | Notification launch | Notification action is rejected as a restoration path. Persisted state remains OFF and foreground entry is blocked. |
| RES-03 | Widget launch | Widget action is rejected as a restoration path. Persisted state remains OFF. |
| RES-04 | Deep link or arbitrary explicit intent | Does not qualify as launcher restoration. |
| RES-05 | Recents/history signal alone | FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY alone does not validate restoration. |
| RES-06 | Unexpected extras/component mismatch | Validator rejects the launch; no NORMAL write occurs. |
| RES-07 | Token one-time use | First valid consumption is accepted; reuse is rejected and performs no second state transition. |
| RES-08 | Token/process death | A token issued before process death cannot be reused after restart. A new deliberate launcher launch is required. |
| RES-09 | NORMAL persistence failure | Gate remains closed, persisted state is not reported as confirmed NORMAL, and the OFF screen appears even though launch validation passed. |
| RES-10 | Storage unavailable/unsupported during launch | No restore occurs. Gate remains closed and the appropriate storage/schema-specific OFF screen appears. |
| RES-11 | Restore callback fails after NORMAL persistence | Persisted state is NORMAL; restore_pending remains true; app foreground may proceed; panel shows incomplete restoration rather than confirmed completion. |
| RES-12 | Restore callback timeout and retry | onRestored() is cancelled at its one-second deadline, restore_pending remains true and a later startup retries without blocking ordinary startup. |
| RES-13 | App update while OFF | MY_PACKAGE_REPLACED preserves OFF and does not schedule background work. |
| RES-14 | Uninstall/reinstall | Old records are not restored. A fresh successful installation initializes NORMAL with a new installation identity. |

**Acceptance:** RES-02 through RES-08 cannot persist NORMAL. RES-09 and RES-10 prove that even a valid user gesture cannot override failed/unavailable persistence. RES-11 distinguishes a successful state transition from incomplete post-restore work.

## 7.6 Protocol, ordering and panel presentation

**Purpose:** verify that panel and app implementations use the exact Section 4 contract and that transport success is not confused with state authority.

| Test ID | Scenario | Required result |
|---|---|---|
| PRO-01 | TURN_OFF envelope | Valid package-targeted command with supported protocol_version and unique command_id is handled once according to the contract. |
| PRO-02 | REPORT_STATE envelope | Valid query returns STATE_REPORT correlated to query_id; receipt-free binding behavior follows Section 4.5. |
| PRO-03 | Unsupported protocol version | App rejects it with UNSUPPORTED_PROTOCOL where app code receives the request. |
| PRO-04 | Malformed/unknown action | Rejection kind/reason and correlation fields match Section 4.2–4.6. No unintended state transition occurs. |
| PRO-05 | Correlation mismatch | Wrong command_id/query_id cannot satisfy a pending request or update its latest-request reachability. |
| PRO-06 | Duplicate TURN_OFF | Operation remains idempotent. Failed OFF persistence is retried even when the runtime latch is already closed. |
| PRO-07 | State revision ordering | Delayed lower revisions/sequences are ignored within an installation identity. Timestamps never determine ordering. |
| PRO-08 | Identity change and first contact | An unfamiliar ID in COMMAND_ACK or UNSOLICITED_STATE requires correlated REPORT_STATE verification. A valid authoritative STATE_REPORT answering the panel's own query is itself verification. Non-authoritative responses cannot trigger adoption. |
| PRO-09 | Provisional acknowledgement | ack_sequence is null and ack_sequence_durable is false. Panel may show diagnostic/last-reported information but cannot confirm OFF/NORMAL or adopt identity/order from it. |
| PRO-10 | Journal unaligned | journal_aligned=false maps to ORDERING_UNCONFIRMED. This takes precedence over PROVISIONAL. Readable state is shown as Last reported; no manual override clears the condition. |
| PRO-11 | Storage unavailable/unsupported GateRecord | Panel derives NOT_ESTABLISHED. Unsupported GateRecord maps to UNSUPPORTED_SCHEMA and displays the update-required guidance. |
| PRO-12 | Authority/reachability independence | A valid response can make an app REACHABLE while authority remains PROVISIONAL, ORDERING_UNCONFIRMED or NOT_ESTABLISHED. |
| PRO-13 | Solicited response and timeout | Both TURN_OFF and REPORT_STATE use the 15-second timeout from dispatch. Pending state is NO_RESPONSE_YET; timeout is NO_RESPONSE if a valid response has previously been received, otherwise NEVER_REPORTED. |
| PRO-14 | Late correlated response | A valid late response answering the latest request is processed normally and makes reachability REACHABLE. It does not retroactively erase already recorded timeout history beyond the defined latest-request status. |
| PRO-15 | Unsolicited report with no request pending | Valid UNSOLICITED_STATE can make reachability REACHABLE and clear NEVER_REPORTED. |
| PRO-16 | Unsolicited report while request pending | Does not satisfy the pending request and does not prevent its timeout. |
| PRO-17 | Invalid unsolicited report | Incorrect package, envelope or protocol version is ignored for reachability and state adoption. |
| PRO-18 | Recovery receipt | Panel records the recovery event before sending the receipt. Only the currently bound panel instance can clear the exact pending event. PROCESSED, WRITE_FAILED and IGNORED have their Section 4 meanings. |
| PRO-19 | Receipt with concurrent state change | Receipt-only clearing does not cause a redundant unsolicited report; an independent fingerprint change remains eligible. |
| PRO-20 | Unsolicited coalescing | Exact fingerprint and 60-second coalescing/5-second flood-guard behavior match Section 4.14. Failed restore result bypasses the 60-second window but not the flood guard. |
| PRO-21 | Primary status precedence | UNSUPPORTED_SCHEMA, STATE_UNAVAILABLE, IDENTITY_CHANGED_ORDERING_UNCONFIRMED, UNFAMILIAR_INSTALLATION_ID and incomplete/failed transition statuses follow Section 4.7 order. |
| PRO-22 | Last reported presentation | Non-authoritative readable state is never displayed as confirmed OFF or NORMAL. When no higher primary status applies, Last reported is the fallback primary status; authority and reachability remain separate. |
| PRO-23 | First correlated STATE_REPORT from a new app | The app's first valid authoritative STATE_REPORT answering the panel's own REPORT_STATE query counts as identity verification; no redundant second query is sent. |
| PRO-24 | Panel rebind | A valid receipt-free REPORT_STATE from a new panel_instance_id changes PanelBindingRecord; an old/superseded instance cannot clear receipts. |
| PRO-25 | Panel reinstall | A reinstalled panel generates a new panel_instance_id, rebinds on its first receipt-free query, records a pending recovery event before receipt, and cannot clear events it has not observed. |
| PRO-26 | Query-time writes | Instrument record writes and prove REPORT_STATE writes occur only for a changed/new binding, a valid matching receipt, or expiry of a pending recovery event. Ordinary reads perform no record write. |
| PRO-27 | Scheduled refresh while active | Panel refreshes installed apps every five minutes while active. |
| PRO-28 | No polling while inactive | No periodic REPORT_STATE is dispatched while the panel is inactive. |
| PRO-29 | Identity-verification throttle | At most one identity-verification query per app is dispatched in each five-second interval; ordinary scheduled refresh remains separately governed as specified. |
| PRO-30 | Single-slot recovery event severity | New event replaces the pending event only when severity is equal or higher; a lower-severity event cannot displace a warning or alarm. |
| PRO-31 | Recovery event 30-day expiry | Verify exact 30-day retention boundary for warning/alarm events and confirm only pending event fields clear. |
| PRO-32 | Clock change and expiry-on-query | Move device wall clock forward/backward across the retention interval and query after an inactive period; expiry is evaluated on REPORT_STATE and does not change state, identity or revision. |

**Acceptance:** the full response field contract and all Section 4 enum values are tested for required/null applicability. Tests include valid and invalid correlated responses, unsolicited responses, delayed responses, duplicate commands and identity changes. No display test passes if it conflates execution-gate closure, persisted state, authority or reachability.

## 7.7 Reliability, concurrency and timing

**Purpose:** prove that crash recovery, retry logic, serialized record writes and fixed time budgets behave under interruption and contention.

| Test ID | Scenario | Required result |
|---|---|---|
| REL-01 | Process death immediately after runtime latch closes | Restart derives state from durable records; no previous in-memory latch is assumed. If OFF persistence failed, the panel does not claim confirmed OFF. |
| REL-02 | Process death after durable OFF write | Restart loads OFF and continues pending callback/cleanup work without opening the gate. |
| REL-03 | Process death during cleanup | Durable pending flags cause safe retry. Repeated cancellation/cleanup is idempotent. |
| REL-04 | Process death after NORMAL persistence but before callback completion | State remains NORMAL with restore_pending set; callback retry runs without requiring remote restoration. |
| REL-05 | Process death during receipt mutation | GateRecord serialization prevents partial receipt/state writes. Receipt result and pending event match durable storage. |
| REL-06 | Concurrent TURN_OFF, REPORT_STATE and receipt | GateRecord mutations are serialized. Read-only query does not perform unnecessary writes. No callback/cleanup path holds the record coordinator lock. |
| REL-07 | Storage write failures | Inject failures for initial state write, final state/flag write, journal reservation, binding write, AlarmRegistry write and receipt write. The appropriate durable flag/result remains visible. |
| REL-08 | Repeated TURN_OFF after failed write | A new command_id retries persistence. If write succeeds, durable OFF is reported only when journal/authority conditions are also satisfied. |
| REL-09 | Reboot while OFF | GateRecord is read from device-protected storage and managed entry points remain gated before app work executes. |
| REL-10 | Force-stop/OEM process management | No-response is not interpreted as state proof. The panel retains last accepted state/time and reachability separately. |
| REL-11 | App update while OFF | Package replacement preserves GateRecord OFF, does not restore NORMAL and does not enqueue ordinary work. |
| REL-12 | Initialization/recovery race | Concurrent startup and REPORT_STATE requests do not create divergent identities, duplicate recovery events or invalid journal reservations. |
| REL-13 | callback deadline | onTurnedOff()/onRestored() is cancelled at one second. Completion/failure/timeout mapping and pending flags are verified. |
| REL-14 | library cleanup budget | Cleanup completes or reports incomplete within two seconds; configured concurrency does not exceed eight operations. |
| REL-15 | activity closure budget | Registered activities/task are closed within 500 ms after cleanup, including the empty-registry case. |
| REL-16 | storage retry schedule | Each read attempt is bounded to 250 ms; retries are attempted at the Section 4.15 elapsed targets; total retry cycle does not exceed 2.6 seconds. |
| REL-17 | operation receiver budget | Measured TURN_OFF processing fits the six-second internal receiver target, including acknowledgement dispatch. The target is measured from BroadcastReceiver.onReceive(). |
| REL-18 | panel timeout | TURN_OFF and REPORT_STATE each time out at 15 seconds from dispatch. The panel does not automatically resend. |
| REL-19 | monotonic timing | Retry and operation budgets use monotonic elapsed time rather than wall-clock timestamps. Display timestamps do not drive ordering or timeout calculations. |
| REL-20 | Force-stop then command-delivery test | Force-stop the participating app, then independently send TURN_OFF and REPORT_STATE. Record whether Android delivers each command on every tested device/OEM; any no-response is treated only as reachability, not state proof. |
| REL-21 | Journal reservation wait and retry failures | Verify the operation waits at most 500 ms for durable reservation; inject two consecutive reservation-write failures in one process and verify journal_aligned becomes false; a later successful reservation resets the failure counter. |
| REL-22 | Retry read followed by OFF write | At each retry target, verify a successful valid read is followed by an OFF write attempt. Inject successful reads with failed writes and verify the latch stays closed, persisted state is reported honestly and no confirmed OFF is emitted. |
| REL-23 | Cold-start GateRecord read performance | On the API 24 low-end reference device, measure initial GateRecord read/decode/integrity validation; p95 must be under 50 ms. |

**Timing acceptance limits from Section 4:**

| Operation | Acceptance limit |
|---|---:|
| Initial state write attempt | 500 ms |
| Per storage read attempt | 250 ms |
| Storage retry cycle | 2.6 s hard ceiling |
| App callback | 1.0 s hard deadline |
| Library cleanup | 2.0 s budget |
| Activity closure | 500 ms budget |
| Internal receiver target | 6.0 s from onReceive() |
| Cold-start GateRecord read/decode/validation | <50 ms p95 on the API 24 low-end reference device |
| Panel TURN_OFF timeout | 15 s from dispatch |
| Panel REPORT_STATE timeout | 15 s from dispatch |

The Section 4 worst-case operation budget is 5.0 seconds, leaving one second inside the six-second receiver target. Measure each phase and total elapsed time with a monotonic clock. A test that measures only average duration does not satisfy a hard-deadline requirement. Run repeated stress samples with storage contention and concurrent work; record the maximum observed time and any deadline miss.

## 7.8 Device and Android-version compatibility

**Purpose:** verify Android-specific behavior that mocks cannot establish, particularly backup rules, Direct Boot, process lifecycle, PendingIntent identity and OEM differences. Emulator and physical-device evidence are distinct: an API 24 emulator is acceptable for lifecycle/storage/component tests, but backup/restore and OEM process-management behavior require physical devices.

### Required API-level coverage

| Coverage point | Required verification |
|---|---|
| API 24 (minimum) | Emulator may cover device-protected storage, Application/ContentProvider ordering, protected receiver and managed-work lifecycle/gating. A physical API 24 device is required for backup/restore-path and OEM behavior. |
| API 30 (last API before the API 31 backup-rule boundary) | Legacy backup/restore behavior and target-SDK-dependent rule behavior. |
| API 31 (backup-rule boundary) | dataExtractionRules behavior for cloud backup and device-to-device transfer; retain fullBackupContent for restored target-31+ apps on API 24–30 devices. |
| Current supported Android API at release | Full regression suite on the current supported platform release and targetSdkVersion. Record exact API level and build fingerprint. |
| OEM coverage | At least one physical non-reference/OEM-customized device to test process management, alarm delivery/cancellation, background restrictions, backup and restore behavior. |
| Low-end reference device | API 24, 2 GB RAM, eMMC storage and 10% free storage at test start; use this device for the under-50-ms p95 cold-start GateRecord read target. |

### Required physical-device scenarios

- Fresh install, OFF, process death and reboot.
- OFF persistence failure where storage fault injection is possible, plus the corresponding unit/instrumentation failure-injection test.
- Validated launcher restore and rejected notification/widget/deep-link launches.
- AlarmManager register/cancel across process death and interrupted cancellation.
- WorkManager queued/running work across OFF and reboot.
- App update while OFF.
- Cloud backup and restore; device-to-device transfer to a second device; verify both gate directories are absent.
- Direct Boot before user credential unlock.
- Force-stop then separately dispatch TURN_OFF and REPORT_STATE; record delivery/non-delivery for each command on every physical device/OEM. Treat no-response only as reachability, never as state proof.
- Alarm inventory rebuild and cancellation on the physical API 24 reference device and the required OEM device.

### Backup and device-transfer acceptance

For targetSdkVersion 30 and lower, verify the legacy `fullBackupContent` exclusions. For targetSdkVersion 31 and higher, verify both `fullBackupContent` and `dataExtractionRules` are present and correct. Verify the target-31+ application restored onto an API 24–30 device does not restore either `control-state/` or `initialization-state/`. Verify the same for API 31+ cloud backup and device-to-device transfer. These checks must inspect the restored device's actual app data, not only the merged XML.

**Acceptance:** API 24 emulator coverage is acceptable for lifecycle-only cases. A physical API 24 device is mandatory for backup/restore and OEM-dependent behavior; the API 30/31 backup-rule boundary is physically tested. Current-supported API and OEM tests are repeated for each release. Where a device/API target is unavailable, record BLOCKED and do not describe the matrix as complete.

## 7.9 Critical release acceptance suite

The following tests are release-blocking. Their detailed test cases are defined above.

1. OFF remains enforced after process death and reboot.
2. Failed OFF persistence never produces confirmed OFF.
3. Repeated TURN_OFF retries failed persistence using a new command ID.
4. Unsupported GateRecord schemas are never overwritten.
5. No managed background operation executes while OFF.
6. Notifications, widgets and deep links cannot restore NORMAL.
7. Only a validated launcher launch can restore NORMAL.
8. Failed NORMAL persistence keeps the gate closed and displays the OFF screen.
9. Pending flags survive failed persistence and process restart.
10. Non-authoritative reports never become confirmed states in the panel.
11. Backup and device transfer never restore old gate records.
12. All prescribed callback, cleanup, activity, retry, receiver and panel timeout budgets are measured and met.

A release cannot pass by testing only the happy path. All twelve critical tests require PASS evidence on the relevant test level, and the physical-device items must pass on the required device matrix.

## 7.10 Freeze and release criteria

Section 7 may be frozen as a test specification once its test IDs, expected outcomes and traceability are reviewed against the final Sections 3 and 4. Implementation/release acceptance requires all of the following:

- Sections 3 and 4 have no unresolved P1 contract inconsistency.
- The proposed Kotlin declarations in Section 3.14 have been reconciled line-by-line with actual source declarations and compiled call sites. Any difference is documented and reviewed before freeze.
- All required unit and instrumentation tests pass.
- All critical release acceptance tests in 7.9 pass.
- The physical-device/API coverage in 7.8 passes, or any explicit blocked item is treated as a release blocker rather than silently waived.
- Backup/restore tests inspect actual restored app data.
- Timing evidence records measured maxima and no violation of hard deadlines.
- Unsupported-schema tests prove that unsupported files remain byte-for-byte unchanged.
- Logs and test artifacts are retained with build/commit/device identifiers.

A document review or passing mock test is not a substitute for implementation review or real-device evidence. The repository must contain the source/build/test projects and test artifacts before claims of Kotlin API reconciliation, Android integration success or real-device verification can be made.
