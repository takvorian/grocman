package de.tiktak.grocman.core.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Test

/** A01.2 / A01.6: the view models of a session end with it. */
class SessionViewModelsTest {

    class Probe : ViewModel() {
        var cleared = 0

        override fun onCleared() {
            cleared++
        }
    }

    private fun SessionViewModels.probe() = ViewModelProvider.create(owner.viewModelStore, ViewModelProvider.NewInstanceFactory())[Probe::class]

    @Test
    fun `A01_2 ending the session clears its view models and the next session gets new ones`() {
        val sessions = SessionViewModels()
        val first = sessions.probe()
        assertEquals(first, sessions.probe())

        sessions.endSession()

        assertEquals(1, first.cleared)
        assertNotSame(first, sessions.probe())
    }
}
