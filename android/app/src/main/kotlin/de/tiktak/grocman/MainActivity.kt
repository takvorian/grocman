package de.tiktak.grocman

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.fragment.app.FragmentActivity
import dagger.hilt.android.AndroidEntryPoint
import de.tiktak.grocman.core.security.CurrentActivity
import de.tiktak.grocman.core.shell.ui.GrocmanApp
import de.tiktak.grocman.core.shell.ui.LocalNewIntents
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * The single activity (A00.1). A `FragmentActivity`, because the system unlock dialog (BiometricPrompt) attaches to
 * one. Language and colour scheme change inside Compose; the activity is never restarted for them (A00.5).
 */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var currentActivity: CurrentActivity

    /** Links that arrive while the app runs (`singleTop`); the shell opens them like a link at start (H9). */
    private val newIntents = MutableSharedFlow<Intent>(extraBufferCapacity = PENDING_LINKS)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        currentActivity.attach(this)
        setContent { CompositionLocalProvider(LocalNewIntents provides newIntents) { GrocmanApp() } }
    }

    public override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Not stored with setIntent: the launch intent stays, so recreating the activity never reopens the link.
        newIntents.tryEmit(intent)
    }

    override fun onDestroy() {
        currentActivity.detach(this)
        super.onDestroy()
    }

    private companion object {
        const val PENDING_LINKS = 4
    }
}
