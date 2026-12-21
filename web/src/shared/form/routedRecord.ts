import { computed, readonly, ref, type ComputedRef, type Ref } from 'vue';
import { ApiError, ErrorCode, isApiError } from '@/api';

/**
 * The record of an edit page: being loaded, shown, gone (it does not exist, or someone else deleted it) or failed
 * (it could not be loaded: no permission, server or connection failure).
 */
export type RecordState = 'loading' | 'ready' | 'gone' | 'failed';

export interface RoutedRecordOptions {
  /**
   * M1-W0 (8): the id parameter of the route (`route.params.id`); absent (`undefined`) on a page that creates a
   * record. A value that is not a safe positive integer in canonical form (`007`, more digits than a safe integer)
   * makes the record gone from the start: nothing is requested, a rounded id never reaches the server.
   */
  idParam?: unknown;
  /** Loads the record again, as the page does at start ("try again" after a failure). */
  reload: () => Promise<void>;
  /** Runs once, when the record becomes gone: reset the form, so that leaving does not ask about lost input. */
  onGone?: () => void;
}

export interface RoutedRecord {
  /**
   * The id of `idParam` (M1-W0 (8)); `NO_RECORD_ID` without one or when it is not canonical. Never sent: such a record
   * is gone, and `load`, `run` and `guard` then send nothing.
   */
  readonly id: number;
  readonly state: Readonly<Ref<RecordState>>;
  readonly gone: ComputedRef<boolean>;
  /** The page shows `<RecordUnavailable>` in place of its content: the record is gone or could not be loaded. */
  readonly unavailable: ComputedRef<boolean>;
  /**
   * Loads the record: `ready` once answered. A 404 `NOT_FOUND`, or a 400 (an id the server does not accept), makes it
   * gone; any other failure of the server or the connection makes it failed. Resolves to `undefined` then.
   */
  load<T>(request: () => Promise<T>): Promise<T | undefined>;
  /** Another request about the record (an action); a 404 `NOT_FOUND` makes it gone and resolves to `undefined`. */
  run<T>(request: () => Promise<T>): Promise<T | undefined>;
  /** For `useForm`'s `save`: a 404 `NOT_FOUND` makes the record gone and is thrown on, so the form does not save. */
  guard<T>(request: () => Promise<T>): Promise<T>;
  /** Another part of the page learnt that the record is gone (a dialog's request answered 404). */
  markGone(): void;
  /** "Try again" after a failed load. */
  retry(): Promise<void>;
}

/** Answers the application handles itself (cancelled, the session ended or needs a new password): thrown on. */
const SESSION_CODES = [ErrorCode.ABORTED, ErrorCode.UNAUTHENTICATED, ErrorCode.PASSWORD_CHANGE_REQUIRED];
const BAD_REQUEST = 400;
const NOT_FOUND = 404;
/** A record id in canonical form: digits without a leading zero. */
const CANONICAL_ID = /^[1-9]\d*$/;
/** The `id` of a routed record without a (valid) id parameter; no record has it. */
export const NO_RECORD_ID = 0;

/**
 * M1-W0 (8): the record id in a route parameter, or `undefined` when it is not a safe positive integer in canonical
 * form (`Number('99999999999999999999')` would round it to another id).
 */
export function parseRecordId(param: unknown): number | undefined {
  if (typeof param !== 'string' || !CANONICAL_ID.test(param)) {
    return undefined;
  }
  const id = Number(param);
  return Number.isSafeInteger(id) ? id : undefined;
}

/**
 * W00.7: the routed record of an edit page (`/settings/users/7`). A record that does not exist – a stale link, an id
 * the server rejects, or deleted by someone else while the page is open – is no error: every request about it goes
 * through here, and a 404 `NOT_FOUND` turns the page into `<RecordUnavailable>` (heading, one sentence, the way back)
 * instead of a page that keeps loading or a form that cannot save. Loading never stays open: a failure says so in
 * place of the page, with "try again". The failures of actions other than a 404 are thrown on as before.
 */
export function useRoutedRecord(options: RoutedRecordOptions): RoutedRecord {
  const id = parseRecordId(options.idParam);
  /** M1-W0 (8): the address names no valid id: gone from the start (the form is still untouched, no `onGone`). */
  const invalidId = options.idParam !== undefined && id === undefined;
  const state = ref<RecordState>(invalidId ? 'gone' : 'loading');

  function markGone(): void {
    if (state.value !== 'gone') {
      state.value = 'gone';
      options.onGone?.();
    }
  }

  /** M1-W0 (8): for an invalid id nothing is sent; the request answers as the server would, with a 404. */
  function notFound(): Promise<never> {
    return Promise.reject(new ApiError(NOT_FOUND, ErrorCode.NOT_FOUND, ''));
  }

  async function guard<T>(request: () => Promise<T>): Promise<T> {
    try {
      return await (invalidId ? notFound() : request());
    } catch (error) {
      if (isApiError(error, ErrorCode.NOT_FOUND)) {
        markGone();
      }
      throw error;
    }
  }

  async function run<T>(request: () => Promise<T>): Promise<T | undefined> {
    try {
      return await guard(request);
    } catch (error) {
      if (isApiError(error, ErrorCode.NOT_FOUND)) {
        return undefined;
      }
      throw error;
    }
  }

  async function load<T>(request: () => Promise<T>): Promise<T | undefined> {
    if (invalidId) {
      return undefined;
    }
    try {
      const result = await request();
      state.value = 'ready';
      return result;
    } catch (error) {
      if (!isApiError(error) || SESSION_CODES.some((code) => isApiError(error, code))) {
        throw error;
      }
      if (error.code === ErrorCode.NOT_FOUND || error.status === BAD_REQUEST) {
        markGone();
      } else {
        state.value = 'failed';
      }
      return undefined;
    }
  }

  async function retry(): Promise<void> {
    state.value = 'loading';
    await options.reload();
  }

  return {
    id: id ?? NO_RECORD_ID,
    state: readonly(state),
    gone: computed(() => state.value === 'gone'),
    unavailable: computed(() => state.value === 'gone' || state.value === 'failed'),
    load, run, guard, markGone, retry,
  };
}
