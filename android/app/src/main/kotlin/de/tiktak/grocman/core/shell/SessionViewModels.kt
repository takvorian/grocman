package de.tiktak.grocman.core.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner

/**
 * The view models of one session (A01.2, A01.6): the shell's navigation keeps the view models of its screens in
 * [owner]'s store. It lives as long as the activity's view models (it survives recreation) and a lock, and is
 * cleared when the session ends, so no screen state, job or call of the previous user outlives it; the next session
 * starts with a new, empty store.
 */
class SessionViewModels : ViewModel() {

    var owner: ViewModelStoreOwner by mutableStateOf(SessionOwner())
        private set

    /** Clears every view model of the ending session (their scopes are cancelled) and starts a new store. */
    fun endSession() {
        val ended = owner
        owner = SessionOwner()
        ended.viewModelStore.clear()
    }

    override fun onCleared() = owner.viewModelStore.clear()

    private class SessionOwner : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()
    }
}
