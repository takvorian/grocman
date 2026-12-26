import type { ReferenceList } from '@/shared/record';
import type { LookupAnswer, Suggestion } from './lookupApi';
import type { ProductChoices } from './productChoices';

type Choices = Pick<ReferenceList<{ id: number; active: boolean }>, 'records' | 'loading' | 'load' | 'refresh'>;

function isOffered({ records }: Pick<Choices, 'records'>, id: number): boolean {
  return records.value?.some((record) => record.active && record.id === id) === true;
}

async function readUntilOffered(list: Choices, id: number): Promise<void> {
  if (isOffered(list, id)) {
    return;
  }
  const mayBeOlder = list.loading.value;
  await list.load();
  if (mayBeOlder && !isOffered(list, id)) {
    await list.refresh();
  }
}

export interface OfferedSuggestion {
  /** Reads the choices again when a suggested record is not among them: it may be newer than the page. */
  prepare(found: LookupAnswer): Promise<void>;
  /** The suggestion without what names a record the page cannot offer: it would be saved without being seen. */
  offered(suggestion: Suggestion): Suggestion;
}

/** W05.1: the group and the units a barcode service suggests, against the choices of the form. */
export function useOfferedSuggestion({ lists: { groups, units } }: ProductChoices): OfferedSuggestion {
  return {
    async prepare({ suggestion: { productGroup, content, nutrition } = {} }) {
      await Promise.all([
        ...(productGroup === undefined ? [] : [readUntilOffered(groups, productGroup.id)]),
        ...[content?.unit.id, nutrition?.reference.unit.id].filter((id) => id !== undefined)
          .map((id) => readUntilOffered(units, id)),
      ]);
    },
    offered({ productGroup, content, nutrition, ...rest }) {
      return {
        ...rest,
        ...(productGroup !== undefined && isOffered(groups, productGroup.id) ? { productGroup } : {}),
        ...(content !== undefined && isOffered(units, content.unit.id) ? { content } : {}),
        ...(nutrition !== undefined && isOffered(units, nutrition.reference.unit.id) ? { nutrition } : {}),
      };
    },
  };
}
