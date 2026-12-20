package de.tiktak.grocman.core.security

import androidx.fragment.app.FragmentActivity
import java.lang.ref.WeakReference
import javax.inject.Inject
import javax.inject.Singleton

/** The activity the system unlock dialog attaches to; set by the single activity (A00.1). */
@Singleton
class CurrentActivity @Inject constructor() {
    private var reference: WeakReference<FragmentActivity>? = null

    val activity: FragmentActivity? get() = reference?.get()

    fun attach(activity: FragmentActivity) {
        reference = WeakReference(activity)
    }

    fun detach(activity: FragmentActivity) {
        if (reference?.get() === activity) {
            reference = null
        }
    }
}
