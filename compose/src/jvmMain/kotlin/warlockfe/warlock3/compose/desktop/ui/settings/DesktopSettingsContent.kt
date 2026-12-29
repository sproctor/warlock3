package warlockfe.warlock3.compose.desktop.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import warlockfe.warlock3.compose.crash.CrashReporting
import warlockfe.warlock3.compose.ui.settings.ActionsView
import warlockfe.warlock3.compose.ui.settings.AliasView
import warlockfe.warlock3.compose.ui.settings.AlterationsView
import warlockfe.warlock3.compose.ui.settings.GeneralSettingsView
import warlockfe.warlock3.compose.ui.settings.HighlightsView
import warlockfe.warlock3.compose.ui.settings.IgnoresView
import warlockfe.warlock3.compose.ui.settings.MacrosView
import warlockfe.warlock3.compose.ui.settings.NamesView
import warlockfe.warlock3.compose.ui.settings.PresetsView
import warlockfe.warlock3.compose.ui.settings.ProvideSettingsViewModelStore
import warlockfe.warlock3.compose.ui.settings.SettingsPage
import warlockfe.warlock3.compose.ui.settings.SettingsViewModel
import warlockfe.warlock3.compose.ui.settings.SettingsViewModelFactory
import warlockfe.warlock3.compose.ui.settings.VariablesView
import warlockfe.warlock3.compose.ui.settings.WindowSettingsLiveContext
import warlockfe.warlock3.compose.ui.settings.WindowsView
import warlockfe.warlock3.core.client.GameCharacter

@Composable
fun DesktopSettingsContent(
    page: SettingsPage,
    currentCharacter: GameCharacter?,
    settingsViewModelFactory: SettingsViewModelFactory,
    crashReporting: CrashReporting,
    initialWindowTarget: String? = null,
    windowLiveContext: WindowSettingsLiveContext? = null,
) {
    ProvideSettingsViewModelStore {
        SettingsPageContent(
            page = page,
            currentCharacter = currentCharacter,
            settingsViewModelFactory = settingsViewModelFactory,
            crashReporting = crashReporting,
            initialWindowTarget = initialWindowTarget,
            windowLiveContext = windowLiveContext,
        )
    }
}

@Composable
private fun SettingsPageContent(
    page: SettingsPage,
    currentCharacter: GameCharacter?,
    settingsViewModelFactory: SettingsViewModelFactory,
    crashReporting: CrashReporting,
    initialWindowTarget: String?,
    windowLiveContext: WindowSettingsLiveContext?,
    settingsViewModel: SettingsViewModel = viewModel { settingsViewModelFactory.settings() },
) {
    val characters by settingsViewModel.characters.collectAsState()

    // Each page's view models live as long as the page is showing.
    ProvideSettingsViewModelStore(page, currentCharacter) {
        when (page) {
            SettingsPage.General -> {
                GeneralSettingsView(
                    viewModel = viewModel { settingsViewModelFactory.general(currentCharacter) },
                    characters = characters,
                )
            }

            SettingsPage.CrashReports -> {
                DesktopCrashReportsView(crashReporting = crashReporting)
            }

            SettingsPage.Variables -> {
                VariablesView(
                    viewModel = viewModel { settingsViewModelFactory.variables(currentCharacter) },
                    characters = characters,
                )
            }

            SettingsPage.Macros -> {
                MacrosView(
                    viewModel = viewModel { settingsViewModelFactory.macros(currentCharacter) },
                    characters = characters,
                )
            }

            SettingsPage.Highlights -> {
                HighlightsView(
                    viewModel = viewModel { settingsViewModelFactory.highlights(currentCharacter) },
                    allCharacters = characters,
                )
            }

            SettingsPage.Names -> {
                NamesView(
                    viewModel = viewModel { settingsViewModelFactory.names(currentCharacter) },
                    allCharacters = characters,
                )
            }

            SettingsPage.Ignores -> {
                IgnoresView(
                    viewModel = viewModel { settingsViewModelFactory.ignores(currentCharacter) },
                    allCharacters = characters,
                )
            }

            SettingsPage.TextStyles -> {
                PresetsView(
                    viewModel = viewModel { settingsViewModelFactory.presets(currentCharacter) },
                    characters = characters,
                )
            }

            SettingsPage.Windows -> {
                WindowsView(
                    viewModel = viewModel { settingsViewModelFactory.windows(currentCharacter) },
                    characters = characters,
                    windowLiveContext = windowLiveContext,
                    initialWindowTarget = initialWindowTarget,
                )
            }

            SettingsPage.Aliases -> {
                AliasView(
                    viewModel = viewModel { settingsViewModelFactory.aliases(currentCharacter) },
                    allCharacters = characters,
                )
            }

            SettingsPage.Alterations -> {
                AlterationsView(
                    viewModel = viewModel { settingsViewModelFactory.alterations(currentCharacter) },
                    allCharacters = characters,
                )
            }

            SettingsPage.Actions -> {
                ActionsView(
                    viewModel = viewModel { settingsViewModelFactory.actions(currentCharacter) },
                    allCharacters = characters,
                )
            }

            SettingsPage.Accounts -> {
                DesktopAccountsView(
                    viewModel = viewModel { settingsViewModelFactory.accounts() },
                )
            }

            SettingsPage.Characters -> {
                DesktopCharactersView(
                    viewModel = viewModel { settingsViewModelFactory.characters() },
                    allCharacters = characters,
                )
            }
        }
    }
}
