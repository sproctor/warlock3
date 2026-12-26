package warlockfe.warlock3.core.util

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs

class RunCatchingTest {
    @Test
    fun aCancelledCallerDoesNotCarryOn() =
        runBlocking {
            val reached = CompletableDeferred<Unit>()
            var carriedOn = false
            val job =
                launch {
                    runCatchingCancellable {
                        reached.complete(Unit)
                        awaitCancellation()
                    }.onFailure { carriedOn = true }
                }
            reached.await()

            job.cancelAndJoin()

            assertFalse(carriedOn)
        }

    @Test
    fun aCancellationThatIsNotTheCallersIsAFailure() =
        runBlocking {
            val result = runCatchingCancellable { throw CancellationException("the client was closed") }

            assertIs<CancellationException>(result.exceptionOrNull())
            Unit
        }

    @Test
    fun resultsAndOrdinaryFailuresAreAsInRunCatching() =
        runBlocking {
            assertEquals(1, runCatchingCancellable { 1 }.getOrNull())
            assertIs<IllegalStateException>(runCatchingCancellable { error("no") }.exceptionOrNull())
            Unit
        }
}
