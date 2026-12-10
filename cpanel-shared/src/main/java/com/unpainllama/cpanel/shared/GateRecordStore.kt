package com.unpainllama.cpanel.shared

import android.content.Context
import android.util.AtomicFile
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

internal data class GateRecord(
    val installationId: String,
    val state: PersistedState,
    val stateRevision: Long,
    val lastTransitionId: String?,
    val lastStateChangeAt: Long?,
    val offCallbackPending: Boolean,
    val cleanupPending: Boolean,
    val restorePending: Boolean,
    val recoveryEventId: String?,
    val recoveryResult: String,
    val recoverySeverity: String?,
    val recoveryCreatedAt: Long?
)

internal data class AckJournal(
    val installationId: String,
    val highWaterMark: Long
)

internal data class PanelBindingRecord(
    val panelInstanceId: String
)

internal enum class ReceiptResult { PROCESSED, IGNORED, WRITE_FAILED }

internal data class StoredSnapshot(
    val record: GateRecord?,
    val storageResult: StorageResult,
    val journalAligned: Boolean,
    val panelInstanceId: String?,
    val initialized: Boolean
)

private sealed interface ReadRecord<out T> {
    data object Missing : ReadRecord<Nothing>
    data object Corrupt : ReadRecord<Nothing>
    data object Unsupported : ReadRecord<Nothing>
    data object Unreadable : ReadRecord<Nothing>
    data class Valid<T>(val value: T) : ReadRecord<T>
}

/**
 * Device-protected, no-backup storage for the first production gate slice.
 * Every persisted object is versioned, checksummed and atomically replaced.
 */
internal class GateRecordStore(context: Context) {
    private val lock = Any()
    private val protectedContext = context.createDeviceProtectedStorageContext()
    private val controlDir = File(protectedContext.noBackupFilesDir, "control-state")
    private val initializationDir = File(protectedContext.noBackupFilesDir, "initialization-state")
    private val gateFile = AtomicFile(File(controlDir, "gate-record.json"))
    private val journalFile = AtomicFile(File(controlDir, "ack-journal.json"))
    private val bindingFile = AtomicFile(File(controlDir, "panel-binding.json"))
    private val sentinelFile = AtomicFile(File(initializationDir, "sentinel.json"))

    @Volatile private var currentRecord: GateRecord? = null
    @Volatile private var currentStorage = StorageResult.UNAVAILABLE
    @Volatile private var currentJournalAligned = false
    @Volatile private var currentPanelInstanceId: String? = null
    @Volatile private var initialized = false
    @Volatile var lastFailure: String? = null
        private set

    private var nextAckSequence = 1L
    private var reservedAckThrough = 0L

    fun initialize(): StoredSnapshot = synchronized(lock) {
        if (!ensureDirectories()) {
            publish(null, StorageResult.UNAVAILABLE, false, null, false)
            return@synchronized snapshotLocked()
        }

        when (val gateRead = readGate()) {
            is ReadRecord.Valid -> {
                var record = gateRead.value
                when (val sentinel = readSentinel()) {
                    ReadRecord.Missing, ReadRecord.Corrupt -> {
                        val updated = withRecovery(
                            record,
                            "SENTINEL_REBUILT_FROM_VALID_GATE",
                            "INFORMATIONAL"
                        )
                        if (updated != record && !writeGate(updated)) {
                            publish(record, StorageResult.AVAILABLE, false, null, true)
                            return@synchronized snapshotLocked()
                        }
                        if (!writeSentinel("INITIALIZING") ||
                            !writeSentinel("INITIALIZED")
                        ) {
                            publish(updated, StorageResult.AVAILABLE, false, null, true)
                            return@synchronized snapshotLocked()
                        }
                        record = updated
                    }
                    is ReadRecord.Valid -> Unit
                    ReadRecord.Unsupported, ReadRecord.Unreadable -> Unit
                }

                val alignment = alignJournal(record)
                record = currentRecord ?: record
                val binding = readBinding()
                val panel = (binding as? ReadRecord.Valid)?.value?.panelInstanceId
                publish(record, StorageResult.AVAILABLE, alignment, panel, true)
                expireRecoveryEventLocked()
                snapshotLocked()
            }

            ReadRecord.Unsupported -> {
                publish(null, StorageResult.UNSUPPORTED_SCHEMA, false, null, false)
                snapshotLocked()
            }

            ReadRecord.Unreadable -> {
                publish(null, StorageResult.UNAVAILABLE, false, null, false)
                snapshotLocked()
            }

            ReadRecord.Missing, ReadRecord.Corrupt -> recoverGate(gateRead)
        }
    }

    fun snapshot(): StoredSnapshot = synchronized(lock) { snapshotLocked() }

    fun updateGate(transform: (GateRecord) -> GateRecord): Boolean = synchronized(lock) {
        val current = currentRecord ?: return@synchronized false
        if (currentStorage != StorageResult.AVAILABLE) return@synchronized false
        val updated = transform(current)
        if (!writeGate(updated)) return@synchronized false
        currentRecord = updated
        true
    }

    fun reserveAckSequence(): Long? = synchronized(lock) {
        if (!currentJournalAligned || currentStorage != StorageResult.AVAILABLE) {
            return@synchronized null
        }
        if (nextAckSequence <= reservedAckThrough) {
            return@synchronized nextAckSequence++
        }
        val record = currentRecord ?: return@synchronized null
        val journal = (readJournal() as? ReadRecord.Valid)?.value
            ?: return@synchronized null
        if (journal.installationId != record.installationId) return@synchronized null

        val newHighWater = journal.highWaterMark + 64L
        if (newHighWater < journal.highWaterMark) return@synchronized null
        if (!writeJournal(AckJournal(record.installationId, newHighWater))) {
            return@synchronized null
        }
        nextAckSequence = journal.highWaterMark + 2L
        reservedAckThrough = newHighWater
        journal.highWaterMark + 1L
    }

    fun bindPanelAndProcessReceipt(
        panelInstanceId: String,
        recoveryReceiptId: String?
    ): ReceiptResult? = synchronized(lock) {
        val bindingRead = readBinding()
        val existing = (bindingRead as? ReadRecord.Valid)?.value
        if (recoveryReceiptId == null) {
            if (bindingRead == ReadRecord.Unsupported || bindingRead == ReadRecord.Unreadable) {
                return@synchronized null
            }
            if (existing?.panelInstanceId != panelInstanceId) {
                if (!writeBinding(PanelBindingRecord(panelInstanceId))) return@synchronized null
            }
            currentPanelInstanceId = panelInstanceId
            return@synchronized null
        }

        if (bindingRead == ReadRecord.Unsupported || existing?.panelInstanceId != panelInstanceId) {
            return@synchronized ReceiptResult.IGNORED
        }
        val current = currentRecord ?: return@synchronized ReceiptResult.IGNORED
        if (current.recoveryEventId != recoveryReceiptId) {
            return@synchronized ReceiptResult.IGNORED
        }
        val updated = current.copy(
            recoveryEventId = null,
            recoveryResult = "NONE",
            recoverySeverity = null,
            recoveryCreatedAt = null
        )
        if (!writeGate(updated)) return@synchronized ReceiptResult.WRITE_FAILED
        currentRecord = updated
        ReceiptResult.PROCESSED
    }

    fun expireRecoveryEventIfRequired() = synchronized(lock) {
        expireRecoveryEventLocked()
    }

    private fun expireRecoveryEventLocked() {
        val current = currentRecord ?: return
        if (current.recoveryEventId == null) return
        if (current.recoverySeverity != "WARNING" && current.recoverySeverity != "ALARM") return
        val created = current.recoveryCreatedAt ?: return
        if (System.currentTimeMillis() - created < RECOVERY_RETENTION_MILLIS) return
        val updated = current.copy(
            recoveryEventId = null,
            recoveryResult = "NONE",
            recoverySeverity = null,
            recoveryCreatedAt = null
        )
        if (writeGate(updated)) currentRecord = updated
    }

    private fun recoverGate(gateRead: ReadRecord<GateRecord>): StoredSnapshot {
        val sentinelRead = readSentinel()
        if (gateRead == ReadRecord.Missing &&
            (sentinelRead == ReadRecord.Unsupported || sentinelRead == ReadRecord.Unreadable)
        ) {
            publish(null, StorageResult.UNAVAILABLE, false, null, false)
            return snapshotLocked()
        }

        val recovery = when {
            gateRead == ReadRecord.Corrupt -> "GATE_CORRUPTION_RECOVERED_OFF"
            sentinelRead == ReadRecord.Valid("INITIALIZING") ->
                "INITIALIZATION_INTERRUPTED_RECOVERED_OFF"
            sentinelRead == ReadRecord.Valid("INITIALIZED") ->
                "GATE_MISSING_WITH_SENTINEL_RECOVERED_OFF"
            sentinelRead == ReadRecord.Missing ->
                "FRESH_INSTALL_INITIALIZED"
            sentinelRead == ReadRecord.Corrupt ->
                "GATE_MISSING_WITH_SENTINEL_RECOVERED_OFF"
            else -> "GATE_MISSING_WITH_SENTINEL_RECOVERED_OFF"
        }
        val severity = if (recovery == "GATE_CORRUPTION_RECOVERED_OFF" ||
            recovery == "GATE_MISSING_WITH_SENTINEL_RECOVERED_OFF"
        ) "ALARM" else "INFORMATIONAL"

        when (val oldJournal = readJournal()) {
            ReadRecord.Unsupported, ReadRecord.Unreadable -> {
                publish(null, StorageResult.UNAVAILABLE, false, null, false)
                return snapshotLocked()
            }
            else -> {
                if (oldJournal != ReadRecord.Missing && !deleteAtomic(journalFile)) {
                    publish(null, StorageResult.UNAVAILABLE, false, null, false)
                    return snapshotLocked()
                }
            }
        }

        val freshInstall = recovery == "FRESH_INSTALL_INITIALIZED"
        val sentinelState = (sentinelRead as? ReadRecord.Valid)?.value
        val shouldWriteInitializing = freshInstall || sentinelRead == ReadRecord.Corrupt ||
            sentinelState == "INITIALIZING" || sentinelRead == ReadRecord.Missing
        if (shouldWriteInitializing && !writeSentinel("INITIALIZING")) {
            publish(null, StorageResult.UNAVAILABLE, false, null, false)
            return snapshotLocked()
        }

        val installationId = UUID.randomUUID().toString()
        if (!writeJournal(AckJournal(installationId, 0L))) {
            publish(null, StorageResult.UNAVAILABLE, false, null, false)
            return snapshotLocked()
        }

        val now = System.currentTimeMillis()
        val state = if (freshInstall) PersistedState.NORMAL else PersistedState.OFF
        val record = GateRecord(
            installationId = installationId,
            state = state,
            stateRevision = 0L,
            lastTransitionId = null,
            lastStateChangeAt = null,
            offCallbackPending = false,
            cleanupPending = false,
            restorePending = false,
            recoveryEventId = UUID.randomUUID().toString(),
            recoveryResult = recovery,
            recoverySeverity = severity,
            recoveryCreatedAt = now
        )
        if (!writeGate(record)) {
            publish(null, StorageResult.UNAVAILABLE, false, null, false)
            return snapshotLocked()
        }

        val sentinelUnsupported = sentinelRead == ReadRecord.Unsupported
        val sentinelDone = sentinelUnsupported || sentinelRead == ReadRecord.Unreadable ||
            writeSentinel("INITIALIZED")
        if (!sentinelDone) {
            publish(null, StorageResult.UNAVAILABLE, false, null, false)
            return snapshotLocked()
        }
        nextAckSequence = 1L
        reservedAckThrough = 0L
        publish(record, StorageResult.AVAILABLE, true, null, true)
        return snapshotLocked()
    }

    private fun alignJournal(record: GateRecord): Boolean {
        return when (val journalRead = readJournal()) {
            is ReadRecord.Valid -> {
                if (journalRead.value.installationId == record.installationId) {
                    nextAckSequence = journalRead.value.highWaterMark + 1L
                    reservedAckThrough = journalRead.value.highWaterMark
                    true
                } else {
                    val rebuilt = writeJournal(AckJournal(record.installationId, 0L))
                    nextAckSequence = 1L
                    reservedAckThrough = 0L
                    rebuilt
                }
            }

            ReadRecord.Unsupported, ReadRecord.Unreadable -> {
                nextAckSequence = 1L
                reservedAckThrough = 0L
                false
            }

            ReadRecord.Missing, ReadRecord.Corrupt -> {
                if (journalRead == ReadRecord.Corrupt && !deleteAtomic(journalFile)) return false
                val newId = UUID.randomUUID().toString()
                val reset = withRecovery(
                    record.copy(installationId = newId, stateRevision = 0L),
                    "IDENTITY_RESET_AFTER_JOURNAL_LOSS",
                    "WARNING"
                )
                if (!writeGate(reset)) return false
                currentRecord = reset
                val journalWritten = writeJournal(AckJournal(newId, 0L))
                nextAckSequence = 1L
                reservedAckThrough = 0L
                journalWritten
            }
        }
    }

    private fun withRecovery(
        record: GateRecord,
        recoveryResult: String,
        severity: String
    ): GateRecord {
        val rank = mapOf("INFORMATIONAL" to 0, "WARNING" to 1, "ALARM" to 2)
        if (record.recoveryEventId != null &&
            (rank[record.recoverySeverity] ?: -1) > (rank[severity] ?: -1)
        ) return record
        return record.copy(
            recoveryEventId = UUID.randomUUID().toString(),
            recoveryResult = recoveryResult,
            recoverySeverity = severity,
            recoveryCreatedAt = System.currentTimeMillis()
        )
    }

    private fun ensureDirectories(): Boolean {
        if (!controlDir.isDirectory && !controlDir.mkdirs()) {
            lastFailure = "Cannot create gate directory: " + controlDir.absolutePath
            return false
        }
        if (!initializationDir.isDirectory && !initializationDir.mkdirs()) {
            lastFailure = "Cannot create initialization directory: " + initializationDir.absolutePath
            return false
        }
        return true
    }

    private fun publish(
        record: GateRecord?,
        storage: StorageResult,
        journalAligned: Boolean,
        panelInstanceId: String?,
        isInitialized: Boolean
    ) {
        currentRecord = record
        currentStorage = storage
        currentJournalAligned = journalAligned
        currentPanelInstanceId = panelInstanceId
        initialized = isInitialized
    }

    private fun snapshotLocked() = StoredSnapshot(
        record = currentRecord,
        storageResult = currentStorage,
        journalAligned = currentJournalAligned,
        panelInstanceId = currentPanelInstanceId,
        initialized = initialized
    )

    private fun readGate(): ReadRecord<GateRecord> = readEnvelope(gateFile) { json ->
        GateRecord(
            installationId = json.getString("installation_id"),
            state = PersistedState.valueOf(json.getString("persisted_state")),
            stateRevision = json.getLong("state_revision"),
            lastTransitionId = nullableString(json, "last_transition_id"),
            lastStateChangeAt = nullableLong(json, "last_state_change_at"),
            offCallbackPending = json.getBoolean("off_callback_pending"),
            cleanupPending = json.getBoolean("cleanup_pending"),
            restorePending = json.getBoolean("restore_pending"),
            recoveryEventId = nullableString(json, "recovery_event_id"),
            recoveryResult = json.optString("recovery_result", "NONE"),
            recoverySeverity = nullableString(json, "recovery_severity"),
            recoveryCreatedAt = nullableLong(json, "recovery_created_at")
        )
    }

    private fun writeGate(value: GateRecord): Boolean = writeEnvelope(gateFile, JSONObject().apply {
        put("installation_id", value.installationId)
        put("persisted_state", value.state.name)
        put("state_revision", value.stateRevision)
        putNullable("last_transition_id", value.lastTransitionId)
        putNullable("last_state_change_at", value.lastStateChangeAt)
        put("off_callback_pending", value.offCallbackPending)
        put("cleanup_pending", value.cleanupPending)
        put("restore_pending", value.restorePending)
        putNullable("recovery_event_id", value.recoveryEventId)
        put("recovery_result", value.recoveryResult)
        putNullable("recovery_severity", value.recoverySeverity)
        putNullable("recovery_created_at", value.recoveryCreatedAt)
    })

    private fun readJournal(): ReadRecord<AckJournal> = readEnvelope(journalFile) { json ->
        AckJournal(json.getString("installation_id"), json.getLong("high_water_mark"))
    }

    private fun writeJournal(value: AckJournal): Boolean = writeEnvelope(journalFile, JSONObject().apply {
        put("installation_id", value.installationId)
        put("high_water_mark", value.highWaterMark)
    })

    private fun readBinding(): ReadRecord<PanelBindingRecord> = readEnvelope(bindingFile) { json ->
        PanelBindingRecord(json.getString("panel_instance_id"))
    }

    private fun writeBinding(value: PanelBindingRecord): Boolean =
        writeEnvelope(bindingFile, JSONObject().put("panel_instance_id", value.panelInstanceId))

    private fun readSentinel(): ReadRecord<String> = readEnvelope(sentinelFile) { json ->
        json.getString("state")
    }

    private fun writeSentinel(state: String): Boolean =
        writeEnvelope(sentinelFile, JSONObject().put("state", state))

    private fun <T> readEnvelope(file: AtomicFile, parse: (JSONObject) -> T): ReadRecord<T> {
        val bytes = try {
            file.openRead().use { it.readBytes() }
        } catch (_: java.io.FileNotFoundException) {
            return if (file.baseFile.exists()) {
                lastFailure = "AtomicFile base exists but cannot be opened: " + file.baseFile.name
                ReadRecord.Unreadable
            } else {
                ReadRecord.Missing
            }
        } catch (error: IOException) {
            lastFailure = "Read failed for " + file.baseFile.name + ": " +
                error.javaClass.simpleName + ": " + (error.message ?: "no detail")
            return ReadRecord.Unreadable
        }
        return try {
            val envelope = JSONObject(String(bytes, Charsets.UTF_8))
            val schema = envelope.getInt("schema_version")
            if (schema != RECORD_SCHEMA) return ReadRecord.Unsupported
            val payload = envelope.getString("payload")
            val checksum = envelope.getString("sha256")
            if (checksum != sha256(payload)) return ReadRecord.Corrupt
            ReadRecord.Valid(parse(JSONObject(payload)))
        } catch (_: JSONException) {
            ReadRecord.Corrupt
        } catch (_: IllegalArgumentException) {
            ReadRecord.Corrupt
        } catch (_: Exception) {
            ReadRecord.Corrupt
        }
    }

    private fun writeEnvelope(file: AtomicFile, payload: JSONObject): Boolean {
        var stream: java.io.FileOutputStream? = null
        return try {
            val payloadText = payload.toString()
            val envelope = JSONObject()
                .put("schema_version", RECORD_SCHEMA)
                .put("payload", payloadText)
                .put("sha256", sha256(payloadText))
            stream = file.startWrite()
            stream.write(envelope.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
            true
        } catch (error: Exception) {
            lastFailure = "AtomicFile write failed for " + file.baseFile.name + ": " +
                error.javaClass.simpleName + ": " + (error.message ?: "no detail")
            if (stream != null) runCatching { file.failWrite(stream) }
            false
        }
    }

    private fun deleteAtomic(file: AtomicFile): Boolean {
        return try {
            file.delete()
            true
        } catch (error: Exception) {
            lastFailure = "AtomicFile delete failed for " + file.baseFile.name + ": " +
                error.javaClass.simpleName + ": " + (error.message ?: "no detail")
            false
        }
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun JSONObject.putNullable(key: String, value: String?) {
        put(key, value ?: JSONObject.NULL)
    }

    private fun JSONObject.putNullable(key: String, value: Long?) {
        put(key, value ?: JSONObject.NULL)
    }

    private fun nullableString(json: JSONObject, key: String): String? =
        if (!json.has(key) || json.isNull(key)) null else json.getString(key)

    private fun nullableLong(json: JSONObject, key: String): Long? =
        if (!json.has(key) || json.isNull(key)) null else json.getLong(key)

    private companion object {
        const val RECORD_SCHEMA = 1
        const val RECOVERY_RETENTION_MILLIS = 30L * 24L * 60L * 60L * 1_000L
    }
}
