package com.unpainllama.cpanel.shared

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class GateCallbackRunnerTest {
    @Test
    fun callbackCompletionFailureAndDeadlineUseSectionFourVocabulary() = runBlocking {
        val successRunner = GateCallbackRunner(callbackDeadlineMillis = 100L)
        successRunner.register(callbacks(
            onOff = {},
            onRestore = {}
        ))
        assertEquals("COMPLETE", successRunner.onTurnedOff())
        assertEquals("COMPLETE", successRunner.onRestored())

        val failureRunner = GateCallbackRunner(callbackDeadlineMillis = 100L)
        failureRunner.register(callbacks(
            onOff = { throw IllegalStateException("save failed") },
            onRestore = {}
        ))
        assertEquals("FAILED", failureRunner.onTurnedOff())
        assertTrue(failureRunner.lastFailure.orEmpty().contains("save failed"))

        val timeoutRunner = GateCallbackRunner(callbackDeadlineMillis = 25L)
        timeoutRunner.register(callbacks(
            onOff = { delay(250L) },
            onRestore = {}
        ))
        assertEquals("TIMED_OUT", timeoutRunner.onTurnedOff())
    }

    @Test
    fun callerCancellationPropagatesFromAppCallback() = runBlocking {
        val runner = GateCallbackRunner(callbackDeadlineMillis = 1_000L)
        runner.register(callbacks(
            onOff = { delay(Long.MAX_VALUE) },
            onRestore = {}
        ))
        val callback = launch { runner.onTurnedOff() }
        delay(20L)
        callback.cancelAndJoin()
        assertTrue(callback.isCancelled)
    }

    @Test
    fun missingRegistrationFailsCallbacksAndMakesInventoryUnavailable() = runBlocking {
        val runner = GateCallbackRunner(callbackDeadlineMillis = 100L)
        assertEquals("FAILED", runner.onTurnedOff())
        assertNull(runner.declaredAlarmInventory(100L))
    }

    @Test
    fun emptyInventoryIsValidAndReturnedInventoryIsDefensiveAndImmutable() = runBlocking {
        val executor = inventoryExecutor()
        val runner = GateCallbackRunner(executor, callbackDeadlineMillis = 100L)
        val categories = linkedSetOf("com.example.ALARM")
        val source = linkedSetOf(alarm("daily", categories = categories))
        runner.register(callbacks(
            inventory = { source },
            onOff = {},
            onRestore = {}
        ))

        try {
            val snapshot = runner.declaredAlarmInventory(500L)
            assertNotNull(snapshot)
            assertEquals(setOf("daily"), snapshot!!.map { it.key }.toSet())
            source.clear()
            categories += "late.mutation"
            assertEquals(setOf("com.example.ALARM"), snapshot.single().categories)
            var mutationRejected = false
            try {
                (snapshot as MutableSet).clear()
            } catch (_: UnsupportedOperationException) {
                mutationRejected = true
            }
            assertTrue(mutationRejected)
        } finally {
            executor.shutdownNow()
        }

        val emptyRunner = GateCallbackRunner(callbackDeadlineMillis = 100L)
        emptyRunner.register(callbacks(inventory = { emptySet() }, onOff = {}, onRestore = {}))
        assertEquals(emptySet<AlarmIdentity>(), emptyRunner.declaredAlarmInventory(500L))
    }

    @Test
    fun duplicateOrBlankInventoryKeysAreRejectedRatherThanTreatedAsEmpty() = runBlocking {
        val duplicateRunner = GateCallbackRunner(callbackDeadlineMillis = 100L)
        duplicateRunner.register(callbacks(
            inventory = {
                linkedSetOf(
                    alarm("same", requestCode = 1),
                    alarm("same", requestCode = 2)
                )
            },
            onOff = {},
            onRestore = {}
        ))
        assertNull(duplicateRunner.declaredAlarmInventory(500L))
        assertTrue(duplicateRunner.lastFailure.orEmpty().contains("duplicate"))

        val blankRunner = GateCallbackRunner(callbackDeadlineMillis = 100L)
        blankRunner.register(callbacks(
            inventory = { setOf(alarm("  ")) },
            onOff = {},
            onRestore = {}
        ))
        assertNull(blankRunner.declaredAlarmInventory(500L))
    }

    @Test
    fun timedOutInventoryKeepsItsSingleWorkerOccupiedAndLateResultIsNotAccepted() = runBlocking {
        val executor = inventoryExecutor()
        val runner = GateCallbackRunner(executor, callbackDeadlineMillis = 100L)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val invocationCount = AtomicInteger()
        runner.register(callbacks(
            inventory = {
                invocationCount.incrementAndGet()
                entered.countDown()
                release.await()
                setOf(alarm("late"))
            },
            onOff = {},
            onRestore = {}
        ))

        try {
            assertNull(runner.declaredAlarmInventory(40L))
            assertTrue(entered.await(1L, TimeUnit.SECONDS))
            // A second request may wait in the single bounded queue slot, but
            // is removed when its own deadline expires. The active callback
            // keeps the one worker occupied and is not replaced.
            assertNull(runner.declaredAlarmInventory(40L))
            assertEquals(1, invocationCount.get())
            assertEquals(0, executor.queue.size)
            assertTrue(runner.lastFailure.orEmpty().contains("deadline"))
        } finally {
            release.countDown()
            executor.shutdownNow()
        }
    }

    private fun callbacks(
        inventory: () -> Set<AlarmIdentity> = { emptySet() },
        onOff: suspend () -> Unit,
        onRestore: suspend () -> Unit
    ): GateCallbacks = object : GateCallbacks {
        override fun declaredAlarmInventory(): Set<AlarmIdentity> = inventory()
        override suspend fun onTurnedOff() = onOff()
        override suspend fun onRestored() = onRestore()
    }

    private fun alarm(
        key: String,
        requestCode: Int = 0,
        categories: Set<String> = emptySet()
    ) = AlarmIdentity(
        key = key,
        pendingIntentKind = PendingIntentKind.BROADCAST,
        requestCode = requestCode,
        action = "com.example.ALARM",
        dataUri = null,
        mimeType = null,
        intentIdentifier = null,
        packageName = "com.example.participant",
        componentName = "com.example.participant.AlarmReceiver",
        categories = categories
    )

    private fun inventoryExecutor() = ThreadPoolExecutor(
        1,
        1,
        0L,
        TimeUnit.MILLISECONDS,
        ArrayBlockingQueue(1),
        { runnable -> Thread(runnable, "GateCallbackRunnerTest").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy()
    )
}
