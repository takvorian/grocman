import { describe, expect, it } from 'vitest';
import { serverFieldMessage } from '@/shared/form';
import { textKey } from '@/shared/i18n';
import { DEMO_COLUMNS, DEMO_RULES, demoRow, type DemoRow } from '@/test/demo/demoGrid';
import type { GridValue } from './columns';
import { useGridEdits } from './edits';

const ROW = demoRow(1);

function table() {
  const edits = useGridEdits<DemoRow>({ columns: DEMO_COLUMNS, rowKey: ({ id }) => id,
    versionOf: ({ version }) => version, rules: () => DEMO_RULES, valuesOf: () => undefined });
  return { edits, set: (column: string, value: GridValue, row = ROW) => edits.set([{ row, column, value }]),
    changes: (row = ROW) => Object.fromEntries(edits.stateOf(row).changes) };
}

describe('the open changes of an editable table (W06.2, W06.4)', () => {
  it('W06.4: a cell is changed while its value differs from the loaded one', () => {
    const { edits, set, changes } = table();
    set('quantity', '5');
    set('tags', ['7', '8']);
    expect(changes()).toEqual({ quantity: '5', tags: ['7', '8'] });
    expect(edits.changeCount.value).toBe(2);
    set('quantity', '1');
    set('tags', []);
    expect(edits.changed.value).toEqual([]);
  });

  it('W06.2: undo takes back one step after another, a pasted range as one', () => {
    const { edits, set, changes } = table();
    const other = demoRow(2);
    set('quantity', '5');
    edits.set([{ row: ROW, column: 'quantity', value: '6' }, { row: other, column: 'name', value: 'New' }]);
    set('quantity', '6'); // no change, no step
    expect(edits.undo()).toEqual([{ row: 1, column: 'quantity' }, { row: 2, column: 'name' }]);
    expect([changes(), changes(other)]).toEqual([{ quantity: '5' }, {}]);
    edits.undo();
    expect([changes(), edits.canUndo.value, edits.undo()]).toEqual([{}, false, []]);
  });

  it('W06.1, D35: a value another cell rules out is emptied with it and comes back with it', () => {
    const { edits, set, changes } = table();
    set('quantity', '5');
    set('active', false);
    expect(changes()).toEqual({ quantity: '', active: false });
    expect(edits.stateOf(ROW).blocks.has('quantity')).toBe(true);
    expect(set('quantity', '7')).toEqual({ blocked: 1 });
    set('active', true);
    expect(changes()).toEqual({ quantity: '5' });
    // both at once: judged with all changes made
    const inactive = demoRow(2, { active: false, quantity: '' });
    expect(edits.set([{ row: inactive, column: 'quantity', value: '3' }, { row: inactive, column: 'active', value: true }]))
      .toEqual({ blocked: 0 });
  });

  it('W06.4: rules and unreadable input mark a cell; a message of the server goes when the cell changes', () => {
    const { edits, set } = table();
    const codes = () => Object.fromEntries([...edits.stateOf(ROW).errors].map(([key, found]) => [key,
      found.map(({ code }) => code)]));
    edits.set([{ row: ROW, column: 'quantity', value: { invalid: 'x' } }, { row: ROW, column: 'name', value: '' },
      { row: ROW, column: 'category', value: { invalid: 'Fish' } }, { row: ROW, column: 'active', value: { invalid: 'y' } }]);
    expect(codes()).toEqual({ quantity: ['NOT_A_NUMBER'], name: ['REQUIRED'], category: ['UNKNOWN_CHOICE'],
      active: ['NOT_A_BOOLEAN'] });
    expect(edits.stateOf(ROW).invalid).toBe(true);
    edits.undo();
    set('quantity', '5');
    const message = serverFieldMessage({ field: 'x', code: 'TAKEN', message: 'Taken' }, 'en');
    edits.answered([{ row: 1, column: 'quantity', message }, { row: 1, column: 'quantity', message }]);
    expect([codes(), edits.stateOf(ROW).invalid]).toEqual([{ quantity: ['TAKEN', 'TAKEN'] }, false]);
    set('quantity', '6');
    expect(codes()).toEqual({});
    edits.answered([{ row: 1, column: 'quantity', message }]);
    edits.answered([]);
    expect(codes()).toEqual({});
  });

  it('W06.4: saved rows are the new state, also under the rows the list still holds; others stay open', () => {
    const { edits, set, changes } = table();
    const other = demoRow(2);
    set('quantity', '5');
    set('name', 'New', other);
    edits.accept([{ ...ROW, version: 1, quantity: '5' }]);
    expect(changes()).toEqual({});
    expect(edits.stateOf(ROW).valueOf('quantity')).toBe('5');
    expect(edits.rowOf(1)?.version).toBe(1);
    expect(edits.undo()).toEqual([{ row: 2, column: 'name' }]);
    set('quantity', '8');
    expect(edits.changed.value[0]?.row.version).toBe(1);
  });

  it('W06.4: on a newer state the input stays, the rest follows, and a cell both changed is a conflict', () => {
    const { edits, set, changes } = table();
    set('quantity', '5');
    set('note', 'mine');
    const theirs = { ...ROW, version: 3, quantity: '9', name: 'Theirs' };
    expect(edits.rebase([theirs])).toEqual([{ row: 1, column: 'name' }]);
    const state = edits.stateOf(ROW);
    expect([changes(), [...state.conflicts], state.row.version, state.valueOf('name')])
      .toEqual([{ quantity: '5', note: 'mine' }, ['quantity'], 3, 'Theirs']);
    set('quantity', '9');
    expect(edits.stateOf(ROW).conflicts.size).toBe(0);
    expect(edits.rebase([ROW])).toEqual([]); // older than what is known
  });

  it('W06.4: a conflict belongs to the cell: undo, another value and a paste leave it; their value and a save end it', () => {
    const { edits, set } = table();
    set('quantity', '5');
    set('quantity', '6');
    edits.rebase([{ ...ROW, version: 3, quantity: '9' }]);
    const conflicts = () => [...edits.stateOf(ROW).conflicts];
    edits.undo();
    expect([edits.stateOf(ROW).valueOf('quantity'), conflicts()]).toEqual(['5', ['quantity']]);
    set('quantity', '7');
    expect(conflicts()).toEqual(['quantity']);
    edits.setTogether(() => [{ row: ROW, column: 'quantity', value: '8' }, { row: ROW, column: 'name', value: 'New' }]);
    expect(conflicts()).toEqual(['quantity']);
    set('quantity', '9');
    expect([conflicts(), edits.changeCount.value]).toEqual([[], 1]);
    edits.undo();
    expect(conflicts(), 'back with the value').toEqual(['quantity']);
    edits.rebase([{ ...ROW, version: 4, quantity: '1' }]);
    expect(conflicts(), 'they took theirs back after the user had gone on over it (D43 f)').toEqual(['quantity']);
    edits.rebase([{ ...ROW, version: 5, quantity: '9' }]);
    edits.accept([{ ...ROW, version: 6, quantity: '8', name: 'New' }]);
    set('quantity', '2');
    expect(conflicts()).toEqual([]);
  });

  it('W06.4: a value of someone else that an undo brings an older one over is a conflict, though the row had no change left', () => {
    const { edits, set } = table();
    set('quantity', '5');
    set('quantity', '1'); // as loaded
    edits.rebase([{ ...ROW, version: 2, quantity: '9' }]);
    edits.undo();
    expect([edits.stateOf(ROW).valueOf('quantity'), [...edits.stateOf(ROW).conflicts]]).toEqual(['5', ['quantity']]);
  });

  it('W06.4: the same when the list brought the newer state', () => {
    const { edits, set } = table();
    set('quantity', '5');
    set('quantity', '1'); // as loaded
    const reloaded = { ...ROW, version: 2, quantity: '9' };
    set('name', 'New', reloaded);
    expect(edits.stateOf(reloaded).conflicts.size).toBe(0);
    edits.undo();
    edits.undo();
    expect([edits.stateOf(reloaded).valueOf('quantity'), [...edits.stateOf(reloaded).conflicts]]).toEqual(['5', ['quantity']]);
  });

  /** The row as the other user saves it, one version after the other. */
  const theirs = (version: number, quantity: string) => ({ ...ROW, version, quantity });

  it('W06.4: an input is compared with the value it was made against, not with that of an earlier one taken back', () => {
    const { edits, set } = table();
    const conflicts = () => [...edits.stateOf(ROW).conflicts];
    set('quantity', '2');
    edits.undo();
    const reloaded = theirs(1, '3');
    set('quantity', '4', reloaded);
    expect([conflicts(), edits.conflictCount.value], 'made against their value').toEqual([[], 0]);
    edits.rebase([theirs(2, '1')]);
    expect([edits.stateOf(ROW).valueOf('quantity'), conflicts()], 'the first value again, saved by them').toEqual(['4', ['quantity']]);
    expect(edits.conflictCount.value).toBe(1);
  });

  it('W06.4: a value taken over from someone else is what the next input is compared with; an undo brings the old one back', () => {
    const { edits, set } = table();
    const conflicts = () => [...edits.stateOf(ROW).conflicts];
    set('quantity', '2');
    edits.rebase([theirs(1, '3')]);
    expect(conflicts()).toEqual(['quantity']);
    set('quantity', '3'); // taken over
    set('quantity', '4');
    expect(conflicts()).toEqual([]);
    edits.rebase([theirs(2, '1')]);
    expect(conflicts()).toEqual(['quantity']);
    edits.undo();
    expect(edits.stateOf(ROW).changes.size, 'taken over: it follows them').toBe(0);
    edits.undo();
    expect([edits.stateOf(ROW).valueOf('quantity'), conflicts()], '2 was entered over a 1, but this one they saved after the 3 (D43 f)')
      .toEqual(['2', ['quantity']]);
  });

  it('W06.4: input that goes on keeps what it began against, and an input beside it has its own', () => {
    const { edits, set } = table();
    set('note', 'mine');
    edits.rebase([{ ...theirs(1, '3'), note: 'Theirs' }]);
    set('note', 'mine, too');
    set('quantity', '4');
    expect([...edits.stateOf(ROW).conflicts], 'the 3 was seen').toEqual(['note']);
    edits.rebase([theirs(2, '3')]);
    expect([...edits.stateOf(ROW).conflicts], 'they took their note back after the user had seen it (D43 f)').toEqual(['note']);
  });

  describe('a value of someone else that is again what it was at first (D43 f, D48)', () => {
    /** The user enters 5 over the 1; someone else saves 9, which the page shows as a conflict. */
    function afterTheirNine() {
      const page = table();
      page.set('quantity', '5');
      page.edits.rebase([theirs(1, '9')]);
      return { ...page, conflicts: () => [...page.edits.stateOf(ROW).conflicts] };
    }
    type Page = ReturnType<typeof afterTheirNine>;

    it.each<[string, (page: Page) => void, string]>([
      ['keeps the input', () => undefined, '5'],
      ['enters another value', ({ set }) => set('quantity', '7'), '7'],
      ['enters another value and takes it back', ({ edits, set }) => {
        set('quantity', '7');
        edits.undo();
      }, '5'],
      ['takes theirs and takes that back', ({ edits, set }) => {
        set('quantity', '9');
        edits.undo();
      }, '5'],
    ])('W06.4, D43 f: it is a conflict after the user %s', (_reaction, react, value) => {
      const page = afterTheirNine();
      expect(page.conflicts()).toEqual(['quantity']);
      react(page);
      page.edits.rebase([theirs(2, '1')]);
      expect([page.changes(), page.conflicts(), page.edits.conflictCount.value]).toEqual([{ quantity: value }, ['quantity'], 1]);
      page.set('quantity', '1'); // taken: what follows is made against it
      page.set('quantity', '6');
      expect(page.conflicts()).toEqual([]);
    });

    it('W06.4, D43 f: also when the first input comes back over it only by an undo', () => {
      const { edits, set, conflicts } = afterTheirNine();
      set('quantity', '9');
      edits.rebase([theirs(2, '1')]);
      expect(edits.changeCount.value).toBe(0);
      edits.undo();
      expect([edits.stateOf(ROW).valueOf('quantity'), conflicts()]).toEqual(['5', ['quantity']]);
    });

    it('W06.4, D43 f: also for an earlier input that an undo brings back afterwards', () => {
      const { edits, set } = table();
      set('quantity', '5');
      set('quantity', '7');
      edits.rebase([theirs(1, '9')]);
      edits.rebase([theirs(2, '1')]);
      edits.undo();
      expect([edits.stateOf(ROW).valueOf('quantity'), [...edits.stateOf(ROW).conflicts]]).toEqual(['5', ['quantity']]);
    });

    it('W06.4, D43 f: also when their value came while the editor of the cell was open', () => {
      const { edits } = table();
      edits.rebase([theirs(1, '9')]);
      edits.set([{ row: theirs(1, '9'), column: 'quantity', value: '5', seen: ROW }]);
      expect([...edits.stateOf(ROW).conflicts]).toEqual(['quantity']);
      edits.rebase([theirs(2, '1')]);
      expect([...edits.stateOf(ROW).conflicts]).toEqual(['quantity']);
    });

    it('W06.4, D43 f, D35: also in a cell that a change of the user empties', () => {
      const { edits, set } = table();
      set('active', false);
      edits.rebase([theirs(1, '9')]);
      edits.rebase([theirs(2, '1')]);
      expect([...edits.stateOf(ROW).conflicts]).toEqual(['quantity']);
    });

    it('W06.4, D43 f, D35: input that was ruled out while the row was saved starts from the state saved', () => {
      const { edits, set, conflicts } = afterTheirNine();
      const inactive = { ...ROW, version: 2, active: false, quantity: '' };
      set('note', 'mine');
      edits.rebase([inactive]);
      const saved = { ...inactive, version: 3, note: 'mine' };
      edits.accept([saved]);
      edits.rebase([{ ...saved, version: 4, active: true }]);
      expect([edits.stateOf(ROW).valueOf('quantity'), conflicts()], 'empty, as saved').toEqual(['5', []]);
    });
  });

  it('W06.4, D35: what a change empties is compared with what the row showed when that change was made', () => {
    const { edits, set } = table();
    set('note', 'mine');
    edits.rebase([theirs(1, '3')]);
    set('active', false);
    expect([...edits.stateOf(ROW).conflicts], 'the 3 was seen').toEqual([]);
    edits.rebase([theirs(2, '1')]);
    expect([...edits.stateOf(ROW).conflicts]).toEqual(['quantity']);
  });

  it('W06.4: a value typed as it once was is input like any other: no later change of someone else takes it away', () => {
    const { edits, set, changes } = table();
    set('quantity', '2');
    edits.rebase([theirs(1, '3')]);
    set('quantity', '1');
    edits.rebase([theirs(2, '5')]);
    expect([changes(), [...edits.stateOf(ROW).conflicts]]).toEqual([{ quantity: '1' }, ['quantity']]);
  });

  it('W06.2, FM-P-7: cells that rule each other out are not read for ever: they end as unreadable', () => {
    const { edits } = table();
    const rows = Array.from({ length: 20 }, (_, index) => demoRow(index + 1));
    const holds = (row: DemoRow) => edits.stateOf(row).valueOf('category') === '2';
    let readings = 0;
    edits.setTogether(() => {
      readings += 1;
      const taken = rows.filter(holds);
      return rows.map((row) => ({ row, column: 'category',
        value: taken.some(({ id }) => id !== row.id) ? { invalid: 'Drinks' } : '2' }));
    });
    expect(rows.filter(holds)).toEqual([]);
    expect(readings).toBeLessThan(10);
  });

  it('W06.4, D35: a value of someone else that a change of the user empties is a conflict', () => {
    const { edits, set, changes } = table();
    const empty = { ...ROW, quantity: '' };
    edits.set([{ row: empty, column: 'active', value: false }]);
    expect(changes(empty)).toEqual({ active: false });
    expect(edits.rebase([{ ...empty, version: 1, quantity: '9', name: 'Theirs' }]), 'only the name shows theirs')
      .toEqual([{ row: 1, column: 'name' }]);
    expect([changes(empty), [...edits.stateOf(empty).conflicts]]).toEqual([{ quantity: '', active: false }, ['quantity']]);
    set('active', true, empty);
    expect([changes(empty), edits.stateOf(empty).valueOf('quantity')]).toEqual([{}, '9']);
  });

  it('W06.4, D35: input that a value of someone else rules out is named, not sent, until it is dismissed', () => {
    const { edits, set, changes } = table();
    const lost = () => Object.fromEntries(edits.stateOf(ROW).lost);
    const five = { quantity: { value: '5', causes: ['active'] } };
    set('quantity', '3');
    set('quantity', '5');
    expect(lost()).toEqual({});
    edits.rebase([{ ...ROW, version: 1, active: false, quantity: '', note: 'Theirs' }]);
    expect([changes(), lost(), edits.changed.value.length, edits.withInput.value.length, edits.lostCount.value])
      .toEqual([{}, five, 0, 1, 1]);
    edits.undo();
    expect(lost(), 'an older entry comes back the same way').toEqual({ quantity: { value: '3', causes: ['active'] } });
    set('active', true);
    expect([changes(), lost()]).toEqual([{ quantity: '3', active: true }, {}]);
    edits.undo();
    const newer = { ...ROW, version: 2, active: false, quantity: '' };
    set('note', 'mine', newer);
    expect([changes(newer), lost()], 'an entry beside it, in a newer list').toEqual([{ note: 'mine' }, { quantity: { value: '3', causes: ['active'] } }]);
    edits.undo();
    edits.dismiss({ row: 1, column: 'quantity' });
    expect([lost(), edits.withInput.value]).toEqual([{}, []]);
    edits.undo();
    expect(Object.keys(lost()), 'dismissed by mistake').toEqual(['quantity']);
    edits.discard();
    expect(edits.lostCount.value).toBe(0);
  });

  it('W06.4, D35: it outlives a save of the row and is an open change again once it is possible', () => {
    const { edits, set, changes } = table();
    const theirs = { ...ROW, version: 1, active: false, quantity: '' };
    set('quantity', '5');
    set('note', 'mine');
    edits.rebase([theirs]);
    expect(changes()).toEqual({ note: 'mine' });
    const saved = { ...theirs, version: 2, note: 'mine' };
    edits.accept([saved]);
    expect([changes(saved), [...edits.stateOf(saved).lost.keys()]]).toEqual([{}, ['quantity']]);
    expect(edits.stateOf({ ...saved, version: 9 }).lost.size, 'a newer list does not drop it').toBe(1);
    edits.accept([{ ...saved, version: 3 }]);
    expect(edits.stateOf(saved).lost.get('quantity')).toEqual({ value: '5', causes: ['active'] });
    edits.rebase([{ ...saved, version: 4, active: true, quantity: '1' }]);
    expect([changes(saved), edits.lostCount.value]).toEqual([{ quantity: '5' }, 0]);
  });

  it('W06.4: input the user ruled out is no loss; taking that back over their value names it', () => {
    const { edits, set, changes } = table();
    set('quantity', '5');
    set('active', false);
    edits.rebase([{ ...ROW, version: 1, active: false, quantity: '' }]);
    expect([changes(), edits.lostCount.value]).toEqual([{}, 0]);
    edits.undo();
    expect([...edits.stateOf(ROW).lost.keys()]).toEqual(['quantity']);
  });

  it('W06.4: an entry others agreed with is done; what depends on it is named when they change again', () => {
    const { edits, changes } = table();
    const inactive = { ...ROW, active: false, quantity: '' };
    edits.set([{ row: inactive, column: 'active', value: true }, { row: inactive, column: 'quantity', value: '5' }]);
    edits.rebase([{ ...inactive, version: 1, active: true }]);
    expect(changes(inactive)).toEqual({ quantity: '5' });
    edits.rebase([{ ...inactive, version: 2 }]);
    expect([changes(inactive), [...edits.stateOf(inactive).lost.keys()]], 'the value agreed on is theirs since; what it ruled in is named')
      .toEqual([{}, ['quantity']]);
  });

  it('W06.4: a value both users agreed on never comes back by itself, and is what the next input is compared with', () => {
    const { edits, set, changes } = table();
    set('quantity', '20');
    set('note', 'mine');
    edits.rebase([{ ...ROW, version: 1, quantity: '20' }]);
    edits.rebase([{ ...ROW, version: 2 }]);
    expect(changes()).toEqual({ note: 'mine' });
    edits.rebase([{ ...ROW, version: 3, quantity: '20' }]);
    set('quantity', '40');
    edits.rebase([{ ...ROW, version: 4 }]);
    expect([changes(), [...edits.stateOf(ROW).conflicts]], 'made against the 20').toEqual([{ quantity: '40', note: 'mine' }, ['quantity']]);
  });

  it('W06.4: an undo brings no value back that others have saved as well', () => {
    const { edits, set, changes } = table();
    set('quantity', '20');
    set('quantity', '30');
    set('note', 'mine');
    edits.rebase([{ ...ROW, version: 1, quantity: '20' }]);
    edits.undo();
    edits.undo(); // back to the 20, which is theirs now
    edits.rebase([{ ...ROW, version: 2 }]);
    expect(changes()).toEqual({});
  });

  it('W06.4: input is compared with what the cell showed when its editor opened, whatever was read meanwhile', () => {
    const { edits } = table();
    const theirs = { ...ROW, version: 1, quantity: '30' };
    edits.set([{ row: theirs, column: 'quantity', value: '40', seen: ROW }]);
    expect([...edits.stateOf(theirs).conflicts]).toEqual(['quantity']);
    edits.set([{ row: theirs, column: 'quantity', value: '30', seen: ROW }]);
    expect(edits.changeCount.value).toBe(0);
    const inactive = { ...ROW, version: 2, active: false, quantity: '' };
    expect(edits.set([{ row: inactive, column: 'quantity', value: '5', seen: ROW }])).toEqual({ blocked: 0 });
    expect(edits.stateOf(inactive).lost.get('quantity'), 'ruled out meanwhile: named, not dropped').toEqual({ value: '5', causes: ['active'] });
  });

  it('W06.4: after a save without an answer, a cell that does not hold the value sent is a conflict whatever it holds', () => {
    const { edits, set } = table();
    const conflicts = () => [...edits.stateOf(ROW).conflicts];
    set('quantity', '15');
    set('quantity', '20');
    set('note', 'mine');
    edits.unanswered(edits.changed.value);
    set('name', 'Later'); // not sent
    edits.rebase([{ ...ROW, version: 0 }]);
    expect(conflicts(), 'the state that was sent').toEqual([]);
    edits.rebase([{ ...ROW, version: 2, note: 'mine' }]);
    expect(conflicts()).toEqual(['quantity']);
    edits.undo();
    edits.undo();
    edits.undo();
    expect(conflicts(), 'also for an older value').toEqual(['quantity']);
    expect([...edits.stateOf(ROW).doubts]).toEqual(['quantity']);
    set('quantity', '1'); // theirs is taken: what follows is made against it
    set('quantity', '7');
    expect(conflicts()).toEqual([]);
  });

  it('W06.4: only a value the user has neither seen nor sent is said to be of someone else', () => {
    const { edits, set } = table();
    const state = () => [[...edits.stateOf(ROW).conflicts], [...edits.stateOf(ROW).doubts]];
    const read = (version: number, quantity: string) => edits.rebase([{ ...ROW, version, quantity }]);
    set('quantity', '20');
    edits.unanswered(edits.changed.value);
    set('quantity', '30');
    edits.unanswered(edits.changed.value);
    set('quantity', '40');
    read(1, '20');
    expect([state(), edits.doubtCount.value], 'the first save did arrive').toEqual([[['quantity'], ['quantity']], 1]);
    read(2, '1');
    expect(state(), 'as it was before').toEqual([['quantity'], ['quantity']]);
    read(3, '50');
    expect([state(), edits.doubtCount.value], 'nobody here entered that').toEqual([[['quantity'], []], 0]);
  });

  it('W06.4, D35: a cell emptied by an input without an answer: its own value is not said to be of someone else', () => {
    const { edits, set } = table();
    set('active', false);
    edits.unanswered(edits.changed.value);
    edits.rebase([{ ...ROW, version: 1, note: 'theirs' }]);
    expect([...edits.stateOf(ROW).doubts].sort()).toEqual(['active', 'quantity']);
    edits.rebase([{ ...ROW, version: 2, quantity: '9' }]);
    expect([[...edits.stateOf(ROW).conflicts].sort(), [...edits.stateOf(ROW).doubts]]).toEqual([['active', 'quantity'], ['active']]);
  });

  it('W06.4: a cell somebody else has changed as well as a save without an answer may have is called theirs', () => {
    const { edits, set } = table();
    set('quantity', '20');
    edits.unanswered(edits.changed.value);
    set('quantity', '30');
    set('active', false); // not sent: what empties the cell has not seen the 20, the 30 may stand on it
    edits.rebase([{ ...ROW, version: 1, quantity: '20' }]);
    expect([...edits.stateOf(ROW).conflicts]).toEqual(['quantity']);
    expect([...edits.stateOf(ROW).doubts]).toEqual([]);
  });

  it('W06.4: a second save without an answer, after the row was read, leaves the first one possible', () => {
    const { edits, set } = table();
    set('quantity', '20');
    edits.unanswered(edits.changed.value);
    edits.rebase([{ ...ROW, version: 1, note: 'theirs' }]);
    set('quantity', '30');
    edits.unanswered(edits.changed.value);
    edits.rebase([{ ...ROW, version: 2, quantity: '20', note: 'theirs' }]); // the first one arrived late
    expect([[...edits.stateOf(ROW).conflicts], [...edits.stateOf(ROW).doubts]]).toEqual([['quantity'], ['quantity']]);
  });

  it('W06.4, D48: discarding the input does not forget what a save without an answer sent', () => {
    const { edits, set } = table();
    const state = () => [[...edits.stateOf(ROW).conflicts], [...edits.stateOf(ROW).doubts]];
    const loseAndDiscard = (value: string) => {
      set('quantity', value);
      edits.unanswered(edits.changed.value);
      edits.discard();
    };
    loseAndDiscard('20');
    loseAndDiscard('25');
    set('quantity', '30');
    expect(edits.isUnanswered(1)).toBe(true);
    expect(edits.mayBeOwnSave({ ...ROW, version: 1, quantity: '20' })).toBe(true);
    edits.rebase([{ ...ROW, version: 1, quantity: '20' }]);
    expect(state(), 'the first of two').toEqual([['quantity'], ['quantity']]);
    edits.rebase([{ ...ROW, version: 2, quantity: '50' }]);
    expect(state(), 'nobody here entered that').toEqual([['quantity'], []]);
  });

  it('W06.4, D48: a save without an answer is settled by the newest state read, with input and without', () => {
    const { edits, set } = table();
    set('quantity', '20');
    edits.unanswered(edits.changed.value);
    edits.rebase([{ ...ROW, version: 0 }]);
    expect(edits.isUnanswered(1), 'the state it was sent for').toBe(true);
    edits.discard();
    edits.rebase([{ ...ROW, version: 0 }]);
    expect(edits.isUnanswered(1), 'the same without input').toBe(true);
    edits.rebase([{ ...ROW, version: 1, note: 'theirs' }]);
    expect(edits.isUnanswered(1), 'a newer one without input').toBe(false);
  });

  it.each(['by the list', 'by the page'])('W06.4, D48: after discarding, a newer state read %s settles what was sent', (how) => {
    const { edits, set } = table();
    set('quantity', '20');
    edits.unanswered(edits.changed.value);
    edits.discard();
    const read = { ...ROW, version: 1, quantity: '22' };
    if (how === 'by the page') {
      edits.rebase([read]);
    }
    set('quantity', '30', read);
    expect(edits.isUnanswered(1)).toBe(false);
    edits.unanswered(edits.changed.value); // only this one is open now
    set('quantity', '40', read);
    expect(edits.mayBeOwnSave({ ...read, version: 2, quantity: '30' })).toBe(true);
    expect(edits.mayBeOwnSave({ ...read, version: 2, quantity: '20' })).toBe(false);
    edits.rebase([{ ...read, version: 2, quantity: '20' }]);
    expect([[...edits.stateOf(ROW).conflicts], [...edits.stateOf(ROW).doubts]]).toEqual([['quantity'], []]);
  });

  it('W06.4, D48: whether a newer state may be the work of saves without an answer alone', () => {
    const { edits, set } = table();
    const read = (values: Partial<DemoRow>) => ({ ...ROW, version: 1, ...values });
    set('quantity', '20');
    expect(edits.mayBeOwnSave(read({ quantity: '20' })), 'nothing was lost').toBe(false);
    edits.unanswered(edits.changed.value);
    set('quantity', '30');
    expect(edits.isUnanswered(1)).toBe(true);
    expect(edits.mayBeOwnSave(read({ quantity: '20' }))).toBe(true);
    expect(edits.mayBeOwnSave(read({ quantity: '21' }))).toBe(false);
    expect(edits.mayBeOwnSave(read({ quantity: '20', note: 'theirs' }))).toBe(false);
    expect(edits.mayBeOwnSave(demoRow(2, { version: 1 })), 'another row').toBe(false);
    edits.rebase([read({ quantity: '20' })]);
    expect(edits.isUnanswered(1), 'read since').toBe(false);
    expect(edits.mayBeOwnSave(read({ version: 2, quantity: '1' })), 'as it was before').toBe(true);
    edits.accept([read({ version: 2, quantity: '30' })]);
    set('quantity', '40', read({ version: 2, quantity: '30' }));
    expect(edits.mayBeOwnSave(read({ version: 3, quantity: '20' })), 'answered since').toBe(false);
  });

  it('W06.4, D48: input ruled out by what a save without an answer had sent is counted apart, also after another save', () => {
    const { edits, set } = table();
    set('active', false);
    edits.unanswered(edits.changed.value);
    set('active', true);
    set('quantity', '5');
    const saved = { ...ROW, version: 1, active: false, quantity: '' };
    edits.rebase([saved]);
    expect([edits.lostCount.value, edits.lostDoubtCount.value]).toEqual([1, 1]);
    set('note', 'mine', saved);
    edits.accept([{ ...saved, version: 2, note: 'mine' }]);
    expect([edits.lostCount.value, edits.lostDoubtCount.value]).toEqual([1, 1]);
    const other = table();
    other.set('quantity', '5');
    other.edits.rebase([saved]);
    expect([other.edits.lostCount.value, other.edits.lostDoubtCount.value], 'nothing was lost').toEqual([1, 0]);
  });

  it('W06.4: an answered save leaves no doubt behind', () => {
    const { edits, set } = table();
    set('quantity', '20');
    edits.unanswered(edits.changed.value);
    edits.accept([{ ...ROW, version: 1, quantity: '20' }]);
    set('quantity', '30');
    edits.rebase([{ ...ROW, version: 2, quantity: '20' }]);
    expect(edits.conflictCount.value).toBe(0);
  });

  it('W06.4, D35: a cell the user empties is a conflict by the input it had itself, or by the one that empties it', () => {
    const own = table();
    own.set('quantity', '20');
    own.set('note', 'mine');
    own.edits.rebase([{ ...ROW, version: 1, quantity: '30' }]);
    own.set('active', false); // made against the 30, the 20 was not
    expect([own.changes(), [...own.edits.stateOf(ROW).conflicts]]).toEqual([{ quantity: '', note: 'mine', active: false }, ['quantity']]);
    const cause = table();
    cause.set('active', false);
    cause.edits.rebase([{ ...ROW, version: 1, quantity: '30' }]);
    expect([...cause.edits.stateOf(ROW).conflicts]).toEqual(['quantity']);
  });

  it('W06.4: the newest state counts, whether the list has it or the last answer', () => {
    const { edits, set } = table();
    set('quantity', '5');
    edits.accept([{ ...ROW, version: 1, quantity: '5' }]);
    expect(edits.stateOf(ROW).valueOf('quantity'), 'the list is older').toBe('5');
    const reloaded = { ...ROW, version: 2, quantity: '7' };
    expect(edits.stateOf(reloaded).valueOf('quantity'), 'the list is newer').toBe('7');
    set('name', 'New', reloaded);
    expect(edits.changed.value[0]?.row).toBe(reloaded);
  });

  it('W06.4: input that was taken back does not hold on to the state it was made on', () => {
    const { edits, set } = table();
    set('quantity', '5');
    set('quantity', '1'); // as loaded
    const reloaded = { ...ROW, version: 2, quantity: '7' };
    set('name', 'New', reloaded);
    expect(edits.changed.value[0]?.row.version).toBe(2);
    expect(Object.fromEntries(edits.stateOf(reloaded).changes)).toEqual({ name: 'New' });
  });

  it('W06.4: a deleted row keeps its changes until they are dropped; discard drops everything', () => {
    const { edits, set } = table();
    set('quantity', '5');
    edits.markGone([1, 99]);
    expect(edits.stateOf(ROW).gone).toBe(true);
    edits.drop(1);
    expect([edits.changeCount.value, edits.canUndo.value]).toEqual([0, false]);
    set('quantity', '5');
    edits.discard();
    expect([edits.changeCount.value, edits.canUndo.value]).toEqual([0, false]);
  });

  it('W06.6: a column that can only be read takes no input; what others change in it is no conflict', () => {
    const columns = DEMO_COLUMNS.map((column) => (column.key === 'quantity' ? { ...column, readonly: true } : column));
    const edits = useGridEdits<DemoRow>({ columns, rowKey: ({ id }) => id, versionOf: ({ version }) => version,
      rules: () => DEMO_RULES, valuesOf: () => undefined });
    expect(edits.set([{ row: ROW, column: 'quantity', value: '9' }, { row: ROW, column: 'note', value: 'New' }])).toEqual({ blocked: 1 });
    expect(Object.fromEntries(edits.stateOf(ROW).changes)).toEqual({ note: 'New' });
    expect(edits.rebase([{ ...ROW, version: 1, quantity: '7' }])).toEqual([{ row: 1, column: 'quantity' }]);
    expect([edits.conflictCount.value, edits.lostCount.value, edits.changeCount.value]).toEqual([0, 0, 1]);
  });

  it('W06.4, W06.6: a lost save is told from the work of others also by the columns that can only be read', () => {
    const columns = DEMO_COLUMNS.map((column) => (column.key === 'quantity' ? { ...column, readonly: true } : column));
    const edits = useGridEdits<DemoRow>({ columns, rowKey: ({ id }) => id, versionOf: ({ version }) => version,
      rules: () => DEMO_RULES, valuesOf: () => undefined });
    edits.set([{ row: ROW, column: 'note', value: 'New' }]);
    edits.unanswered(edits.changed.value);
    expect(edits.mayBeOwnSave({ ...ROW, version: 1, note: 'New' })).toBe(true);
    expect(edits.mayBeOwnSave({ ...ROW, version: 1, note: 'New', quantity: '3' }), 'somebody took some').toBe(false);
  });

  it('D51, W00.8: input follows what the user changed in another way, also input an undo brings back; what others did stays theirs', () => {
    const { edits, set, changes } = table();
    set('note', 'mine');
    set('quantity', '5');
    set('quantity', '6');
    edits.follow([{ ...ROW, version: 1, quantity: '9' }]);
    expect(changes()).toEqual({ note: 'mine', quantity: '6' });
    expect(edits.conflictCount.value).toBe(0);
    edits.undo();
    expect([changes(), edits.conflictCount.value]).toEqual([{ note: 'mine', quantity: '5' }, 0]);
    edits.rebase([{ ...ROW, version: 2, quantity: '9', note: 'theirs' }]);
    expect([...edits.stateOf(ROW).conflicts]).toEqual(['note']);
    edits.follow([{ ...ROW, version: 3, quantity: '5', note: 'theirs' }]); // what was entered is there now
    expect([changes(), [...edits.stateOf(ROW).conflicts]]).toEqual([{ note: 'mine' }, ['note']]);
    edits.follow([{ ...ROW, version: 2, quantity: '1' }]); // older than what is known
    expect(edits.rowOf(1)).toMatchObject({ version: 3 });
  });

  it('W06.6: what is no date is marked with an example in the language, and never a change to send', () => {
    const due = { key: 'due', label: textKey('web.demo.name'), type: 'date' as const, width: 8, read: () => '' };
    const edits = useGridEdits<DemoRow>({ columns: [due], rowKey: ({ id }) => id, versionOf: ({ version }) => version,
      rules: () => ({}), valuesOf: () => undefined });
    edits.set([{ row: ROW, column: 'due', value: { invalid: 'soon' } }]);
    expect(edits.stateOf(ROW).invalid).toBe(true);
    expect(edits.stateOf(ROW).errors.get('due')).toEqual([{ code: 'NOT_A_DATE', key: 'web.grid.notADate',
      args: ['soon', { date: '2026-12-31' }] }]);
    edits.set([{ row: ROW, column: 'due', value: { invalid: '01/01/1899', outOfRange: true } }]);
    expect(edits.stateOf(ROW).errors.get('due')).toEqual([{ code: 'DATE_OUT_OF_RANGE', key: 'web.grid.dateOutOfRange',
      args: ['01/01/1899', { date: '1900-01-01' }, { date: '9999-12-31' }] }]);
  });
});
