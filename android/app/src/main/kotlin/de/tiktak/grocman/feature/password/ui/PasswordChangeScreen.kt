package de.tiktak.grocman.feature.password.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.ui.components.MessageCard
import de.tiktak.grocman.core.ui.components.MessageKind
import de.tiktak.grocman.core.ui.components.PasswordField
import de.tiktak.grocman.core.ui.components.PrimaryButton
import de.tiktak.grocman.core.ui.components.QuietButton
import de.tiktak.grocman.core.ui.components.ScreenColumn
import de.tiktak.grocman.core.ui.components.ScreenTitle
import de.tiktak.grocman.core.ui.resolve
import de.tiktak.grocman.core.ui.text
import de.tiktak.grocman.feature.password.PasswordChangeViewModel

object PasswordChangeTags {
    const val CURRENT = "password.current"
    const val NEW = "password.new"
    const val REPEAT = "password.repeat"
}

/** The password change that must come first (W01.3). */
@Composable
fun PasswordChangeScreen(viewModel: PasswordChangeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val show = text(TextKeys.ANDROID_LOGIN_PASSWORD_SHOW)
    val hide = text(TextKeys.ANDROID_LOGIN_PASSWORD_HIDE)
    ScreenColumn {
        ScreenTitle(text(TextKeys.ANDROID_PASSWORD_TITLE))
        Text(text(TextKeys.ANDROID_PASSWORD_INTRO), style = MaterialTheme.typography.bodyLarge)
        PasswordField(
            state.current, viewModel::onCurrentChange, text(TextKeys.ANDROID_PASSWORD_CURRENT), show, hide,
            Modifier.testTag(PasswordChangeTags.CURRENT), state.currentError?.resolve(),
        )
        PasswordField(
            state.new, viewModel::onNewChange, text(TextKeys.ANDROID_PASSWORD_NEW), show, hide,
            Modifier.testTag(PasswordChangeTags.NEW), state.newError?.resolve(),
        )
        PasswordField(
            state.repeat, viewModel::onRepeatChange, text(TextKeys.ANDROID_PASSWORD_REPEAT), show, hide,
            Modifier.testTag(PasswordChangeTags.REPEAT), state.repeatError?.resolve(),
        )
        state.error?.let { MessageCard(it.resolve(), MessageKind.ERROR) }
        PrimaryButton(text(TextKeys.ANDROID_PASSWORD_SUBMIT), viewModel::submit, enabled = !state.busy)
        QuietButton(text(TextKeys.ANDROID_PASSWORD_SIGN_OUT), viewModel::signOut, enabled = !state.busy)
    }
}
