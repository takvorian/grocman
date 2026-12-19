import { describe, expect, it } from 'vitest';
import { needsCsrfToken, readCsrfToken } from './csrf';

describe('CSRF token (Q-SEC-2)', () => {
  it('only state-changing methods need the header', () => {
    expect(['POST', 'PUT', 'PATCH', 'DELETE', 'post'].every(needsCsrfToken)).toBe(true);
    expect(['GET', 'HEAD', 'OPTIONS', 'TRACE'].some(needsCsrfToken)).toBe(false);
  });

  it('reads the token from the XSRF-TOKEN cookie', () => {
    expect(readCsrfToken('GROCMAN_X=1; XSRF-TOKEN=abc%3D%3D; other=2')).toBe('abc==');
    expect(readCsrfToken('XSRF-TOKEN=')).toBeUndefined();
    expect(readCsrfToken('other=2')).toBeUndefined();
    expect(readCsrfToken('')).toBeUndefined();
  });

  it('reads the browser cookie by default', () => {
    document.cookie = 'XSRF-TOKEN=from-browser; path=/';
    expect(readCsrfToken()).toBe('from-browser');
  });
});
