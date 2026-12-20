import type { App } from 'vue';
import { ErrorCode, isApiError } from '@/api';
import { textKey, type TextKey } from '@/shared/i18n';

/** Where reported errors are shown. */
export interface NoticeSink {
  show(key: TextKey): void;
}

/** Answers handled elsewhere: cancelled requests and the session reactions (sign-in page, password page). */
const SILENT = [ErrorCode.ABORTED, ErrorCode.UNAUTHENTICATED, ErrorCode.PASSWORD_CHANGE_REQUIRED];

/**
 * H6: an error no code handled. It is shown as one generic, translated message (the page stays as it is, never
 * blank); a lost connection says so. Built-in texts, so this works before any text is loaded.
 */
export function reportError(error: unknown, notices: NoticeSink): void {
  if (SILENT.some((code) => isApiError(error, code))) {
    return;
  }
  // The details are for the developer's console only, never for the page.
  // eslint-disable-next-line no-console -- H6: the one place where unhandled errors are logged
  console.error(error);
  notices.show(isApiError(error, ErrorCode.NETWORK) || isApiError(error, ErrorCode.TIMEOUT)
    ? textKey('web.login.system.unreachable')
    : textKey('web.login.system.unexpected'));
}

/** Installs the handler for errors of components and of promises nobody awaited; returns its removal. */
export function installErrorReporting(app: App, notices: NoticeSink): () => void {
  app.config.errorHandler = (error) => reportError(error, notices);
  const onRejection = (event: PromiseRejectionEvent) => {
    event.preventDefault();
    reportError(event.reason, notices);
  };
  window.addEventListener('unhandledrejection', onRejection);
  return () => window.removeEventListener('unhandledrejection', onRejection);
}
