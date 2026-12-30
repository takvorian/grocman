import type { ImportHintResponse } from '@/api';
import { IMPORT_MESSAGE_LEVELS } from '@/shared/i18n/dynamicKeys';

export interface HintLine {
  text: string;
  /** The records it is about; none for a hint about all of a kind. */
  records: string[];
}

export interface HintGroup {
  key: string;
  level: ImportHintResponse['level'];
  entity: NonNullable<ImportHintResponse['entity']>;
  count: number;
  lines: HintLine[];
}

/** The record as the source calls it, else its number there. */
export const recordOf = ({ recordName, externalId }: Pick<ImportHintResponse, 'recordName' | 'externalId'>):
  string | undefined => (recordName === undefined || recordName === '' ? externalId : recordName);

/**
 * W26.3: hundreds of hints stay readable by how much they matter, then by the kind of record; the same text about
 * several records is one line that names them. The server gives a code no title of its own, so codes are no groups.
 */
export function groupHints(hints: readonly ImportHintResponse[]): HintGroup[] {
  const groups = new Map<string, HintGroup>();
  for (const hint of hints) {
    if (hint.entity === undefined) {
      continue;
    }
    const key = `${hint.level}-${hint.entity}`;
    const group = groups.get(key) ?? { key, level: hint.level, entity: hint.entity, count: 0, lines: [] };
    groups.set(key, group);
    group.count += 1;
    const record = recordOf(hint);
    const line = group.lines.find(({ text }) => text === hint.text);
    if (line === undefined) {
      group.lines.push({ text: hint.text, records: record === undefined ? [] : [record] });
    } else if (record !== undefined) {
      line.records.push(record);
    }
  }
  return [...groups.values()].toSorted((left, right) =>
    IMPORT_MESSAGE_LEVELS.indexOf(left.level) - IMPORT_MESSAGE_LEVELS.indexOf(right.level));
}
