import { computed, ref, watch, type ComputedRef, type Ref } from 'vue';
import { useReading } from '@/shared/composables/useReading';
import { useReferenceList, type ReferenceList } from '@/shared/record';
import { loadAllFormats, loadDefaultFormatId, type LabelFormat } from './labelsApi';
import { placesPerSheet } from './places';

/** The id of the field of the format. */
export const FORMAT_FIELD = 'labels-format';

export interface FormatChoice {
  readonly formats: ReferenceList<LabelFormat>;
  /** The formats that can be printed. */
  readonly offered: ComputedRef<readonly LabelFormat[]>;
  /** The id of the chosen one, `''` when none is. */
  readonly formatId: Ref<string>;
  readonly format: ComputedRef<LabelFormat | undefined>;
  /** The chosen format was deactivated or deleted meanwhile: the user chooses another one. */
  readonly gone: Ref<boolean>;
  /** The first free label as typed or clicked; `start` when it is on the sheet. */
  readonly startText: Ref<string>;
  readonly start: ComputedRef<number | undefined>;
}

/** W27.2: the label format and the start position. It begins with the default format, else with the first one. */
export function useFormatChoice(): FormatChoice {
  const formats = useReferenceList(loadAllFormats);
  const defaultId = useReading(loadDefaultFormatId);
  void defaultId.load();

  const offered = computed(() => (formats.records.value ?? []).filter(({ active }) => active));
  const formatId = ref('');
  const gone = ref(false);
  const format = computed(() => offered.value.find(({ id }) => String(id) === formatId.value));
  const startText = ref('1');
  const start = computed(() => {
    const position = /^\d+$/.test(startText.value) ? Number(startText.value) : 0;
    return format.value !== undefined && position >= 1 && position <= placesPerSheet(format.value) ? position : undefined;
  });

  /** Once, when both have answered; without the setting the first format will do. */
  const isReady = computed(() => formats.records.value !== undefined && !defaultId.loading.value);
  let isChosen = false;
  watch(isReady, (ready) => {
    if (ready && !isChosen) {
      isChosen = true;
      const chosen = offered.value.find(({ id }) => id === defaultId.value.value) ?? offered.value[0];
      formatId.value = String(chosen?.id ?? '');
    }
  }, { immediate: true });

  watch(offered, () => {
    if (formatId.value !== '' && format.value === undefined) {
      formatId.value = '';
      gone.value = true;
    }
  });
  watch(format, (now) => {
    if (now !== undefined) {
      gone.value = false;
      if (start.value === undefined) {
        startText.value = '1'; // the place is not on this sheet
      }
    }
  });
  return { formats, offered, formatId, format, gone, startText, start };
}
