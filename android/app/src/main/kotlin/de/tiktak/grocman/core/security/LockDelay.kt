package de.tiktak.grocman.core.security

/** How long the app may stay in the background before it must be unlocked again (A00.11; default 5 minutes). */
enum class LockDelay(val minutes: Long) {
    IMMEDIATELY(0),
    ONE_MINUTE(1),
    FIVE_MINUTES(5),
    FIFTEEN_MINUTES(15),
    ;

    val millis: Long get() = minutes * MILLIS_PER_MINUTE

    companion object {
        val DEFAULT = FIVE_MINUTES
        private const val MILLIS_PER_MINUTE = 60_000L
    }
}
