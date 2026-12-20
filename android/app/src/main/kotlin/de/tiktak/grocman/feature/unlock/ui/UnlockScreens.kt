package de.tiktak.grocman.feature.unlock.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.tiktak.grocman.R
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.ui.components.MessageCard
import de.tiktak.grocman.core.ui.components.MessageKind
import de.tiktak.grocman.core.ui.components.PrimaryButton
import de.tiktak.grocman.core.ui.components.QuietButton
import de.tiktak.grocman.core.ui.components.ScreenColumn
import de.tiktak.grocman.core.ui.components.ScreenTitle
import de.tiktak.grocman.core.ui.resolve
import de.tiktak.grocman.core.ui.text
import de.tiktak.grocman.feature.unlock.UnlockViewModel

private val SymbolSize = 64.dp

/** Shown while the token is locked (A00.11); opens the system dialog right away. */
@Composable
fun LockedScreen(viewModel: UnlockViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.unlock() }
    ScreenColumn {
        Icon(painterResource(R.drawable.ic_lock), contentDescription = null, modifier = Modifier.size(SymbolSize))
        ScreenTitle(text(TextKeys.ANDROID_UNLOCK_TITLE))
        state.message?.let { MessageCard(it.resolve(), MessageKind.INFO) }
        PrimaryButton(text(TextKeys.ANDROID_UNLOCK_BUTTON), viewModel::unlock, enabled = !state.busy)
        QuietButton(text(TextKeys.ANDROID_UNLOCK_SIGN_IN_INSTEAD), viewModel::signInWithPassword, enabled = !state.busy)
    }
}

/** The offer after the first sign-in (A01.1, A00.11). */
@Composable
fun UnlockOfferScreen(viewModel: UnlockViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ScreenColumn {
        Icon(painterResource(R.drawable.ic_fingerprint), contentDescription = null, modifier = Modifier.size(SymbolSize))
        ScreenTitle(text(TextKeys.ANDROID_UNLOCK_OFFER_TITLE))
        Text(text(TextKeys.ANDROID_UNLOCK_OFFER_TEXT), style = MaterialTheme.typography.bodyLarge)
        state.message?.let { MessageCard(it.resolve(), MessageKind.ERROR) }
        PrimaryButton(text(TextKeys.ANDROID_UNLOCK_OFFER_ACCEPT), viewModel::acceptOffer, enabled = !state.busy)
        QuietButton(text(TextKeys.ANDROID_UNLOCK_OFFER_DECLINE), viewModel::declineOffer, enabled = !state.busy)
    }
}
