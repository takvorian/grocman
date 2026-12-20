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
import de.tiktak.grocman.core.shell.ui.LocalPendingLink
import de.tiktak.grocman.core.shell.PendingLink
import javax.inject.Inject

/**
 * The single activity (A00.1). A `FragmentActivity`, because the system unlock dialog (BiometricPrompt) attaches to
 * one. Language and colour scheme change inside Compose; the activity is never restarted for them (A00.5).
 */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var currentActivity: CurrentActivity

    /** Links that arrive while the app runs (`singleTop`); the shell opens them like a link at start (H9, N4). */
    private val pendingLink = PendingLink<Intent>()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        currentActivity.attach(this)
        // N4: a link the app was started with goes the same way as one that arrives later, once: a recreated activity
        // (saved state) never offers it again, and the navigation controller never reads the activity's intent.
        if (savedInstanceState == null && intent?.data != null) {
            pendingLink.offer(intent)
        }
        setContent { CompositionLocalProvider(LocalPendingLink provides pendingLink) { GrocmanApp() } }
    }

    public override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Not stored with setIntent: nothing reads the activity's intent for links (see onCreate).
        pendingLink.offer(intent)
    }

    override fun onDestroy() {
        currentActivity.detach(this)
        super.onDestroy()
    }
}
