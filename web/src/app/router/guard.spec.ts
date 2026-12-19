import { describe, expect, it, vi } from 'vitest';
import type { RouteLocationNormalized } from 'vue-router';
import type { Permission } from '@/api';
import { guardNavigation, safeRedirect, type SessionState } from './guard';

function target(name: string, options: { public?: boolean; query?: Record<string, string>; fullPath?: string } = {}) {
  return {
    name, fullPath: options.fullPath ?? `/${name}`, query: options.query ?? {},
    meta: { public: options.public }, matched: [{ meta: {} }],
  } as unknown as RouteLocationNormalized;
}

function session(state: Partial<SessionState> & { held?: Permission[] } = {}): SessionState {
  const held = state.held ?? [];
  return {
    restore: state.restore ?? (() => Promise.resolve()),
    signedIn: state.signedIn ?? true,
    mustChangePassword: state.mustChangePassword ?? false,
    holdsAny: (needed) => needed.length === 0 || needed.some((permission) => held.includes(permission)),
  };
}

describe('route guard (W01, Q-SEC-7)', () => {
  it('W01: signed out, every page leads to the sign-in page keeping the target', async () => {
    expect(await guardNavigation(target('stock', { fullPath: '/stock?x=1' }), session({ signedIn: false })))
      .toEqual({ name: 'login', query: { redirect: '/stock?x=1' } });
    expect(await guardNavigation(target('login', { public: true }), session({ signedIn: false }))).toBe(true);
  });

  it('W01: signed in, the sign-in page forwards to the target or the start page', async () => {
    expect(await guardNavigation(target('login', { public: true, query: { redirect: '/journal' } }), session()))
      .toBe('/journal');
    expect(await guardNavigation(target('login', { public: true }), session())).toEqual({ name: 'home' });
  });

  it('W01.3: a pending password change allows only the password page', async () => {
    const pending = session({ mustChangePassword: true });
    expect(await guardNavigation(target('home', { fullPath: '/' }), pending))
      .toEqual({ name: 'passwordChange', query: { redirect: '/' } });
    expect(await guardNavigation(target('passwordChange'), pending)).toBe(true);
    expect(await guardNavigation(target('passwordChange', { query: { redirect: '/keys' } }), session()))
      .toBe('/keys');
  });

  it('Q-SEC-7: a page without permission shows "no access"; with permission it opens', async () => {
    expect(await guardNavigation(target('stock'), session())).toEqual({ name: 'noAccess', replace: true });
    expect(await guardNavigation(target('stock'), session({ held: ['STOCK_READ'] }))).toBe(true);
    expect(await guardNavigation(target('home'), session())).toBe(true);
  });

  it('a server that cannot be reached leads to the sign-in page', async () => {
    const unreachable = session({ restore: vi.fn(() => Promise.reject(new Error('offline'))) });
    expect(await guardNavigation(target('home', { fullPath: '/' }), unreachable))
      .toEqual({ name: 'login', query: { redirect: '/' } });
    expect(await guardNavigation(target('login', { public: true }), unreachable)).toBe(true);
  });
});

describe('safeRedirect', () => {
  it('accepts only paths inside the application', () => {
    expect(safeRedirect('/stock?x=1')).toBe('/stock?x=1');
    expect(safeRedirect(['/a', '/b'])).toBe('/a');
    for (const outside of ['//evil.example.org', '/\\evil.example.org', 'https://evil.example.org', '', null, undefined]) {
      expect(safeRedirect(outside)).toEqual({ name: 'home' });
    }
  });
});
