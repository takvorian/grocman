/**
 * A01.1, W23.5: the content of the QR code with which the app signs in: `grocman:pair?code=<code>&server=<base URL>`,
 * the base URL of the server as the browser sees it, percent-encoded (contract of `POST /auth/pairing`).
 */
export function pairingContent(code: string, server: string): string {
  return `grocman:pair?code=${encodeURIComponent(code)}&server=${encodeURIComponent(server)}`;
}

/** The address the browser reached the application at, without a trailing slash (`https://grocman.example.org`). */
export function serverBaseUrl(origin: string = window.location.origin, basePath: string = import.meta.env.BASE_URL):
  string {
  return new URL(basePath, origin).href.replace(/\/$/, '');
}

/** A01.1, CLAUDE.md: a pairing code is valid five minutes. */
export const PAIRING_VALIDITY_MS = 5 * 60 * 1000;
/** How much longer than the validity the server's expiry may seem by this clock (the answer's own way and rounding). */
const CLOCK_TOLERANCE_MS = 5 * 1000;

/**
 * When the code runs out by this browser's clock. The server's `expiresAt` is used as long as it lies plausibly ahead
 * of the moment the answer arrived (within the validity and a small tolerance); a clock that is off (the expiry
 * already past, or further ahead than possible) counts the documented five minutes from receipt instead.
 */
export function pairingDeadline(expiresAt: string, receivedAt: number): number {
  const remaining = Date.parse(expiresAt) - receivedAt;
  const plausible = remaining > 0 && remaining <= PAIRING_VALIDITY_MS + CLOCK_TOLERANCE_MS;
  return receivedAt + (plausible ? remaining : PAIRING_VALIDITY_MS);
}
