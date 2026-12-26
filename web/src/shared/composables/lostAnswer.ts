import { ErrorCode, isApiError, type ApiError } from '@/api';
import { isFocusLost, keepingFocus } from './focusReturn';

const BAD_REQUEST = 400;
const SERVER_ERROR = 500;
const SESSION_CODES = [ErrorCode.UNAUTHENTICATED, ErrorCode.PASSWORD_CHANGE_REQUIRED];

/** Answers the application handles itself (the session ended or needs a new password): no refusal of the change. */
export function isSessionAnswer(error: unknown): boolean {
  return SESSION_CODES.some((code) => isApiError(error, code));
}

/** The server decided against the change (4xx), so it was not made; after a lost answer nobody knows. */
export function isRefusal(error: unknown): error is ApiError {
  return isApiError(error) && error.status >= BAD_REQUEST && error.status < SERVER_ERROR && !isSessionAnswer(error);
}

/** Network, timeout, 5xx: whether the change was saved, only the records say. */
export function isAnswerLost(error: unknown): boolean {
  return isApiError(error) && !isRefusal(error) && !isSessionAnswer(error) && !isApiError(error, ErrorCode.ABORTED);
}

/**
 * W00.7: a change failed with `error`. If its answer was lost, the page reads its records again, once, or it would show
 * the state before and send outdated versions next. The caller throws the error on to the global handler all the same;
 * that the server cannot be read either is not said a second time.
 */
export function readAgainAfterLostAnswer(error: unknown, refresh: () => unknown): void {
  if (!isAnswerLost(error)) {
    return;
  }
  const read = async (): Promise<void> => {
    try {
      await refresh();
    } catch (failure) {
      if (!isApiError(failure)) {
        throw failure;
      }
    }
  };
  void (isFocusLost() ? read() : keepingFocus(read));
}
