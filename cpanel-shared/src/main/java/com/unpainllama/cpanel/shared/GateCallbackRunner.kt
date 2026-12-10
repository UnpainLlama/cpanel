package com.unpainllama.cpanel.shared

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeout
import java.util.Collections
import java.util.LinkedHashSet
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Executes the participating app's callbacks and obtains its alarm declaration
 * without allowing app code to block gate initialization or create unbounded
 * inventory threads.
 *
 * Callback state transitions are serialized by CpanelGate. The inventory
 * executor is deliberately a single, zero-queue worker: a timed-out declaration
 * keeps its worker slot until it returns, and concurrent requests fail closed.
 */
internal class GateCallbackRunner(
    private val inventoryExecutor: ThreadPoolExecutor = newInventoryExecutor(),
    private val callbackDeadlineMillis: Long = CALLBACK_DEADLINE_MILLIS
) {
    @Volatile
    private var callbacks: GateCallbacks? = null

    @Volatile
    var lastFailure: String? = null
        private set

    init {
        require(callbackDeadlineMillis > 0L) { "callbackDeadlineMillis must be positive" }
    }

    fun register(value: GateCallbacks) {
        callbacks = value
        lastFailure = null
    }

    suspend fun onTurnedOff(): String =
        invokeCallback("onTurnedOff") { it.onTurnedOff() }

    suspend fun onRestored(): String =
        invokeCallback("onRestored") { it.onRestored() }

    /**
     * Returns an immutable defensive snapshot, or null when the declaration
     * cannot be trusted. A timed-out call is abandoned, not interrupted; its
     * late result is never observed or accepted.
     */
    suspend fun declaredAlarmInventory(
        deadlineMillis: Long = INVENTORY_DEADLINE_MILLIS
    ): Set<AlarmIdentity>? {
        require(deadlineMillis > 0L) { "deadlineMillis must be positive" }
        val registered = callbacks ?: run {
            lastFailure = "GateCallbacks is not registered"
            return null
        }

        val task = FutureTask<Set<AlarmIdentity>> {
            registered.declaredAlarmInventory()
        }
        return try {
            try {
                inventoryExecutor.execute(task)
            } catch (rejected: RejectedExecutionException) {
                lastFailure = "Alarm inventory worker and bounded queue are busy"
                return null
            }

            val declared = runInterruptible(Dispatchers.IO) {
                task.get(deadlineMillis, TimeUnit.MILLISECONDS)
            }
            val snapshot = immutableInventorySnapshot(declared)
            if (snapshot == null) {
                lastFailure = "Alarm inventory contains a blank or duplicate key"
            } else {
                lastFailure = null
            }
            snapshot
        } catch (timeout: TimeoutException) {
            // Remove it only if it has not started. A running non-suspending
            // app function is not interrupted; it keeps the worker slot, and
            // its late result is permanently disregarded.
            inventoryExecutor.remove(task)
            lastFailure = "Alarm inventory exceeded its ${deadlineMillis}ms deadline"
            null
        } catch (failure: ExecutionException) {
            val cause = failure.cause ?: failure
            if (cause is Error) throw cause
            lastFailure = "Alarm inventory failed: ${describe(cause)}"
            null
        } catch (cancelled: CancellationException) {
            // Caller cancellation is not an inventory failure. Remove a task
            // that has not started; do not interrupt an app function already
            // running on the inventory worker.
            inventoryExecutor.remove(task)
            throw cancelled
        } catch (failure: Exception) {
            lastFailure = "Alarm inventory unavailable: ${describe(failure)}"
            null
        }
    }

    private suspend fun invokeCallback(
        name: String,
        callback: suspend (GateCallbacks) -> Unit
    ): String {
        val registered = callbacks ?: run {
            lastFailure = "GateCallbacks is not registered"
            return CALLBACK_FAILED
        }

        return try {
            withTimeout(callbackDeadlineMillis) {
                callback(registered)
            }
            lastFailure = null
            CALLBACK_COMPLETE
        } catch (timeout: TimeoutCancellationException) {
            lastFailure = "$name exceeded its ${callbackDeadlineMillis}ms deadline"
            CALLBACK_TIMED_OUT
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            lastFailure = "$name failed: ${describe(failure)}"
            CALLBACK_FAILED
        }
    }

    private fun immutableInventorySnapshot(
        declared: Set<AlarmIdentity>
    ): Set<AlarmIdentity>? {
        val keys = HashSet<String>(declared.size)
        val copy = LinkedHashSet<AlarmIdentity>(declared.size)
        for (identity in declared) {
            if (identity.key.isBlank() || !keys.add(identity.key)) return null
            val categories = Collections.unmodifiableSet(LinkedHashSet(identity.categories))
            copy += identity.copy(categories = categories)
        }
        return Collections.unmodifiableSet(copy)
    }

    private fun describe(failure: Throwable): String =
        failure.javaClass.simpleName + ": " + (failure.message ?: "no detail")

    companion object {
        const val CALLBACK_COMPLETE = "COMPLETE"
        const val CALLBACK_FAILED = "FAILED"
        const val CALLBACK_TIMED_OUT = "TIMED_OUT"

        const val CALLBACK_DEADLINE_MILLIS = 1_000L
        const val INVENTORY_DEADLINE_MILLIS = 2_000L

        private fun newInventoryExecutor(): ThreadPoolExecutor =
            ThreadPoolExecutor(
                1,
                1,
                0L,
                TimeUnit.MILLISECONDS,
                ArrayBlockingQueue(1),
                { runnable ->
                    Thread(runnable, "CpanelAlarmInventory").apply { isDaemon = true }
                },
                ThreadPoolExecutor.AbortPolicy()
            )
    }
}
