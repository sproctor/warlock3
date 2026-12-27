package warlockfe.warlock3.core.util

import co.touchlab.kermit.Logger
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * [runCatching] for a [block] that suspends. Plain `runCatching` also catches the exception that
 * cancels the calling coroutine, which then carries on and handles its own cancellation as though
 * the work had failed.
 *
 * Whether the caller was cancelled is asked of the caller, not read off the exception: cancelling
 * can surface as something else (an I/O error from a socket closed under the block), and a
 * `CancellationException` can be about something else (a timeout inside [block], a client somebody
 * closed), in which case it is a failure like any other.
 */
suspend inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
    runCatching(block).onFailure { currentCoroutineContext().ensureActive() }

/**
 * Runs a [cleanup] whose failure changes nothing for the caller: closing what is being abandoned,
 * deleting a leftover. If anything afterwards depends on it having worked, this is the wrong call.
 */
inline fun bestEffort(
    what: String,
    cleanup: () -> Unit,
) {
    runCatching(cleanup).onFailure { Logger.d(it) { "Could not $what" } }
}
