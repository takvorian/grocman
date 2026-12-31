import { readonly, shallowRef, type ShallowRef } from 'vue';
import type { StoredArgument } from '@/shared/form/storedArguments';
import type { TextKey } from '@/shared/i18n';

/**
 * A message of a page the user has left, kept as key and arguments so that it follows a language switch. This module and
 * the notice area name no text of their own (they are on the pages before sign-in, too, H10): the page gives them all.
 */
export type PageMessage = {
  readonly key: TextKey;
  readonly args: readonly StoredArgument[];
  /** An argument is a text of the server in this language: in another one `foreign` is shown instead (Q-I18N-3). */
  readonly server?: ServerLanguage;
} | {
  /** A text of the server as a whole. */
  readonly text: string;
  readonly server: ServerLanguage;
};

interface ServerLanguage {
  readonly language: string;
  readonly foreign: TextKey;
}

/** What a notice is: a `failure` (or what must be looked at) is an alert, `information` that all went well is not. */
export type NoticeKind = 'failure' | 'information';

export interface PageNotice {
  readonly id: number;
  readonly kind: NoticeKind;
  readonly message: PageMessage;
  readonly topic: string | undefined;
  /** Raised when the notice is said anew: the same text again is read again. */
  readonly revision: number;
}

const notices = shallowRef<readonly PageNotice[]>([]);
let nextId = 1;

/**
 * W00.7: says in the notice area, which is there on every page, what the page that started an action cannot say any
 * more, because the user left it before the answer. Everything else is said where it happened.
 *
 * @param topic of all notices with it only the last is shown, in the place of the one before, whose button keeps the focus
 */
export function showPageNotice(message: PageMessage, kind: NoticeKind = 'failure', topic?: string): void {
  const before = topic === undefined ? undefined : notices.value.find((notice) => notice.topic === topic);
  if (before !== undefined) {
    notices.value = notices.value.map((notice) => (notice === before ? { ...before, kind, message, revision: before.revision + 1 } : notice));
    return;
  }
  notices.value = [...notices.value, { id: nextId, kind, message, topic, revision: 0 }];
  nextId += 1;
}

export function dismissPageNotice(id: number): void {
  notices.value = notices.value.filter((notice) => notice.id !== id);
}

/** The session ended: its messages name records and are not for the next user. */
export function clearPageNotices(): void {
  notices.value = [];
}

/** For the notice area. */
export function pageNotices(): Readonly<ShallowRef<readonly PageNotice[]>> {
  return readonly(notices);
}
