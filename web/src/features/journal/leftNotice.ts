import { useSessionStore } from '@/app/stores/session';
import { showPageNotice, type NoticeKind, type PageMessage } from '@/shared/composables/pageNotices';

/**
 * W00.7: says what became of a reversal once the user has gone elsewhere, and only to that user: what it names is neither for the
 * page of the sign-in nor for whoever signs in next. Call it in setup.
 */
export function useLeftNotice(): (message: PageMessage, kind?: NoticeKind) => void {
  const session = useSessionStore();
  const askedBy = session.user?.id;
  return (message, kind) => {
    if (session.user !== null && session.user.id === askedBy) {
      showPageNotice(message, kind);
    }
  };
}
