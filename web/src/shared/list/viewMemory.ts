import { api, call, ErrorCode, isApiError } from '@/api';

/**
 * Q-UX-2: the remembered state of one list at the user (`GET`/`PUT /api/v1/me/views/{viewKey}`). Saving is debounced
 * and never blocks the list: changes in quick succession end in one request, the last state wins, a 409 (saved in
 * another tab meanwhile) is resolved by reading the current version and saving again. A failure is reported once
 * through `onFailure`; the list keeps working with its state in memory. Closing or reloading the tab (`pagehide`)
 * sends a pending save at once, as a `keepalive` request the browser still delivers after the page is gone.
 */
export interface ViewMemory {
  /** The stored content, or `undefined` when nothing is stored (404) or it cannot be read now. */
  load(): Promise<unknown>;
  /** Saves after a pause; an unchanged state is not sent. */
  save(content: Record<string, unknown>): void;
  /** Sends a pending save now (when the list goes away). */
  flush(): void;
}

export interface ViewMemoryOptions {
  delayMs: number;
  onFailure: () => void;
}

/** The server's limit for one stored view (characters of the JSON text). */
export const VIEW_CONTENT_MAX_LENGTH = 4000;
/** A 409 is resolved by reading the version again; another 409 right after that is given up (someone keeps saving). */
const CONFLICT_ATTEMPTS = 2;
/** Answers that mean nothing to report: cancelled, or the session ended (the application shows the sign-in page). */
const SILENT = [ErrorCode.ABORTED, ErrorCode.UNAUTHENTICATED, ErrorCode.PASSWORD_CHANGE_REQUIRED];

/** Memories with a save not yet answered: sign-out sends them first (`flushViewSaves`). */
const unsettled = new Set<{ settle(): Promise<void>; flush(): void }>();
let listeningForPageHide = false;
/**
 * The page is hidden (`pagehide`): failures are not reported, the user is leaving. A page restored from the
 * back/forward cache (`pageshow`) reports them again.
 */
let pageHidden = false;

/** The page goes away (tab closed, reloaded, left): a change of the last moments is not lost to the debounce. */
function listenForPageHide(): void {
  if (!listeningForPageHide) {
    listeningForPageHide = true;
    window.addEventListener('pagehide', () => {
      pageHidden = true;
      unsettled.forEach((memory) => memory.flush());
    });
    window.addEventListener('pageshow', () => {
      pageHidden = false;
    });
  }
}

/**
 * Q-UX-2: sends every pending view save now and waits for the answers, at most `maxWaitMs` (a hanging server must not
 * keep the user from signing out); called before signing out, so a change made just before is not lost (afterwards
 * the server would answer 401). A failure is not reported: the user is leaving.
 */
export async function flushViewSaves(maxWaitMs = Number.POSITIVE_INFINITY): Promise<void> {
  const settled = Promise.all([...unsettled].map((memory) => memory.settle()));
  if (!Number.isFinite(maxWaitMs)) {
    await settled;
    return;
  }
  let timer: ReturnType<typeof setTimeout> | undefined;
  await Promise.race([settled, new Promise<void>((resolve) => {
    timer = setTimeout(resolve, maxWaitMs);
  })]);
  clearTimeout(timer);
}

export function createViewMemory(viewKey: string, options: ViewMemoryOptions): ViewMemory {
  listenForPageHide();
  /** The stored version; `undefined` = nothing stored. */
  let version: number | undefined;
  let lastSaved: string | undefined;
  let pending: Record<string, unknown> | undefined;
  let timer: ReturnType<typeof setTimeout> | undefined;
  let queue: Promise<void> = Promise.resolve();
  let reported = false;
  let leaving = false;
  const handle = {
    async settle() {
      leaving = true;
      flush();
      await queue;
    },
    flush: () => flush(),
  };

  async function readVersion(): Promise<void> {
    version = (await call(api.getView({ path: { viewKey } }))).version;
  }

  async function put(content: Record<string, unknown>): Promise<void> {
    for (let attempt = 1; ; attempt += 1) {
      try {
        const body = version === undefined ? { content } : { content, version };
        // keepalive: a save sent while the page goes away still arrives (`pagehide`).
        version = (await call(api.putView({ path: { viewKey }, body, keepalive: true }))).version;
        return;
      } catch (error) {
        if (!isApiError(error, ErrorCode.CONCURRENT_MODIFICATION) || attempt >= CONFLICT_ATTEMPTS) {
          throw error;
        }
        await readVersion();
      }
    }
  }

  function report(error: unknown): void {
    if (reported || leaving || pageHidden || SILENT.some((code) => isApiError(error, code))) {
      return;
    }
    reported = true;
    options.onFailure();
  }

  async function sendPending(): Promise<void> {
    const content = pending;
    pending = undefined;
    if (content === undefined) {
      return;
    }
    const text = JSON.stringify(content);
    if (text === lastSaved) {
      return;
    }
    try {
      await put(content);
      lastSaved = text;
    } catch (error) {
      report(error);
    }
  }

  function flush(): void {
    clearTimeout(timer);
    timer = undefined;
    const sent = queue.then(sendPending);
    queue = sent;
    void sent.then(() => {
      if (queue === sent && pending === undefined) {
        unsettled.delete(handle);
      }
    });
  }

  return {
    async load() {
      try {
        // Nothing stored: 200 with only `viewKey` (no content, no version).
        const view = await call(api.getView({ path: { viewKey } }));
        version = view.version;
        lastSaved = view.content === undefined ? undefined : JSON.stringify(view.content);
        return view.content;
      } catch (error) {
        report(error);
        return undefined;
      }
    },
    save(content) {
      pending = withinLimit(content);
      unsettled.add(handle);
      clearTimeout(timer);
      timer = setTimeout(flush, options.delayMs);
    },
    flush,
  };
}

/** Whether the server stores the state as it is, its filters aside: they may be dropped, nothing else. */
export function fitsViewMemory(content: Record<string, unknown>): boolean {
  return JSON.stringify({ ...content, filters: undefined }).length <= VIEW_CONTENT_MAX_LENGTH;
}

/** A state too large for the server keeps its sort, size and columns and drops its filters (long texts). */
function withinLimit(content: Record<string, unknown>): Record<string, unknown> {
  if (JSON.stringify(content).length <= VIEW_CONTENT_MAX_LENGTH) {
    return content;
  }
  const rest = { ...content };
  delete rest.filters;
  return rest;
}
