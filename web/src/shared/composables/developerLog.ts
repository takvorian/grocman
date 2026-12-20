/**
 * A problem the developer should see while building a page (a list endpoint refusing the list's parameters), logged to
 * the console in development builds only; production builds drop the call.
 */
export function developerLog(message: string, detail: unknown): void {
  if (import.meta.env.DEV) {
    // eslint-disable-next-line no-console -- development builds only, for the developer of a page
    console.error(message, detail);
  }
}
