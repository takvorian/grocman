import { computed, nextTick, ref, shallowRef, type ComputedRef, type Ref } from 'vue';
import type { ApiError } from '@/api';
import { confirm } from '@/shared/composables/confirmation';
import { serverFieldMessage, TRY_AGAIN, useStoredMessages, type StoredFieldMessage } from '@/shared/form';
import { textKey, type TextKey } from '@/shared/i18n';
import type { FieldMessage } from '@/shared/ui';
import type { FieldChange } from './recordChanges';
import type { RecordPanelState } from './recordPanel';

/** Part of the contract: the field that names a refused file. */
const FILE_FIELD = 'file';
/** The answer to a file that is too large; a proxy before the server may give it, too, without a code. */
const PAYLOAD_TOO_LARGE_STATUS = 413;

export interface PictureUploadOptions<R> {
  /** The panel of the record: it sends the change with the version and says every refusal that is not the file's. */
  panel: { change: RecordPanelState<R, object>['change']; besideMessage: RecordPanelState<R, object>['besideMessage'] };
  /** A larger file is refused without sending it. */
  maxBytes: number;
  tooLarge: TextKey;
  upload(record: R, file: File): Promise<R>;
  remove(record: R): Promise<R>;
  /** Asked before the picture is removed; the message gets the name of the record. */
  question: { title: TextKey; message: TextKey; confirm: TextKey };
}

export interface PictureUpload {
  /** The value of the file field: empty again once the file was sent or refused, so the same one can be chosen again. */
  readonly file: Readonly<Ref<File | null>>;
  readonly uploading: Readonly<Ref<boolean>>;
  /** The picture is being removed. */
  readonly removing: Readonly<Ref<boolean>>;
  /** Why the file was refused, for the file field. */
  readonly errors: ComputedRef<readonly FieldMessage[]>;
  choose(file: File | null): Promise<void>;
  remove(name: string): Promise<void>;
}

/**
 * FM-L-2, FM-P-9: the picture of a record beside its form: a chosen file is uploaded at once, with a request of its own.
 * What is wrong with the file is said at the field, everything else by the panel.
 */
export function usePictureUpload<R>(options: PictureUploadOptions<R>): PictureUpload {
  const messages = useStoredMessages();
  const file = ref<File | null>(null);
  const uploading = ref(false);
  const removing = ref(false);
  const refused = shallowRef<readonly StoredFieldMessage[]>([]);
  const tooLarge: StoredFieldMessage = { code: 'PAYLOAD_TOO_LARGE', key: options.tooLarge };

  const field: FieldChange = {
    messagesOf: (error: ApiError, language) => (error.status === PAYLOAD_TOO_LARGE_STATUS ? [tooLarge]
      : error.errorsOf(FILE_FIELD).map((message) => serverFieldMessage(message, language))),
    show(shown) {
      refused.value = shown;
    },
  };

  return {
    file,
    uploading,
    removing,
    errors: computed(() => messages.fieldMessages(refused.value, TRY_AGAIN)),
    async choose(chosen) {
      file.value = chosen;
      if (chosen === null) {
        return;
      }
      if (chosen.size > options.maxBytes) { // the server would refuse it, but only after taking all of it
        options.panel.besideMessage.dismiss();
        refused.value = [tooLarge];
        await nextTick(); // the field has to see the file first, or taking it back changes nothing for it
        file.value = null;
        return;
      }
      uploading.value = true;
      try {
        await options.panel.change((record) => options.upload(record, chosen), field);
      } finally {
        uploading.value = false;
        file.value = null;
      }
    },
    async remove(name) {
      const { title, message, confirm: confirmKey } = options.question;
      if (await confirm({ title, message, args: [name], confirm: confirmKey, cancel: textKey('web.confirm.cancel'),
        destructive: true })) {
        removing.value = true;
        try {
          await options.panel.change((record) => options.remove(record), field);
        } finally {
          removing.value = false;
        }
      }
    },
  };
}
