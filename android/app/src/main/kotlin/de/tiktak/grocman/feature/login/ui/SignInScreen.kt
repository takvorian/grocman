package de.tiktak.grocman.feature.login.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.tiktak.grocman.core.i18n.Language
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.ui.LocalTexts
import de.tiktak.grocman.core.ui.components.ChoiceDialogField
import de.tiktak.grocman.core.ui.components.LabeledTextField
import de.tiktak.grocman.core.ui.components.MessageCard
import de.tiktak.grocman.core.ui.components.MessageKind
import de.tiktak.grocman.core.ui.components.PasswordField
import de.tiktak.grocman.core.ui.components.PrimaryButton
import de.tiktak.grocman.core.ui.components.ScreenColumn
import de.tiktak.grocman.core.ui.components.ScreenTitle
import de.tiktak.grocman.core.ui.resolve
import de.tiktak.grocman.core.ui.text
import de.tiktak.grocman.feature.login.SignInUiState
import de.tiktak.grocman.feature.login.SignInViewModel

/** Test tags of the sign-in screen. */
object SignInTags {
    const val ADDRESS = "signIn.address"
    const val USERNAME = "signIn.username"
    const val PASSWORD = "signIn.password"
    const val SUBMIT = "signIn.submit"
}

/** First start and every sign-in with the password (A01.1). */
@Composable
fun SignInScreen(viewModel: SignInViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ScreenColumn {
        ScreenTitle(text(TextKeys.ANDROID_LOGIN_APP_NAME))
        Text(text(TextKeys.ANDROID_LOGIN_INTRO), style = MaterialTheme.typography.bodyLarge)
        state.notice?.let { MessageCard(it.resolve(), MessageKind.INFO) }
        SignInFields(state, viewModel)
        if (state.showInsecureNote) {
            MessageCard(text(TextKeys.ANDROID_LOGIN_INSECURE_NOTE), MessageKind.WARNING)
        }
        LanguageField(state.languages, viewModel::onLanguageChange)
        state.error?.let { MessageCard(it.resolve(), MessageKind.ERROR) }
        PrimaryButton(
            label = text(TextKeys.ANDROID_LOGIN_SUBMIT),
            onClick = viewModel::submit,
            enabled = !state.busy,
            modifier = Modifier.testTag(SignInTags.SUBMIT),
        )
        // D5: "Scan the QR code from the web profile" comes here with the scanner (M4); nothing is shown before.
    }
}

@Composable
private fun SignInFields(state: SignInUiState, viewModel: SignInViewModel) {
    LabeledTextField(
        value = state.address,
        onValueChange = viewModel::onAddressChange,
        label = text(TextKeys.ANDROID_LOGIN_SERVER_ADDRESS),
        hint = text(TextKeys.ANDROID_LOGIN_SERVER_ADDRESS_HINT),
        error = state.addressError?.resolve(),
        keyboardType = KeyboardType.Uri,
        modifier = Modifier.testTag(SignInTags.ADDRESS),
    )
    LabeledTextField(
        value = state.username,
        onValueChange = viewModel::onUsernameChange,
        label = text(TextKeys.ANDROID_LOGIN_USERNAME),
        error = state.usernameError?.resolve(),
        modifier = Modifier.testTag(SignInTags.USERNAME),
    )
    PasswordField(
        value = state.password,
        onValueChange = viewModel::onPasswordChange,
        label = text(TextKeys.ANDROID_LOGIN_PASSWORD),
        showLabel = text(TextKeys.ANDROID_LOGIN_PASSWORD_SHOW),
        hideLabel = text(TextKeys.ANDROID_LOGIN_PASSWORD_HIDE),
        error = state.passwordError?.resolve(),
        modifier = Modifier.testTag(SignInTags.PASSWORD),
    )
}

/** The language picker of the sign-in and the settings (A00.5). */
@Composable
fun LanguageField(languages: List<Language>, onSelect: (String) -> Unit) {
    val current = LocalTexts.current.language
    ChoiceDialogField(
        title = text(TextKeys.ANDROID_LOGIN_LANGUAGE),
        options = languages.map(Language::code),
        selected = current,
        label = { code -> languages.firstOrNull { it.code == code }?.name ?: code },
        dismissLabel = text(TextKeys.ANDROID_LOGIN_CANCEL),
        onSelect = onSelect,
    )
}
