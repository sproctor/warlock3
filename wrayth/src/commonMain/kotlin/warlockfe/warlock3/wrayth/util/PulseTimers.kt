package warlockfe.warlock3.wrayth.util

import warlockfe.warlock3.core.client.DataDistance
import warlockfe.warlock3.core.client.PanelJustify
import warlockfe.warlock3.core.client.PanelObject
import warlockfe.warlock3.core.client.Percentage
import warlockfe.warlock3.core.client.PulseInfo
import kotlin.time.Duration

/** The name of the client's own Timers window, a panel that holds [pulseTimerObjects]. */
internal const val TIMERS_WINDOW = "warlocktimers"

/** One pulse row of the Timers window: what it says, and how full its bar is. */
internal data class PulseTimer(
    val text: String,
    val percentLeft: Int,
)

/**
 * How long until the mana pulse, or with [mana] false the vitals (spirit and stamina) one,
 * [sincePulse] after [pulse] came.
 *
 * Counts down to the soonest the pulse can come, as Saga's timer does, and then says "Ready": it is
 * due any moment. The two pools take turns, so the one that is not next is at least two pulses
 * away. "Waiting" is for when there is nothing to count from: no [pulse] yet, or so long since the
 * last that one has been missed.
 */
internal fun pulseTimer(
    pulse: PulseInfo?,
    mana: Boolean,
    sincePulse: Duration,
): PulseTimer {
    if (pulse == null) return PulseTimer("Waiting", 0)
    val isNext = pulse.manaNext == mana
    val totalMs = pulse.minSeconds * 1000L * (if (isNext) 1 else 2)
    val leftMs = totalMs - sincePulse.inWholeMilliseconds
    if (leftMs <= 0) return PulseTimer(if (isNext) "Ready" else "Waiting", 0)
    // Rounded up, as the roundtime counter is
    val seconds = (leftMs + 999) / 1000
    return PulseTimer(
        text = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}",
        percentLeft = (leftMs * 100 / totalMs).toInt(),
    )
}

/** The Timers window's rows, laid out the way the game lays out its Buffs and Cooldowns panels. */
internal fun pulseTimerObjects(
    pulse: PulseInfo?,
    sincePulse: Duration,
): List<PanelObject> =
    listOf("Mana Pulse" to true, "Vitals Pulse" to false).flatMapIndexed { index, (name, mana) ->
        val timer = pulseTimer(pulse, mana, sincePulse)
        val id = if (mana) "manaPulse" else "vitalsPulse"
        val top = index * 16
        listOf(
            PanelObject.ProgressBar(
                id = id,
                left = DataDistance.Percent(Percentage(22)),
                // Level with the time beside it: a panel's label is 21 tall unless its text needs
                // more, and the bar 15.
                top = DataDistance.Pixels(top + 3),
                width = DataDistance.Percent(Percentage(76)),
                height = DataDistance.Pixels(15),
                align = null,
                topAnchor = null,
                leftAnchor = null,
                tooltip = null,
                value = Percentage(timer.percentLeft),
                text = name,
            ),
            PanelObject.Label(
                id = "l$id",
                left = DataDistance.Pixels(0),
                top = DataDistance.Pixels(top),
                width = null,
                // Left to fit the text, which a phone's font size setting can make taller
                height = null,
                align = null,
                topAnchor = null,
                leftAnchor = null,
                tooltip = null,
                value = timer.text,
                justify = PanelJustify.Left,
            ),
        )
    }
