package de.tiktak.grocman.core.device

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import javax.inject.Inject
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Whether the app as a whole is visible. */
enum class Visibility { FOREGROUND, BACKGROUND }

/** Visibility changes of the whole app (not of one activity): the re-lock depends on them (A00.11). */
fun interface AppVisibility {
    fun changes(): Flow<Visibility>
}

/** The process lifecycle: started = some activity visible, stopped = app in the background. */
@DeviceAdapter
class ProcessLifecycleVisibility @Inject constructor() : AppVisibility {
    override fun changes(): Flow<Visibility> = callbackFlow {
        val observer = object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                trySend(Visibility.FOREGROUND)
            }

            override fun onStop(owner: LifecycleOwner) {
                trySend(Visibility.BACKGROUND)
            }
        }
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        lifecycle.addObserver(observer)
        awaitClose { lifecycle.removeObserver(observer) }
    }
}
