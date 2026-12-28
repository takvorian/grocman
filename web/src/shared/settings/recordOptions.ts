import type { ChoiceOption } from '@/shared/ui';

export interface NamedRecord {
  id: number;
  name: string;
  active: boolean;
}

export interface RecordOptionLabels {
  /** The choice of no record. */
  none: string;
  inactive: (name: string) => string;
  /** A record that is set but not in the list: deleted, or not known because the list could not be read. */
  missing: (id: string) => string;
}

/** Settings hold 0 for "no record". */
const NONE = '0';

/**
 * W27.5, D36 (a): the choices of a setting that holds the id of a record: none, the active records, and the one that is
 * set or chosen (`named`) also when it is inactive or not in the list, so that the field never shows something else.
 */
export function recordOptions(records: readonly NamedRecord[], named: readonly string[],
  labels: RecordOptionLabels): ChoiceOption[] {
  const missing = named.filter((id) => id !== NONE && !records.some((record) => String(record.id) === id));
  return [
    { value: NONE, label: labels.none },
    ...records.filter(({ id, active }) => active || named.includes(String(id))).map(({ id, name, active }) =>
      ({ value: String(id), label: active ? name : labels.inactive(name) })),
    ...missing.map((value) => ({ value, label: labels.missing(value) })),
  ];
}
