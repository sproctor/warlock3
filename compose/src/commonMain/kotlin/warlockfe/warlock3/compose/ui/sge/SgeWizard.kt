package warlockfe.warlock3.compose.ui.sge

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import warlockfe.warlock3.compose.shim.WarlockSurface
import warlockfe.warlock3.compose.shim.WarlockText
import warlockfe.warlock3.core.prefs.models.AccountEntity

@Composable
fun SgeWizard(
    viewModel: SgeViewModel,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    WarlockSurface(modifier = modifier.fillMaxSize()) {
        when (val currentState = viewModel.state.value) {
            SgeViewState.SgeAccountSelector -> {
                val accounts: List<AccountEntity>? by viewModel.accounts.collectAsState(initial = null)
                accounts?.let { loaded ->
                    SgeAccountSelectorView(
                        accounts = loaded,
                        onAccountSelect = { account ->
                            viewModel.accountSelected(account)
                        },
                        onSaveAccount = { account ->
                            viewModel.saveAccount(account)
                            viewModel.accountSelected(account)
                        },
                        onCancel = onCancel,
                    )
                } ?: SgeLoadingView("Loading accounts")
            }

            SgeViewState.SgeLoadingGameList -> {
                SgeLoadingView("Loading game list")
            }

            is SgeViewState.SgeGameSelector -> {
                SgeChoiceView(
                    choices = currentState.games,
                    label = { it.title },
                    onSelect = { viewModel.gameSelected(it) },
                    onBackPress = { viewModel.goBack() },
                )
            }

            is SgeViewState.SgeLoadingCharacterList -> {
                SgeLoadingView("Loading character list for game: ${currentState.game.code}")
            }

            is SgeViewState.SgeCharacterSelector -> {
                SgeChoiceView(
                    choices = currentState.characters,
                    label = { it.name },
                    onSelect = { character ->
                        viewModel.characterSelected(currentState.game, character)
                    },
                    onBackPress = { viewModel.goBack() },
                )
            }

            is SgeViewState.SgeConnecting -> {
                SgeLoadingView("Connecting to SGE server")
            }

            is SgeViewState.SgeError -> {
                SgeErrorView(currentState.error, backPressed = { if (!viewModel.goBack()) onCancel() })
            }

            is SgeViewState.SgeConnectingToGame -> {}
        }
    }
}

@Composable
private fun SgeLoadingView(
    message: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize()) {
        WarlockText(modifier = Modifier.align(Alignment.Center), text = message)
    }
}
