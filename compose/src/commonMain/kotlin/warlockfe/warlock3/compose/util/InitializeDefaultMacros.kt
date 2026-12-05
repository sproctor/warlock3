package warlockfe.warlock3.compose.util

import androidx.compose.ui.input.key.Key
import warlockfe.warlock3.compose.macros.numPadNavigationKeys
import warlockfe.warlock3.core.macro.MacroKeyCombo
import warlockfe.warlock3.core.prefs.repositories.ClientSettingRepository
import warlockfe.warlock3.core.prefs.repositories.MacroRepository

// Bump this and tag new entries in [defaultGlobalMacros] with the new number whenever defaults are
// added, so existing users get them on upgrade (see [seedAndMigrateDefaultMacros]).
const val MACRO_DEFAULTS_VERSION = 6

data class DefaultMacro(
    val keyCombo: MacroKeyCombo,
    val action: String,
    val sinceVersion: Int,
)

// TODO: refactor Macros to use a custom datatype and remove compose dependency
val defaultGlobalMacros: List<DefaultMacro> =
    listOf(
        DefaultMacro(MacroKeyCombo(Key.DirectionUp.keyCode), "{HistoryPrev}", 1),
        DefaultMacro(MacroKeyCombo(Key.DirectionDown.keyCode), "{HistoryNext}", 1),
        DefaultMacro(MacroKeyCombo(Key.NumPad1.keyCode), "\\xsw\\r\\?", 1),
        DefaultMacro(MacroKeyCombo(Key.NumPad2.keyCode), "\\xs\\r\\?", 1),
        DefaultMacro(MacroKeyCombo(Key.NumPad3.keyCode), "\\xse\\r\\?", 1),
        DefaultMacro(MacroKeyCombo(Key.NumPad4.keyCode), "\\xw\\r\\?", 1),
        DefaultMacro(MacroKeyCombo(Key.NumPad5.keyCode), "\\xout\\r\\?", 1),
        DefaultMacro(MacroKeyCombo(Key.NumPad6.keyCode), "\\xe\\r\\?", 1),
        DefaultMacro(MacroKeyCombo(Key.NumPad7.keyCode), "\\xnw\\r\\?", 1),
        DefaultMacro(MacroKeyCombo(Key.NumPad8.keyCode), "\\xn\\r\\?", 1),
        DefaultMacro(MacroKeyCombo(Key.NumPad9.keyCode), "\\xne\\r\\?", 1),
        DefaultMacro(MacroKeyCombo(Key.NumPad0.keyCode), "\\xdown\\r\\?", 1),
        DefaultMacro(MacroKeyCombo(Key.NumPadDot.keyCode), "\\xup\\r\\?", 1),
        DefaultMacro(MacroKeyCombo(Key.Escape.keyCode), "{StopScript}", 1),
        DefaultMacro(MacroKeyCombo(Key.Escape.keyCode, shift = true), "{PauseScript}", 1),
        DefaultMacro(MacroKeyCombo(Key.NumPadEnter.keyCode), "{ReturnOrRepeatLast}", 1),
        DefaultMacro(MacroKeyCombo(Key.Enter.keyCode, ctrl = true), "{RepeatLast}", 1),
        DefaultMacro(MacroKeyCombo(Key.Enter.keyCode, alt = true), "{RepeatSecondToLast}", 1),
        DefaultMacro(MacroKeyCombo(Key.NumPadEnter.keyCode, ctrl = true), "{RepeatLast}", 1),
        DefaultMacro(MacroKeyCombo(Key.NumPadEnter.keyCode, alt = true), "{RepeatSecondToLast}", 1),
        DefaultMacro(MacroKeyCombo(Key.PageUp.keyCode), "{PageUp}", 1),
        DefaultMacro(MacroKeyCombo(Key.PageDown.keyCode), "{PageDown}", 1),
        DefaultMacro(MacroKeyCombo(Key.U.keyCode, ctrl = true), "{ClearToStart}", 1),
        DefaultMacro(MacroKeyCombo(Key.K.keyCode, ctrl = true), "{ClearToEnd}", 1),
        DefaultMacro(MacroKeyCombo(Key.R.keyCode, ctrl = true), "{HistorySearch}", 2),
        DefaultMacro(MacroKeyCombo(Key.R.keyCode, ctrl = true, shift = true), "{HistorySearchExit}", 2),
        DefaultMacro(MacroKeyCombo(Key.F.keyCode, ctrl = true), "{FindNext}", 3),
        DefaultMacro(MacroKeyCombo(Key.F.keyCode, ctrl = true, shift = true), "{FindPrev}", 3),
        // These were removed here once, when the macros behind them could only reach the command
        // entry that the platform already handles; SelectionContainer finally added a usable state,
        // which allows us to implement them as intended.
        DefaultMacro(MacroKeyCombo(Key.C.keyCode, ctrl = true), "{Copy}", 4),
        DefaultMacro(MacroKeyCombo(Key.V.keyCode, ctrl = true), "{Paste}", 4),
        DefaultMacro(MacroKeyCombo(Key.X.keyCode, ctrl = true), "{Cut}", 4),
        DefaultMacro(MacroKeyCombo(Key.A.keyCode, ctrl = true), "{SelectAll}", 4),
        // The rest of Wrayth's default scrolling keys.
        DefaultMacro(MacroKeyCombo(Key.PageUp.keyCode, shift = true), "{LineUp}", 5),
        DefaultMacro(MacroKeyCombo(Key.PageDown.keyCode, shift = true), "{LineDown}", 5),
        DefaultMacro(MacroKeyCombo(Key.PageUp.keyCode, ctrl = true), "{BufferTop}", 5),
        DefaultMacro(MacroKeyCombo(Key.PageDown.keyCode, ctrl = true), "{BufferBottom}", 5),
        DefaultMacro(MacroKeyCombo(Key.MoveHome.keyCode, ctrl = true), "{BufferTop}", 5),
        DefaultMacro(MacroKeyCombo(Key.MoveEnd.keyCode, ctrl = true), "{BufferBottom}", 5),
    ) + numPadScrollMacros()

// The same scrolling keys on the keypad with Num Lock off, where the platform tells them apart from
// the dedicated ones.
private fun numPadScrollMacros(): List<DefaultMacro> {
    val keys = numPadNavigationKeys ?: return emptyList()
    return listOf(
        DefaultMacro(MacroKeyCombo(keys.pageUp.keyCode), "{PageUp}", 6),
        DefaultMacro(MacroKeyCombo(keys.pageDown.keyCode), "{PageDown}", 6),
        DefaultMacro(MacroKeyCombo(keys.pageUp.keyCode, shift = true), "{LineUp}", 6),
        DefaultMacro(MacroKeyCombo(keys.pageDown.keyCode, shift = true), "{LineDown}", 6),
        DefaultMacro(MacroKeyCombo(keys.pageUp.keyCode, ctrl = true), "{BufferTop}", 6),
        DefaultMacro(MacroKeyCombo(keys.pageDown.keyCode, ctrl = true), "{BufferBottom}", 6),
        DefaultMacro(MacroKeyCombo(keys.home.keyCode, ctrl = true), "{BufferTop}", 6),
        DefaultMacro(MacroKeyCombo(keys.end.keyCode, ctrl = true), "{BufferBottom}", 6),
    )
}

/** Seeds the full current default set, but only when no global macros exist (used by reset-to-defaults). */
suspend fun MacroRepository.insertDefaultMacrosIfNeeded() {
    if (getGlobalCount() == 0) {
        defaultGlobalMacros.forEach { put("global", it.keyCombo, it.action) }
    }
}

/**
 * Seeds defaults on a fresh install and merges newly introduced defaults into existing installs on
 * upgrade. Only defaults whose key combo isn't already bound are added, so user-rebound keys are
 * preserved. Users without a recorded version (a fresh install, or anyone from before this marker
 * existed) get the full default set: defaults were added in waves without a migration, so some
 * existing users are missing macros they should have. We'd rather re-add a default the user deleted
 * (they can delete it again) than leave them without one. Once the marker is recorded, later runs add
 * only defaults newer than it. Run once at startup.
 */
suspend fun MacroRepository.seedAndMigrateDefaultMacros(clientSettings: ClientSettingRepository) {
    val baseline = clientSettings.getMacroDefaultsVersion() ?: 0
    addMissingGlobalMacros(
        defaultGlobalMacros.filter { it.sinceVersion > baseline }.map { it.keyCombo to it.action },
    )
    clientSettings.putMacroDefaultsVersion(MACRO_DEFAULTS_VERSION)
}
