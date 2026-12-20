package de.tiktak.grocman.core.navigation.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.navigation.Navigation
import de.tiktak.grocman.core.navigation.NavigationEntry
import de.tiktak.grocman.core.shell.ui.LocalUser
import de.tiktak.grocman.core.ui.components.MessageCard
import de.tiktak.grocman.core.ui.components.MessageKind
import de.tiktak.grocman.core.ui.components.ScreenColumn
import de.tiktak.grocman.core.ui.text

/** Test tag of the "no access" screen. */
const val NO_ACCESS_TAG = "navigation.noAccess"

/** Shows [content] only while the signed-in user holds the permission of [entry] (A00.8, Q-SEC-7). */
@Composable
fun PermissionGuard(entry: NavigationEntry, content: @Composable () -> Unit) {
    if (Navigation.isPermitted(entry, LocalUser.current.permissions)) {
        content()
    } else {
        NoAccessScreen()
    }
}

@Composable
private fun NoAccessScreen() {
    ScreenColumn(modifier = Modifier.testTag(NO_ACCESS_TAG)) {
        MessageCard(text(TextKeys.ANDROID_NAV_NO_ACCESS), MessageKind.INFO)
    }
}
