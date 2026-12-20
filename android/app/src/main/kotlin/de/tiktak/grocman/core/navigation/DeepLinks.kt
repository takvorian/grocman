package de.tiktak.grocman.core.navigation

/**
 * The project's URI scheme `grocman:` (FM-QR-1): product labels `grocman:p:<number>`, pairing with the web profile
 * `grocman:pair?code=…&server=…` (D5). No link is registered yet. A feature declares its link with its screen
 * (`composable<Route>(deepLinks = listOf(navDeepLink { uriPattern = DeepLinks.SCHEME + ":p:{number}" }))`), and the
 * first such feature adds the intent filter for the scheme to the manifest.
 */
object DeepLinks {
    const val SCHEME = "grocman"
}
