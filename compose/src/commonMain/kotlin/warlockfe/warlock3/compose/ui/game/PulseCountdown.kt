package warlockfe.warlock3.compose.ui.game

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import warlockfe.warlock3.core.client.PulseInfo
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * What the pulse box in the hands row says about the next pulse, [now]: which pool it is for, and
 * how far off it is. The game only says the next pulse is due between [PulseInfo.minSeconds] and
 * [PulseInfo.maxSeconds] after the last, so before that window opens this counts down both ends
 * ("Mana in 12–41s"), inside it counts down the latest it can come ("Mana due, ≤20s"), and once the
 * window has passed without a pulse it says so.
 */
internal fun pulseCountdownText(
    pulse: PulseInfo,
    now: Instant,
): String {
    val pool = if (pulse.manaNext) "Mana" else "Vitals"
    val elapsedMs = (now - pulse.time).inWholeMilliseconds.coerceAtLeast(0)

    // Whole seconds left until each end of the window, rounded up, as the roundtime counter does.
    fun secondsUntil(seconds: Int): Long = (seconds * 1000L - elapsedMs + 999) / 1000
    val toMin = secondsUntil(pulse.minSeconds)
    val toMax = secondsUntil(pulse.maxSeconds)
    return when {
        toMin > 0 -> "$pool in $toMin–${toMax}s"
        toMax > 0 -> "$pool due, ≤${toMax}s"
        else -> "$pool overdue"
    }
}

/**
 * [pulseCountdownText] for [pulse], updated on each second boundary until the pulse is overdue
 * (after which the text no longer changes). Null before the game has sent a pulse.
 */
@Composable
internal fun pulseCountdown(
    pulse: PulseInfo?,
    getCurrentTime: () -> Instant,
): String? {
    val currentGetCurrentTime by rememberUpdatedState(getCurrentTime)
    var text by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pulse) {
        if (pulse == null) {
            text = null
            return@LaunchedEffect
        }
        val end = pulse.time + pulse.maxSeconds.seconds
        while (true) {
            val now = currentGetCurrentTime()
            text = pulseCountdownText(pulse, now)
            if (now >= end) break
            // Tick on the pulse's own second boundaries, so the counts change together.
            val msIntoSecond = (now - pulse.time).inWholeMilliseconds.mod(1000L)
            delay(if (msIntoSecond == 0L) 1.seconds else (1000L - msIntoSecond).milliseconds)
        }
    }
    return text
}
