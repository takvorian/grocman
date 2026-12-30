import { describe, expect, it } from 'vitest';
import type { ImportHintResponse } from '@/api';
import { groupHints, recordOf } from './hintGroups';

const hint = (level: ImportHintResponse['level'], text: string, more: Partial<ImportHintResponse> = {}): ImportHintResponse =>
  ({ level, code: 'X', text, arguments: [], entity: 'UNIT', ...more });

describe('the hints of a preview in groups (W26.3)', () => {
  it('W26.3: the weightiest level first, then the kind of record; the same text about several records is one line', () => {
    const groups = groupHints([hint('INFO', 'known: 4'), hint('WARNING', 'too long', { recordName: 'Can', externalId: '3' }),
      hint('WARNING', 'left out', { entity: 'STORE', recordName: 'Mill', externalId: '1' }),
      hint('WARNING', 'too long', { recordName: 'Jar', externalId: '4' }), hint('ERROR', 'broken')]);
    expect(groups.map(({ key, count, lines }) => [key, count, lines])).toEqual([
      ['ERROR-UNIT', 1, [{ text: 'broken', records: [] }]],
      ['WARNING-UNIT', 2, [{ text: 'too long', records: ['Can', 'Jar'] }]],
      ['WARNING-STORE', 1, [{ text: 'left out', records: ['Mill'] }]],
      ['INFO-UNIT', 1, [{ text: 'known: 4', records: [] }]],
    ]);
  });

  it('W26.3: a hint about the whole of it is in no group; a record without a usable name is called by its number', () => {
    const general = hint('WARNING', 'another address');
    delete general.entity;
    expect(groupHints([general])).toEqual([]);
    expect([recordOf({ recordName: '', externalId: '7' }), recordOf({ externalId: '7' }), recordOf({})])
      .toEqual(['7', '7', undefined]);
  });
});
