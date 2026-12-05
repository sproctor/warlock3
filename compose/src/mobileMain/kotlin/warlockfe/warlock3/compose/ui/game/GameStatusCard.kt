package warlockfe.warlock3.compose.ui.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import warlockfe.warlock3.compose.ui.window.PanelContent
import warlockfe.warlock3.compose.util.LocalBaseStyle
import warlockfe.warlock3.core.text.toStyleDefinition

/**
 * The phone status card: vitals (the game-provided minivitals bars), the hands, and the active
 * condition chips, grouped on a tonal surface. Replaces the dense indicator grid on phones.
 */
@Composable
fun GameStatusCard(
    viewModel: GameViewModel,
    modifier: Modifier = Modifier,
) {
    val style = LocalBaseStyle.current.toStyleDefinition()
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val vitalBars by viewModel.vitalBars.collectAsState()
            PanelContent(
                dataObjects = vitalBars,
                panelId = null,
                modifier = Modifier.fillMaxWidth().height(16.dp),
                onAction = {
                    // Vitals are display-only.
                },
                style = style,
            )
            if (viewModel.handsShown.collectAsState().value) {
                HandsView(
                    blocks = viewModel.handBlocks.collectAsState().value,
                    left = viewModel.leftHand.collectAsState(null).value,
                    right = viewModel.rightHand.collectAsState(null).value,
                    spell = viewModel.spellHand.collectAsState(null).value,
                    pulse =
                        pulseCountdown(
                            pulse = viewModel.lastPulse.collectAsState().value,
                            getCurrentTime = viewModel::getCurrentTime,
                        ),
                )
            }
            val indicators by viewModel.indicators.collectAsState(emptySet())
            ConditionChips(indicators = indicators, modifier = Modifier.fillMaxWidth())
        }
    }
}
