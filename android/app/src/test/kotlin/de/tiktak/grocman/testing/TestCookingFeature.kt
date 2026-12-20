package de.tiktak.grocman.testing

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import de.tiktak.grocman.core.ui.ConsumeEvents
import de.tiktak.grocman.core.event.EventQueue
import de.tiktak.grocman.core.navigation.results
import de.tiktak.grocman.core.navigation.ResultKey
import de.tiktak.grocman.core.navigation.NavigationOptions
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.launch
import kotlinx.coroutines.awaitCancellation
import java.util.concurrent.atomic.AtomicInteger
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.ViewModel
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.navigation.navDeepLink
import androidx.navigation.toRoute
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import de.tiktak.grocman.core.navigation.AppFeature
import de.tiktak.grocman.core.navigation.FeatureGraph
import de.tiktak.grocman.core.navigation.DeepLinks
import de.tiktak.grocman.core.navigation.NavigationEntry
import de.tiktak.grocman.core.navigation.TopLevelDestination
import de.tiktak.grocman.R
import de.tiktak.grocman.core.shell.ui.KeepUnlockedWhileShown
import de.tiktak.grocman.core.shell.ui.TopBar
import de.tiktak.grocman.core.shell.TopBarAction
import de.tiktak.grocman.core.ui.text
import kotlinx.serialization.Serializable

@Serializable
data class TestCookingRoute(val number: Long = 0)

/** A nested screen with unsaved input, to show that locking keeps it (H1). */
@Serializable
data object TestCookingNoteRoute

/** A screen that asks another one for a value (later: booking dialog → scanner). */
@Serializable
data object TestPickerRoute

/** The screen that hands a value back to [TestPickerRoute]. */
@Serializable
data object TestPickRoute

/**
 * A test-only feature that shows how a later package plugs into the shell (A00.2, A00.8): it fills the Cooking entry
 * of the table, declares a deep link of the project's scheme and keeps the app unlocked while shown (A00.11).
 */
object TestCookingFeature : AppFeature {
    const val SCREEN_TAG = "test.cooking"
    const val OPEN_NOTE_TAG = "test.cooking.openNote"
    const val NOTE_TAG = "test.cooking.note"
    const val MODEL_TAG = "test.cooking.model"
    const val OPEN_PICKER_TAG = "test.cooking.openPicker"
    const val PICKED_TAG = "test.picker.picked"
    const val OPEN_PICK_TAG = "test.picker.openPick"
    const val CHOOSE_TAG = "test.pick.choose"
    const val REPLACE_TAG = "test.pick.replace"
    const val CHOSEN_VALUE = "4006381333931"
    val PICKED = ResultKey<String>("test.picked")

    /** The label of the action the test feature puts into the shell's top bar (H8: a scanner icon, A00.4). */
    const val ACTION_LABEL = "Scan"

    var actionClicks = 0

    override val entry: NavigationEntry = TopLevelDestination.COOKING
    override val startRoute: Any = TestCookingRoute()

    override fun register(graph: FeatureGraph) {
        graph.screen<TestCookingRoute>(
            deepLinks = listOf(navDeepLink { uriPattern = DeepLinks.SCHEME + ":p:{number}" }),
        ) { entry ->
            KeepUnlockedWhileShown()
            TopBar(text(TopLevelDestination.COOKING.label), actions = listOf(TopBarAction(ACTION_LABEL, R.drawable.ic_skillet) { actionClicks++ }))
            val number = entry.toRoute<TestCookingRoute>().number
            Column {
                Text(text(TopLevelDestination.COOKING.label) + " " + number, Modifier.testTag(SCREEN_TAG))
                Button(onClick = { graph.navigator.navigate(TestCookingNoteRoute) }, Modifier.testTag(OPEN_NOTE_TAG)) {
                    Text(number.toString())
                }
                Button(onClick = { graph.navigator.navigate(TestPickerRoute, NavigationOptions(singleTop = true)) }, Modifier.testTag(OPEN_PICKER_TAG)) {
                    Text(number.toString())
                }
            }
        }
        graph.screen<TestPickerRoute> { entry ->
            val picked by entry.results().latest(PICKED).collectAsState()
            Column {
                Text(picked.orEmpty(), Modifier.testTag(PICKED_TAG))
                Button(onClick = { graph.navigator.navigate(TestPickRoute) }, Modifier.testTag(OPEN_PICK_TAG)) { Text(PICKED.name) }
            }
        }
        graph.screen<TestPickRoute> {
            Column {
                Button(onClick = { graph.navigator.backWithResult(PICKED, CHOSEN_VALUE) }, Modifier.testTag(CHOOSE_TAG)) { Text(PICKED.name) }
                Button(onClick = { graph.navigator.replace(TestCookingRoute(number = 9)) }, Modifier.testTag(REPLACE_TAG)) { Text(PICKED.name) }
            }
        }
        graph.screen<TestCookingNoteRoute> {
            var note by rememberSaveable { mutableStateOf("") }
            val model: TestCookingViewModel = viewModel()
            ConsumeEvents(model.events) { TestCookingViewModel.handledEvents.incrementAndGet() }
            Column {
                TextField(note, { note = it }, Modifier.testTag(NOTE_TAG))
                Text(model.instance.toString(), Modifier.testTag(MODEL_TAG))
            }
        }
    }
}

/** Registers the test feature for every Hilt test, exactly as a real feature registers itself. */
@Module
@InstallIn(SingletonComponent::class)
object TestCookingFeatureModule {
    @Provides
    @IntoSet
    fun cooking(): AppFeature = TestCookingFeature
}

/** A view model of the test feature with a running job (A01.2: it must end with the session). */
class TestCookingViewModel : ViewModel() {
    val instance = created.incrementAndGet()

    /** A00.11: a one-shot event sent once, when the screen is opened. */
    val events = EventQueue<String>().apply { send(OPENED) }

    init {
        viewModelScope.launch {
            try {
                awaitCancellation()
            } finally {
                cancelledJobs.incrementAndGet()
            }
        }
    }

    override fun onCleared() {
        cleared.incrementAndGet()
    }

    companion object {
        const val OPENED = "opened"
        val created = AtomicInteger()
        val handledEvents = AtomicInteger()
        val cleared = AtomicInteger()
        val cancelledJobs = AtomicInteger()
    }
}
