/** Names of the CSRF cookie and header of web sessions (backend SessionCookies, Q-SEC-2). */
export const CSRF_COOKIE = 'XSRF-TOKEN';
export const CSRF_HEADER = 'X-XSRF-TOKEN';

/** Requests that change state and therefore need the CSRF header. */
const SAFE_METHODS = new Set(['GET', 'HEAD', 'OPTIONS', 'TRACE']);

export function needsCsrfToken(method: string): boolean {
  return !SAFE_METHODS.has(method.toUpperCase());
}

/**
 * The current CSRF token: always read from the cookie right before a request, because the server renews it at sign-in
 * and sign-out (and another tab may have done so).
 */
export function readCsrfToken(cookies: string = document.cookie): string | undefined {
  const prefix = `${CSRF_COOKIE}=`;
  const cookie = cookies.split(';').map((part) => part.trim()).find((part) => part.startsWith(prefix));
  if (cookie === undefined) {
    return undefined;
  }
  const value = decodeURIComponent(cookie.substring(prefix.length));
  return value === '' ? undefined : value;
}
