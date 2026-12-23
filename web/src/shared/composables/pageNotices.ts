import { readonly, shallowRef, type ShallowRef } from 'vue';
import type { StoredText } from '@/shared/form/storedMessages';

/** A message of a page the user has left. */
export interface PageNotice {
  readonly id: number;
  readonly message: StoredText;
}

const notices = shallowRef<readonly PageNotice[]>([]);
let nextId = 1;

/**
 * W00.7: says in the notice area, which is there on every page, what the page that started an action cannot say any
 * more, because the user left it before the answer. Everything else is said where it happened.
 */
export function showPageNotice(message: StoredText): void {
  notices.value = [...notices.value, { id: nextId, message }];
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
