package de.tiktak.grocman.core.shell.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.tiktak.grocman.core.session.SessionState
import de.tiktak.grocman.core.shell.AppViewModel
import de.tiktak.grocman.core.ui.LocalTexts
import de.tiktak.grocman.core.ui.theme.GrocmanTheme
import de.tiktak.grocman.feature.login.ui.SignInScreen
import de.tiktak.grocman.feature.password.ui.PasswordChangeScreen
import de.tiktak.grocman.feature.unlock.ui.LockedScreen
import de.tiktak.grocman.feature.unlock.ui.UnlockOfferScreen

/**
 * The whole app (A00.1): theme, texts of the chosen language, and the screen the session allows. A language switch
 * replaces [LocalTexts] and redraws every text at once, without restarting the activity (A00.5).
 */
@Composable
fun GrocmanApp(viewModel: AppViewModel = hiltViewModel()) {
    val texts by viewModel.texts.collectAsStateWithLifecycle()
    val colorScheme by viewModel.colorScheme.collectAsStateWithLifecycle()
    val session by viewModel.sessionState.collectAsStateWithLifecycle()
    GrocmanTheme(colorScheme) {
        CompositionLocalProvider(
            LocalTexts provides texts,
            LocalFeatures provides viewModel.features,
            LocalKeepUnlocked provides viewModel::keepUnlocked,
        ) {
            SessionContent(session)
        }
    }
}

@Composable
private fun SessionContent(session: SessionState) {
    when (session) {
        SessionState.Starting -> Starting()
        is SessionState.SignedOut -> SignInScreen()
        SessionState.Locked -> LockedScreen()
        is SessionState.PasswordChangeRequired -> PasswordChangeScreen()
        is SessionState.UnlockOffer -> UnlockOfferScreen()
        is SessionState.SignedIn -> CompositionLocalProvider(LocalUser provides session.user) { MainShell() }
    }
}

@Composable
private fun Starting() {
    Surface(Modifier.fillMaxSize()) {
        Box(contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    }
}
