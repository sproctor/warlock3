import warlockfe.warlock3.core.client.PanelObject
import warlockfe.warlock3.core.client.PulseInfo
import warlockfe.warlock3.wrayth.util.PulseTimer
import warlockfe.warlock3.wrayth.util.pulseTimer
import warlockfe.warlock3.wrayth.util.pulseTimerObjects
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class PulseTimersTest {
    private val start = Instant.fromEpochSeconds(1_798_207_450)
    private val manaNext = PulseInfo(time = start, manaNext = true, minSeconds = 46, maxSeconds = 75)

    private fun mana(
        after: Duration,
        pulse: PulseInfo = manaNext,
    ) = pulseTimer(pulse, mana = true, now = start + after)

    private fun vitals(after: Duration) = pulseTimer(manaNext, mana = false, now = start + after)

    @Test
    fun theNextPoolCountsDownToTheSoonestPulseThenIsReady() {
        assertEquals(PulseTimer("0:46", 100), mana(0.seconds))
        assertEquals(PulseTimer("0:23", 50), mana(23.seconds))
        assertEquals("0:13", mana(33_500.milliseconds).text)
        assertEquals("0:01", mana(45_999.milliseconds).text)
        assertEquals(PulseTimer("Ready", 0), mana(46.seconds))
        assertEquals(PulseTimer("Ready", 0), mana(10.minutes))
    }

    @Test
    fun theOtherPoolIsTwoPulsesAway() {
        assertEquals(PulseTimer("1:32", 100), vitals(0.seconds))
        assertEquals("0:46", vitals(46.seconds).text)
        // By now the pulse between them should have come and restarted this
        assertEquals(PulseTimer("Waiting", 0), vitals(92.seconds))
    }

    @Test
    fun theGamesOwnMinimumIsUsed() {
        assertEquals("0:30", mana(0.seconds, manaNext.copy(minSeconds = 30, maxSeconds = 60)).text)
    }

    @Test
    fun aClockBehindThePulseStartsFromTheFullTime() {
        assertEquals(PulseTimer("0:46", 100), mana((-2).seconds))
    }

    @Test
    fun thereIsARowForEachPoolBeforeAnyPulse() {
        val objects = pulseTimerObjects(pulse = null, now = start)
        assertEquals(
            listOf("Mana Pulse", "Vitals Pulse"),
            objects.filterIsInstance<PanelObject.ProgressBar>().map { it.text },
        )
        assertEquals(
            listOf("Waiting", "Waiting"),
            objects.filterIsInstance<PanelObject.Label>().map { it.value },
        )
    }
}
