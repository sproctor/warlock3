package warlockfe.warlock3.compose.ui.game

import warlockfe.warlock3.core.client.PulseInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class PulseCountdownTest {
    private val start = Instant.fromEpochSeconds(1_000_000)
    private val mana = PulseInfo(time = start, manaNext = true, minSeconds = 46, maxSeconds = 75)

    @Test
    fun countsDownBothEndsBeforeTheWindowOpens() {
        assertEquals("Mana in 46–75s", pulseCountdownText(mana, start))
        // Partial seconds round up, as the roundtime counter's do.
        assertEquals("Mana in 13–42s", pulseCountdownText(mana, start + 33.seconds + 500.milliseconds))
    }

    @Test
    fun countsDownTheLatestInsideTheWindow() {
        assertEquals("Mana due, ≤29s", pulseCountdownText(mana, start + 46.seconds))
        assertEquals("Mana due, ≤1s", pulseCountdownText(mana, start + 74.seconds + 1.milliseconds))
    }

    @Test
    fun saysOverdueOncePastTheWindow() {
        assertEquals("Mana overdue", pulseCountdownText(mana, start + 75.seconds))
        assertEquals("Mana overdue", pulseCountdownText(mana, start + 10.seconds * 60))
    }

    @Test
    fun namesTheOtherPoolWhenManaIsNotNext() {
        val vitals = mana.copy(manaNext = false, minSeconds = 30, maxSeconds = 60)
        assertEquals("Vitals in 30–60s", pulseCountdownText(vitals, start))
    }
}
