/** The name of a currency in the language (`EUR` → `Euro`); the code itself when the browser does not know it. */
export function currencyName(locale: string, code: string): string {
  try {
    return new Intl.DisplayNames(locale, { type: 'currency', fallback: 'code' }).of(code) ?? code;
  } catch {
    return code; // not a well-formed code (typed by the user); the server will say so
  }
}
