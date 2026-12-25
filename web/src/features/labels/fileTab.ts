import { ref, shallowRef, type Ref, type ShallowRef } from 'vue';
import type { ApiError } from '@/api';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { isRefusal } from '@/shared/composables/lostAnswer';
import type { StoredText } from '@/shared/form';
import { useText } from '@/shared/i18n';

/** A file that was read, and whether the browser showed it. */
export interface ShownFile {
  url: string;
  /** The browser refused the tab (pop-up blocker), or the user has closed it: the page offers a link instead. */
  blocked: boolean;
}

/** `read` found a reason of the page not to go on; it is said like a refusal of the server. */
export class NotReady extends Error {
  constructor(readonly reason: StoredText) {
    super('The page is not ready to ask for the file');
  }
}

export interface FileTab {
  readonly busy: Readonly<Ref<boolean>>;
  readonly shown: Readonly<ShallowRef<ShownFile | undefined>>;
  /** Why there is no file. */
  readonly refusal: Readonly<ShallowRef<StoredText | undefined>>;
  dismiss(): void;
  /** Says why the page does not ask for a file at all; the focus goes there. */
  refuse(reason: StoredText): void;
  /** `title` stands in the new tab while the file is read. True when there is a file. */
  open(title: string, read: () => Promise<Blob>): Promise<boolean>;
}

/**
 * W27.4: shows a file of the server (the PDF of the labels) in a new tab. The tab is opened by the click itself, before
 * the request, or a pop-up blocker would refuse it; `open` must therefore be called without waiting for anything. It
 * is closed again when there is no file. The address of the file stays valid as long as the application is open, because
 * the viewer in the tab may read it again (saving, reloading).
 */
export function useFileTab(messageId: string,
  refused: (error: ApiError, language: string) => StoredText = (error, language) => ({ text: error.detail, language })):
  FileTab {
  const { locale } = useText();
  const busy = ref(false);
  const shown = shallowRef<ShownFile>();
  const refusal = shallowRef<StoredText>();

  async function show(tab: Window | null, read: () => Promise<Blob>): Promise<boolean> {
    const language = locale.value;
    try {
      const url = URL.createObjectURL(await read());
      const open = tab !== null && !tab.closed;
      if (open) {
        tab.location.replace(url);
      }
      shown.value = { url, blocked: !open };
      return true;
    } catch (error) {
      tab?.close();
      if (error instanceof NotReady) {
        refusal.value = error.reason;
      } else if (isRefusal(error)) {
        refusal.value = refused(error, language);
      } else {
        throw error;
      }
      return false;
    }
  }

  return {
    busy,
    shown,
    refusal,
    dismiss() {
      refusal.value = undefined;
    },
    refuse(reason) {
      shown.value = undefined;
      void keepingFocus(() => {
        refusal.value = reason;
      }, () => messageId);
    },
    async open(title, read) {
      if (busy.value) {
        return false;
      }
      const tab = window.open('', '_blank');
      if (tab !== null) {
        tab.document.title = title;
      }
      busy.value = true;
      shown.value = undefined;
      refusal.value = undefined;
      return keepingFocus(async () => {
        try {
          return await show(tab, read);
        } finally {
          busy.value = false;
        }
      }, () => (refusal.value === undefined ? undefined : messageId));
    },
  };
}
