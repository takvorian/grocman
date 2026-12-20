package de.tiktak.grocman.core.shell.ui

import android.content.Intent
import androidx.compose.runtime.staticCompositionLocalOf
import de.tiktak.grocman.core.shell.PendingLink

/** The activity's [PendingLink] for the shell (N4). */
val LocalPendingLink = staticCompositionLocalOf { PendingLink<Intent>() }
