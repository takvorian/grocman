import type { AccessTokenRequest, AccessTokenResponse, IssuedTokenResponse } from '@/api';
import { dateIn, startOfDay } from '@/shared/format';
import type { Page } from '@/shared/list';

/**
 * Q-SEC-3: where the access tokens of one user come from – an administrator's view of any user (W24.2,
 * `/users/{id}/tokens`) or the user's own (W23.5, `/me/tokens`). The token components know nothing else.
 */
export interface TokenSource {
  list(query: { page: number; size: number; sort: string[] }, signal: AbortSignal,
    headers: Record<string, string>): Promise<Page<AccessTokenResponse>>;
  /** The token itself is only in this answer (API: shown once, only its hash is stored). */
  create(request: AccessTokenRequest): Promise<IssuedTokenResponse>;
  /** Revokes without a version (D14); a token that is gone already answers 404. */
  revoke(id: number): Promise<void>;
}

const MS_PER_DAY = 86_400_000;

/**
 * W24.2: a token chosen to expire on a day stays valid until that day ends in the installation's time zone (Q-NF-5):
 * the instant sent is midnight at the start of the next day.
 */
export function endOfDay(timeZone: string, date: string): string {
  const next = new Date(Date.parse(`${date}T00:00:00Z`) + MS_PER_DAY).toISOString().slice(0, 10);
  return startOfDay(timeZone, next).toISOString();
}

/**
 * The last day on which a token works, in the installation's time zone: the day chosen when it was created (its expiry
 * is the first instant of the next day). A token expiring at another time (created by a script) works on that day too.
 */
export function lastValidDay(timeZone: string, expiresAt: string): string {
  return dateIn(timeZone, new Date(Date.parse(expiresAt) - 1));
}

/** Whether a token's expiry lies in the past (it is listed until revoked, but no longer works). */
export function isExpired(expiresAt: string | undefined, now: Date = new Date()): boolean {
  return expiresAt !== undefined && Date.parse(expiresAt) <= now.getTime();
}

/** Today in the installation's time zone: the earliest expiry date a new token may get. */
export function earliestExpiry(timeZone: string, now: Date = new Date()): string {
  return dateIn(timeZone, now);
}
