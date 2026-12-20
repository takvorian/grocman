package de.tiktak.grocman.core.shell.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.session.SessionNotice
import de.tiktak.grocman.core.ui.components.MessageCard
import de.tiktak.grocman.core.ui.components.MessageKind
import de.tiktak.grocman.core.ui.text
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.tiktak.grocman.core.session.SessionState
import de.tiktak.grocman.core.shell.AppViewModel
import de.tiktak.grocman.core.shell.SessionViewModels
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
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

/**
 * The screen of the session. While the app is locked again the signed-in shell is not composed at all (N1, N2): no
 * window of it (dialog, popup, menu, sheet) can exist and no back handler of it is registered, so nothing of it can
 * be seen or operated, whatever a feature uses. Its state is kept by a saveable state holder: the navigation back
 * stack and every `rememberSaveable` value come back after unlocking (H1), and so does a dialog whose open state is
 * kept with `rememberSaveable` (it is not shown while locked and is shown again after unlocking). At
 * sign-out the kept state and a waiting link are dropped. Back on the lock screen moves the app to the background.
 */
@Composable
private fun SessionContent(session: SessionState) {
    val shellState = rememberSaveableStateHolder()
    val sessionViewModels: SessionViewModels = viewModel()
    val pendingLink = LocalPendingLink.current
    if (session is SessionState.SignedOut) {
        LaunchedEffect(Unit) {
            shellState.removeState(SHELL_STATE)
            sessionViewModels.endSession()
            // Every link that arrives while signed out is dropped, not only one waiting at sign-out (N4).
            pendingLink.latest.collect { if (it != null) pendingLink.drop() }
        }
    }
    when (session) {
        SessionState.Starting -> Starting()
        is SessionState.SignedOut -> SignInScreen()
        SessionState.Locked -> Surface(Modifier.fillMaxSize()) {
            val activity = LocalActivity.current
            BackHandler { activity?.moveTaskToBack(true) }
            LockedScreen()
        }
        is SessionState.PasswordChangeRequired -> PasswordChangeScreen()
        is SessionState.UnlockOffer -> UnlockOfferScreen()
        is SessionState.SignedIn -> shellState.SaveableStateProvider(SHELL_STATE) {
            CompositionLocalProvider(
                LocalUser provides session.user,
                LocalViewModelStoreOwner provides sessionViewModels.owner,
            ) { SignedIn(session.notice) }
        }
    }
}

private const val SHELL_STATE = "shell"

@Composable
private fun SignedIn(notice: SessionNotice?) {
    if (notice == null) {
        MainShell()
        return
    }
    Column {
        Surface {
            MessageCard(text(TextKeys.ANDROID_UNLOCK_TOKEN_NOT_STORED), MessageKind.WARNING, Modifier.padding(8.dp))
        }
        Box(Modifier.weight(1f)) { MainShell() }
    }
}

@Composable
private fun Starting() {
    Surface(Modifier.fillMaxSize()) {
        Box(contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    }
}
