# CPANEL first NORMAL/OFF increment — manual test guide

This guide covers the first end-to-end test slice in the CPANEL repository. It does not replace the Section 7 verification plan.

## Install

1. Download the `cpanel-on-off-test-apks` artifact from the successful GitHub Actions run for this branch.
2. Install `cpanel-app-debug.apk` first. CPANEL declares the signature-level `com.unpainllama.cpanel.permission.CONTROL` permission.
3. Install `participant-demo-debug.apk` from the same artifact. Both APKs must have the same signing certificate. A separately signed participant will not be discovered or permitted to send protocol messages. If debug APKs from an earlier Actions run are installed, uninstall both first; each Actions runner may generate a new debug key.
4. Open **CPANEL Gate Test** once using its own app icon. This clears Android's newly-installed stopped state so a subsequent package-targeted report query can be delivered.
5. Open CPANEL and refresh the installed participant list.

## NORMAL → OFF → NORMAL

1. CPANEL Gate Test should appear as a discovered participant without a manually registered package list.
2. CPANEL sends a package-targeted `REPORT_STATE`. A valid first response initializes the panel/app binding and durable acknowledgement sequence. The demo's persisted initial state is NORMAL.
3. Confirm that CPANEL displays **Confirmed NORMAL**, with authority **AUTHORITATIVE** and reachability **REACHABLE**. If it displays Last reported, Provisional, Ordering unconfirmed, Never reported or No response, do not interpret that as a confirmed state.
4. Select **Turn OFF** and confirm the warning.
5. Verify the demo task closes. CPANEL should display the correlated command response. A confirmed OFF requires an authoritative acknowledgement; if delivery or persistence fails, the dashboard must not claim confirmed OFF.
6. Do not use a CPANEL button to restore the demo. Open **CPANEL Gate Test** from its own home-screen/app-drawer icon. The app's launcher activity passes through the shared gate validator, writes NORMAL durably, then opens the gate and invokes the restore callback.
7. Return to CPANEL and refresh. It should report Confirmed NORMAL after the next valid, authoritative report.

## Additional checks

- Force-close or force-stop the demo, then issue a command from CPANEL. Record whether the device delivers the request. A timeout is a reachability result only; it never proves state.
- Turn OFF, remove the demo from recents, and then launch it from its launcher icon. The library must validate the launcher launch before persisting NORMAL.
- Relaunch the demo after an ordinary process death and verify that the state is reconstructed from the GateRecord.
- Uninstall/reinstall the demo and verify that it initializes as a fresh installation. This build currently does not have completed physical backup/restore coverage.

## Scope and known gaps

The demo has no app-owned alarms or background jobs. Its callback inventory is empty and its callbacks are no-ops. This makes it suitable for testing discovery, command delivery, GateRecord persistence, task closure and launcher-only restoration, but not for testing WorkManager, AlarmManager, service/receiver gating or app-specific cleanup.

The current shared library does not yet implement the full AlarmRegistry/AlarmManager adapter, WorkManager wrappers, service/receiver base classes, complete cleanup orchestration, unsolicited restore reports, all recovery receipts/coalescing rules, backup-exclusion rules or the full Section 4 retry/fault-injection matrix. Do not integrate production replacement apps until those gaps are implemented and the shared API is reconciled with Section 3.14.

Record device model, Android API/build fingerprint, app versions, response/authority/reachability labels, and any observed failures. Do not mark physical-device or release acceptance tests passed based solely on CI.
