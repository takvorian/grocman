import { defineStore } from 'pinia';
import { ref } from 'vue';
import type { TextKey } from '@/shared/i18n';

/** A message about something that went wrong outside a form (shown until dismissed, in the current language). */
export interface Notice {
  id: number;
  key: TextKey;
}

/** H6, F2: the messages of the whole application, shown by the notice area on every page. */
export const useNoticeStore = defineStore('notices', () => {
  const notices = ref<Notice[]>([]);
  let nextId = 1;

  /** Shows a message; the same message is not shown twice. */
  function show(key: TextKey): void {
    if (notices.value.some((notice) => notice.key === key)) {
      return;
    }
    notices.value.push({ id: nextId, key });
    nextId += 1;
  }

  function dismiss(id: number): void {
    notices.value = notices.value.filter((notice) => notice.id !== id);
  }

  return { notices, show, dismiss };
});
