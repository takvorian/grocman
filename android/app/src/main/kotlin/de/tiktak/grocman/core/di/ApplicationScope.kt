package de.tiktak.grocman.core.di

import javax.inject.Qualifier

/** The coroutine scope of the whole app process: work that outlives a screen (text refresh, session events). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope
