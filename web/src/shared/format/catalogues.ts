/**
 * Q-NF-5: the time zones and currencies the browser knows, as suggestions for the settings of the installation. The
 * server decides what it accepts (region time zones and `UTC`, ISO 4217 codes with decimals); it accepts more than
 * these lists hold (time-zone aliases such as `Europe/Kiev`, historic currencies such as `DEM`), so a field offering
 * them must also take a typed value.
 */
const UTC = 'UTC';

/** The IANA time zones of the browser plus `UTC`, sorted. */
export function knownTimeZones(): string[] {
  return [...new Set([UTC, ...Intl.supportedValuesOf('timeZone')])].sort();
}

/** The ISO 4217 codes of the browser, sorted. */
export function knownCurrencies(): string[] {
  return [...Intl.supportedValuesOf('currency')].sort();
}

/** The name of a currency in the language (`EUR` → `Euro`); the code itself when the browser does not know it. */
export function currencyName(locale: string, code: string): string {
  try {
    return new Intl.DisplayNames(locale, { type: 'currency', fallback: 'code' }).of(code) ?? code;
  } catch {
    return code; // not a well-formed code (typed by the user); the server will say so
  }
}
