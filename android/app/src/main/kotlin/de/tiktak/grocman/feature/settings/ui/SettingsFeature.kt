package de.tiktak.grocman.feature.settings.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import de.tiktak.grocman.R
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.navigation.AppFeature
import de.tiktak.grocman.core.navigation.MoreEntry
import de.tiktak.grocman.core.navigation.NavigationEntry
import de.tiktak.grocman.core.security.LockDelay
import de.tiktak.grocman.core.shell.ui.LocalUser
import de.tiktak.grocman.core.storage.ColorSchemeChoice
import de.tiktak.grocman.core.ui.components.ChoiceGroup
import de.tiktak.grocman.core.ui.components.MessageCard
import de.tiktak.grocman.core.ui.components.MessageKind
import de.tiktak.grocman.core.ui.components.PrimaryButton
import de.tiktak.grocman.core.ui.components.ScreenColumn
import de.tiktak.grocman.core.ui.components.ScreenTitle
import de.tiktak.grocman.core.ui.components.TouchTarget
import de.tiktak.grocman.core.ui.formats
import de.tiktak.grocman.core.ui.resolve
import de.tiktak.grocman.core.ui.text
import de.tiktak.grocman.feature.login.ui.LanguageField
import de.tiktak.grocman.feature.settings.SettingsUiState
import de.tiktak.grocman.feature.settings.SettingsViewModel
import kotlinx.serialization.Serializable

@Serializable
data object SettingsRoute

object SettingsTags {
    const val UNLOCK_SWITCH = "settings.unlock"
    const val SIGN_OUT = "settings.signOut"
}

/** The app's settings under "More" (A01.6). */
object SettingsFeature : AppFeature {
    override val entry: NavigationEntry = MoreEntry.SETTINGS
    override val startRoute: Any = SettingsRoute

    override fun register(graph: NavGraphBuilder, navController: NavController) {
        graph.composable<SettingsRoute> { SettingsScreen(onBack = { navController.popBackStack() }) }
    }
}

@Composable
fun SettingsScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ScreenColumn(insets = false) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = text(TextKeys.ANDROID_COMMON_BACK))
            }
            ScreenTitle(text(TextKeys.ANDROID_SETTINGS_TITLE))
        }
        state.message?.let { MessageCard(it.resolve(), MessageKind.ERROR) }
        AccountSection(state, viewModel::signOut)
        HorizontalDivider()
        LanguageField(state.languages, viewModel::chooseLanguage)
        SectionTitle(text(TextKeys.ANDROID_SETTINGS_COLOR_SCHEME))
        ChoiceGroup(ColorSchemeChoice.entries, state.settings.colorScheme, { colorSchemeLabel(it) }, viewModel::chooseColorScheme)
        HorizontalDivider()
        UnlockSection(state, viewModel::setUnlockEnabled, viewModel::chooseLockDelay)
    }
}

@Composable
private fun AccountSection(state: SettingsUiState, onSignOut: () -> Unit) {
    val user = LocalUser.current
    var confirm by rememberSaveable { mutableStateOf(false) }
    SectionTitle(text(TextKeys.ANDROID_SETTINGS_SERVER))
    Text(state.settings.serverAddress?.value.orEmpty(), style = MaterialTheme.typography.bodyLarge)
    Text(text(TextKeys.ANDROID_SETTINGS_SERVER_CHANGE_HINT), style = MaterialTheme.typography.bodyMedium)
    SectionTitle(text(TextKeys.ANDROID_SETTINGS_USER))
    Text(text(TextKeys.ANDROID_SETTINGS_USER_VALUE, user.displayName, user.username), style = MaterialTheme.typography.bodyLarge)
    PrimaryButton(
        text(TextKeys.ANDROID_SETTINGS_SIGN_OUT),
        onClick = { confirm = true },
        enabled = !state.busy,
        modifier = Modifier.testTag(SettingsTags.SIGN_OUT),
    )
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(text(TextKeys.ANDROID_SETTINGS_SIGN_OUT_CONFIRM_TITLE)) },
            text = { Text(text(TextKeys.ANDROID_SETTINGS_SIGN_OUT_CONFIRM_TEXT)) },
            confirmButton = {
                TextButton(onClick = { confirm = false; onSignOut() }) { Text(text(TextKeys.ANDROID_SETTINGS_SIGN_OUT)) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text(text(TextKeys.ANDROID_SETTINGS_SIGN_OUT_CANCEL)) }
            },
        )
    }
}

@Composable
private fun UnlockSection(state: SettingsUiState, onUnlock: (Boolean) -> Unit, onDelay: (LockDelay) -> Unit) {
    val enabled = state.settings.unlockEnabled
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = TouchTarget)
            .testTag(SettingsTags.UNLOCK_SWITCH)
            .toggleable(value = enabled, enabled = state.unlockAvailable && !state.busy, role = Role.Switch, onValueChange = onUnlock),
    ) {
        Text(text(TextKeys.ANDROID_SETTINGS_BIOMETRIC), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Switch(checked = enabled, onCheckedChange = null, enabled = state.unlockAvailable && !state.busy)
    }
    if (!state.unlockAvailable) {
        Text(text(TextKeys.ANDROID_SETTINGS_BIOMETRIC_UNAVAILABLE), style = MaterialTheme.typography.bodyMedium)
    }
    if (enabled) {
        SectionTitle(text(TextKeys.ANDROID_SETTINGS_LOCK_AFTER))
        ChoiceGroup(LockDelay.entries, state.settings.lockDelay, { lockDelayLabel(it) }, onDelay)
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun colorSchemeLabel(choice: ColorSchemeChoice): String = text(
    when (choice) {
        ColorSchemeChoice.SYSTEM -> TextKeys.ANDROID_SETTINGS_COLOR_SCHEME_SYSTEM
        ColorSchemeChoice.LIGHT -> TextKeys.ANDROID_SETTINGS_COLOR_SCHEME_LIGHT
        ColorSchemeChoice.DARK -> TextKeys.ANDROID_SETTINGS_COLOR_SCHEME_DARK
    },
)

@Composable
private fun lockDelayLabel(delay: LockDelay): String = if (delay == LockDelay.IMMEDIATELY) {
    text(TextKeys.ANDROID_SETTINGS_LOCK_AFTER_IMMEDIATELY)
} else {
    text(TextKeys.ANDROID_SETTINGS_LOCK_AFTER_MINUTES, formats().number(delay.minutes))
}

@Module
@InstallIn(SingletonComponent::class)
object SettingsFeatureModule {
    @Provides
    @IntoSet
    fun settingsFeature(): AppFeature = SettingsFeature
}
