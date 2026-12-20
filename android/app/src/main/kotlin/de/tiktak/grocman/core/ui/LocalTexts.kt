package de.tiktak.grocman.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import de.tiktak.grocman.core.i18n.Formats
import de.tiktak.grocman.core.i18n.TextKey
import de.tiktak.grocman.core.i18n.Texts

/** The texts of the chosen language; replaced as a whole when the language changes (A00.5). */
val LocalTexts = compositionLocalOf<Texts> { error("No texts provided: wrap the content in ProvideTexts") }

/** The text of [key] with its placeholders replaced: the only way composables show text (Q-I18N-8). */
@Composable
@ReadOnlyComposable
fun text(key: TextKey, vararg arguments: String): String = LocalTexts.current.get(key, *arguments)

/** The formatter of the chosen language (Q-I18N-6). */
@Composable
@ReadOnlyComposable
fun formats(): Formats = LocalTexts.current.formats
