package de.tiktak.grocman.core.shell.ui

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import de.tiktak.grocman.core.navigation.AppFeature
import de.tiktak.grocman.core.security.AppLock
import de.tiktak.grocman.core.session.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** The signed-in user, for screens that show name or decide by permission (A00.8). */
val LocalUser = compositionLocalOf<UserProfile> { error("No user: only screens of a signed-in session have one") }

/** Intents delivered to the running activity (`onNewIntent`): deep links the shell opens (H9). */
val LocalNewIntents = staticCompositionLocalOf<Flow<Intent>> { emptyFlow() }

/** The registered features (A00.2). */
val LocalFeatures = staticCompositionLocalOf<Set<AppFeature>> { emptySet() }

/** Claims "do not re-lock" (A00.11); provided by the shell. */
val LocalKeepUnlocked = staticCompositionLocalOf<() -> AppLock.KeepUnlocked> { error("No app lock provided") }

/**
 * Keeps the app unlocked while the calling screen is in the composition (A00.11): cooking and shopping list call it
 * so that the kitchen or the market does not need a new unlock after the background time.
 */
@Composable
fun KeepUnlockedWhileShown() {
    val claim = LocalKeepUnlocked.current
    DisposableEffect(claim) {
        val keepUnlocked = claim()
        onDispose { keepUnlocked.release() }
    }
}
