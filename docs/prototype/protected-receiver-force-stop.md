# Protected receiver and force-stop delivery experiment

## Objective

Determine whether Android delivers an explicit, same-signature-permission-protected broadcast to the probe receiver while the receiver app is in the force-stopped state. Measure `TURN_OFF` and `REPORT_STATE` independently.

The Android platform treats force-stop as a package stopped state. The platform documentation says the stopped package cannot self-start unless there is an explicit request to start one of its components; that wording does not itself establish whether this particular explicit broadcast path will be delivered on every supported Android release or OEM build. This experiment measures the actual behavior rather than assuming it.

## What is implemented

- `gate-library` declares `com.unpainllama.cpanel.permission.CONTROL` with `protectionLevel="signature"`.
- The manifest receiver is exported and requires that permission.
- The sender requests the same permission and sends explicit broadcasts to the receiver's fully qualified component.
- The receiver validates protocol version 1 and the required command/query identifiers and panel instance ID.
- Each receiver invocation synchronously calls `SharedPreferences.commit()` and logs `RECORD_COMMIT_RESULT=true/false` together with the action and correlation ID. A false result means no durable receipt was established.
- The receiver UI reports whether a baseline reset's `commit()` returned true; a failed reset is explicitly marked BASELINE UNVERIFIED.
- After each send, force-stop the receiver process again before reopening it. The fresh process then reads the SharedPreferences file from device-protected storage instead of reusing the prior process's in-memory preference cache.
- The sender reports that a broadcast was submitted, not that it was delivered. A matching event visible after the post-send force-stop, together with a successful receiver `commit()` log, is evidence of delivery.

This is only a transport probe. It does not implement GateRecord persistence, the runtime gate, callbacks, AlarmManager cleanup, acknowledgements or state reporting.

## Build and install

Prerequisites: JDK 17 and Android SDK Platform 37.2 (API 37).

Build from the repository root:

```sh
sh ./gradlew :gate-library:testDebugUnitTest :receiver-probe:assembleDebug :sender-probe:assembleDebug
```

Install the receiver first, then the sender:

```sh
adb install -r receiver-probe/build/outputs/apk/debug/receiver-probe-debug.apk
adb install -r sender-probe/build/outputs/apk/debug/sender-probe-debug.apk
```

Both APKs must be built on the same machine and installed from this build because the default debug signing configuration is used for both. The signature permission is expected to be granted only when both APKs are signed by the same certificate. For an explicit certificate check:

```sh
apksigner verify --print-certs receiver-probe/build/outputs/apk/debug/receiver-probe-debug.apk
apksigner verify --print-certs sender-probe/build/outputs/apk/debug/sender-probe-debug.apk
```

Compare the SHA-256 certificate digest in the two outputs. Install the receiver before the sender so the custom permission is already declared.

## Test procedure

1. Open **CPANEL Receiver Probe**. Use **Reset delivery record**. Continue only if the UI says `BASELINE RESET COMMITTED`; if it says `BASELINE UNVERIFIED`, stop and repeat/reset until `commit()` succeeds. Force-stop the receiver package and reopen it once to confirm that the zero baseline survived process restart.
2. Open **CPANEL Sender Probe** and send a `REPORT_STATE` test query as the active-delivery control. Before reopening the receiver, force-stop the receiver package again; then reopen it and verify that the count increased and the last correlation ID matches the sender's query. A count read without this second force-stop is not accepted as persistence evidence.
3. Open the sender app again. Force-stop only the receiver package:

   ```sh
   adb shell am force-stop com.unpainllama.cpanel.probe.receiver
   ```

4. Return to the sender and send a `TURN_OFF` test command. Record the sender's reported `FLAG_STOPPED` value before send. The screen explicitly says “Broadcast submitted; delivery not confirmed.”
5. After the send, run the same `adb shell am force-stop com.unpainllama.cpanel.probe.receiver` command a second time. This terminates any receiver process that handled the broadcast and discards its in-memory SharedPreferences cache. Only then manually open the receiver app and inspect the count read by the newly started process.
6. Match the receiver's last correlation ID and action to the sender's test message. Review the receiver commit result using `adb logcat -d -s CpanelReceiverProbe:I` (this includes error-level lines too). `RECORD_COMMIT_RESULT=true` confirms that this receiver invocation's commit returned success; `false` means that invocation did not establish a durable receipt.
7. Repeat from a fresh force-stop for `REPORT_STATE`, including the post-send second force-stop before reopening the receiver.
8. Repeat each command at least ten times per device/build where practical. Also run the active-delivery control before the force-stop samples.
9. Capture the exact device and OS identity for every batch:

   ```sh
   adb shell getprop ro.build.version.sdk
   adb shell getprop ro.build.fingerprint
   adb shell getprop ro.product.manufacturer
   adb shell getprop ro.product.model
   ```

A test is invalid if the target receiver was manually launched, its launcher activity was opened, or another explicit component-start request occurred between force-stop and the sender's broadcast.

## Evidence log

Record one result per attempt. Do not aggregate different Android API levels or OEM builds into a single pass.

| Device / build fingerprint | API | Command | Target stopped before send | Active-control count | Count after stopped send | Result |
|---|---:|---|---|---:|---:|---|
| Pending device run | — | TURN_OFF | — | — | — | NOT RUN |
| Pending device run | — | REPORT_STATE | — | — | — | NOT RUN |

For every sample, retain the command correlation ID shown by the sender, the receiver's matching correlation ID, and the receiver's `RECORD_COMMIT_RESULT` log line. A count read after the post-send force-stop is the disk-backed check; the immediate same-process SharedPreferences view is not sufficient. `FLAG_STOPPED` is a diagnostic signal, not proof of delivery.

## Interpretation

- **Delivered:** the receiver's durable count increments and its last correlation ID matches the sender's test message.
- **No durable receipt / delivery not proven:** the active control succeeds, but the count does not increment after the post-send force-stop, or the receiver logs `RECORD_COMMIT_RESULT=false`. This does not rule out receiver invocation followed by a failed storage write.
- **Inconclusive:** the active control fails, sender lacks the signature permission, reset did not commit, receiver was unstopped before send, the post-send process restart was omitted, or the correlation ID cannot be matched.

Force-stop delivery is best-effort in the project contract. A no-delivery result is therefore a documented platform limitation, not evidence that the Android permission boundary is broken. Run the separate permission-negative-control test with a differently signed sender before treating the signature protection itself as verified.
