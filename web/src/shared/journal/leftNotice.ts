import type { PageAccess } from '@/shared/composables/pageAccess';
import { showPageNotice, type NoticeKind, type PageMessage } from '@/shared/composables/pageNotices';

/**
 * W00.7: says what became of a reversal once the user has gone elsewhere, and only to that user: what it names is neither for the
 * page of the sign-in nor for whoever signs in next. Call it when the page is made.
 */
export function useLeftNotice(access: PageAccess): (message: PageMessage, kind?: NoticeKind) => void {
  const askedBy = access.userId();
  return (message, kind) => {
    if (askedBy !== undefined && access.userId() === askedBy) {
      showPageNotice(message, kind);
    }
  };
}
