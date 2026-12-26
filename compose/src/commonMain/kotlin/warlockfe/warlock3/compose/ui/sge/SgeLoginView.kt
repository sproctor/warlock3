package warlockfe.warlock3.compose.ui.sge

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import warlockfe.warlock3.compose.shim.WarlockButton
import warlockfe.warlock3.compose.shim.WarlockLabeledPasswordField
import warlockfe.warlock3.compose.shim.WarlockLabeledTextField
import warlockfe.warlock3.compose.shim.WarlockOutlinedButton
import warlockfe.warlock3.core.prefs.models.AccountEntity

/** The form of the SGE connect wizard that takes an account's username and password. */
@Composable
fun SgeLoginView(
    initialUsername: String?,
    onSubmit: (AccountEntity) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val username = rememberTextFieldState(initialUsername ?: "")
    val password = rememberTextFieldState()

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Column(
                modifier = Modifier.align(Alignment.Center),
            ) {
                WarlockLabeledTextField(
                    state = username,
                    label = "Username",
                    modifier = Modifier.padding(8.dp).width(280.dp),
                )
                WarlockLabeledPasswordField(
                    state = password,
                    label = "Password",
                    modifier = Modifier.padding(8.dp).width(280.dp),
                )
            }
        }
        Row(
            modifier =
                Modifier
                    .padding(16.dp)
                    .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            WarlockOutlinedButton(onClick = onCancel, text = "Cancel")
            WarlockButton(
                onClick = {
                    onSubmit(
                        AccountEntity(
                            username.text.toString().trim(),
                            password.text.toString().trim(),
                        ),
                    )
                },
                text = "Next",
            )
        }
    }
}
