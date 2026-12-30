@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.account.atmosphere

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.logdate.feature.core.settings.account.signin.SignInMethodsScreen
import app.logdate.ui.common.SettingsDefaults
import org.koin.compose.viewmodel.koinViewModel

/** Hosts Ways to sign in together with the gated App passwords section and one-time secret dialog. */
@Composable
internal fun SignInMethodsWithAppPasswords(
    onBack: () -> Unit,
    viewModel: AtmosphereIdentityViewModel = koinViewModel(),
) {
    val atmosphereState by viewModel.state.collectAsStateWithLifecycle()
    val atmosphereActions = remember(viewModel, onBack) { viewModel.actions(onBack) }
    val loadedPasswords = atmosphereState.appPasswords as? AppPasswordsSectionState.Loaded

    SignInMethodsScreen(
        onBack = onBack,
        appPasswordsContent =
            if (loadedPasswords != null && atmosphereState.canCreateAppPassword) {
                {
                    AppPasswordsSection(
                        passwords = loadedPasswords.passwords,
                        activeAction = atmosphereState.activeAction,
                        onCreateAppPassword = atmosphereActions.onCreateAppPassword,
                        onRevokeAppPassword = atmosphereActions.onRevokeAppPassword,
                        modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                    )
                }
            } else {
                null
            },
    )

    atmosphereState.oneTimeAppPassword?.let { secret ->
        AppPasswordCreatedDialog(
            oneTimePassword = secret,
            onDone = atmosphereActions.onDismissOneTimePassword,
        )
    }
}
