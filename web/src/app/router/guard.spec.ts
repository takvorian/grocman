import { describe, expect, it, vi } from 'vitest';
import type { RouteLocationNormalized } from 'vue-router';
import { guardNavigation, type SessionState, type StartupState } from './guard';
import { safeRedirect } from './names';

function target(name: string, options: { public?: boolean; query?: Record<string, string>; fullPath?: string } = {}) {
  return {
    name, fullPath: options.fullPath ?? `/${name}`, query: options.query ?? {},
    meta: { public: options.public }, matched: [{ meta: {} }],
  } as unknown as RouteLocationNormalized;
}

function session(state: Partial<SessionState> = {}): SessionState {
  return {
    restore: state.restore ?? (() => Promise.resolve()),
    signedIn: state.signedIn ?? true,
    mustChangePassword: state.mustChangePassword ?? false,
  };
}

function startup(): StartupState & { fail: ReturnType<typeof vi.fn<(target: string) => void>> } {
  return { fail: vi.fn<(target: string) => void>() };
}

describe('route guard (W01, Q-SEC-7)', () => {
  it('W01: signed out, every page leads to the sign-in page keeping the target', async () => {
    expect(await guardNavigation(target('stock', { fullPath: '/stock?x=1' }), session({ signedIn: false }), startup()))
      .toEqual({ name: 'login', query: { redirect: '/stock?x=1' } });
    expect(await guardNavigation(target('login', { public: true }), session({ signedIn: false }), startup()))
      .toBe(true);
  });

  it('W01: signed in, the sign-in page forwards to the target or the start page', async () => {
    expect(await guardNavigation(target('login', { public: true, query: { redirect: '/journal' } }), session(),
      startup())).toBe('/journal');
    expect(await guardNavigation(target('login', { public: true }), session(), startup())).toEqual({ name: 'home' });
  });

  it('W01.3: a pending password change allows only the password page', async () => {
    const pending = session({ mustChangePassword: true });
    expect(await guardNavigation(target('home', { fullPath: '/' }), pending, startup()))
      .toEqual({ name: 'passwordChange', query: { redirect: '/' } });
    expect(await guardNavigation(target('passwordChange'), pending, startup())).toBe(true);
    expect(await guardNavigation(target('passwordChange', { query: { redirect: '/keys' } }), session(), startup()))
      .toBe('/keys');
  });

  it('H9: a page without permission opens under its URL; the shell shows "no access" there', async () => {
    expect(await guardNavigation(target('stock'), session(), startup())).toBe(true);
  });

  it('F1: a server that cannot be reached is a startup failure keeping the target, never the sign-in page', async () => {
    const unreachable = session({ restore: vi.fn(() => Promise.reject(new Error('offline'))) });
    for (const page of [target('home', { fullPath: '/stock?x=1' }), target('login', { public: true })]) {
      const state = startup();
      expect(await guardNavigation(page, unreachable, state)).toBe(false);
      expect(state.fail).toHaveBeenCalledWith(page.fullPath);
    }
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
