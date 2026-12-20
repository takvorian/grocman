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
