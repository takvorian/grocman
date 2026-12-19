package de.tiktak.grocman

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import dagger.hilt.android.AndroidEntryPoint
import de.tiktak.grocman.core.security.CurrentActivity
import de.tiktak.grocman.core.shell.ui.GrocmanApp
import javax.inject.Inject

/**
 * The single activity (A00.1). A `FragmentActivity`, because the system unlock dialog (BiometricPrompt) attaches to
 * one. Language and colour scheme change inside Compose; the activity is never restarted for them (A00.5).
 */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var currentActivity: CurrentActivity

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        currentActivity.attach(this)
        setContent { GrocmanApp() }
    }

    override fun onDestroy() {
        currentActivity.detach(this)
        super.onDestroy()
    }
}
