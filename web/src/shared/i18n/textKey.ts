declare const TEXT_KEY: unique symbol;

/**
 * Q-I18N-8: a text key that is not written as a literal at the call of `t`: a key in a table (navigation, route
 * titles) or an enum label key. Only {@link textKey} (with a literal) and `enumKey` create one, so every key the web
 * app can ask for is a literal in the source and the key-consistency test sees it.
 */
export type TextKey = string & { readonly [TEXT_KEY]: true };

/** A key literal stored for later: `key: textKey('web.nav.home')`. ESLint and the type reject anything but a literal. */
export function textKey<K extends string>(key: K & (string extends K ? never : unknown)): TextKey {
  return key as string as TextKey;
}
