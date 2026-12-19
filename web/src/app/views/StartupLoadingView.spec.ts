import { cleanup, screen } from '@testing-library/vue';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { renderApp } from '@/test/app';
import { problemResponse } from '@/test/fakeServer';
import { LOADING_INDICATOR_DELAY_MS } from './startupLoading';

/** A /me that answers 401 only when released: the start stays undecided until then. */
function slowSignedOut(): { release: () => void; handler: () => Promise<Response> } {
  let release: () => void = () => undefined;
  const gate = new Promise<void>((resolve) => { release = resolve; });
  return { release: () => release(), handler: async () => {
    await gate;
    return problemResponse(401, 'UNAUTHENTICATED', 'Sign in.');
  } };
}

/** Lets the fake clock run until the rendering (navigation, then settling with timers) has finished. */
async function finish(rendering: Promise<unknown>): Promise<void> {
  let done = false;
  void rendering.then(() => { done = true; });
  for (let step = 0; step < 100 && !done; step += 1) {
    await vi.advanceTimersByTimeAsync(10);
  }
  await rendering;
}

describe('loading state at start (N6)', () => {
  // The lazy pages are loaded once with real timers: module loading waits on timers that the fake clock would hold.
  beforeAll(async () => {
    await renderApp('/');
    cleanup();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('N6: a slow start shows the progress indicator after the delay, until the start is decided', async () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
    const me = slowSignedOut();
    const rendering = renderApp('/', { before: (server) => server.on('GET', '/api/v1/me', me.handler) });

    await vi.advanceTimersByTimeAsync(LOADING_INDICATOR_DELAY_MS - 1);
    expect(document.querySelector('[aria-busy="true"]')).not.toBeNull(); // the page is not empty
    expect(screen.queryByRole('status', { name: 'Loading' })).toBeNull();
    await vi.advanceTimersByTimeAsync(1);
    expect(screen.getByRole('status', { name: 'Loading' })).toBeInTheDocument();

    me.release();
    await finish(rendering);
    expect(screen.queryByRole('status', { name: 'Loading' })).toBeNull();
    expect(document.querySelector('[aria-busy="true"]')).toBeNull();
    expect(screen.getByRole('button', { name: 'Sign in' })).toBeInTheDocument();
  });

  it('N6: a fast start never renders the indicator', async () => {
    const seen: string[] = [];
    const observer = new MutationObserver(() => {
      if (document.querySelector('[role="status"][aria-label="Loading"]') !== null) {
        seen.push('indicator');
      }
    });
    observer.observe(document.body, { childList: true, subtree: true });
    await renderApp('/');
    await new Promise((resolve) => setTimeout(resolve, LOADING_INDICATOR_DELAY_MS + 50));
    observer.disconnect();
    expect(seen).toEqual([]);
    expect(screen.getByRole('button', { name: 'Sign in' })).toBeInTheDocument();
  });

  it('N6, N5: in a German browser the indicator has the German built-in name and the page language is de', async () => {
    vi.spyOn(window.navigator, 'languages', 'get').mockReturnValue(['de-DE']);
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
    const me = slowSignedOut();
    const rendering = renderApp('/', { before: (server) => server.on('GET', '/api/v1/me', me.handler) });
    await vi.advanceTimersByTimeAsync(LOADING_INDICATOR_DELAY_MS);
    expect(screen.getByRole('status', { name: 'Wird geladen' })).toBeInTheDocument();
    expect(document.documentElement.lang).toBe('de');
    me.release();
    await finish(rendering);
  });

  it('N6: a failed start gives way to the start-up failure page', async () => {
    await renderApp('/', { before: (server) => server.on('GET', '/api/v1/me',
      () => problemResponse(500, 'INTERNAL_ERROR', 'Internal error.')) });
    expect(screen.getByRole('heading', { name: 'The server cannot be reached.' })).toBeInTheDocument();
    expect(document.querySelector('[aria-busy="true"]')).toBeNull();
  });
});
