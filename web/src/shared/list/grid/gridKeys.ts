import type { FilterDefinitions } from '../filters';
import type { GridColumn } from './columns';
import { HEADER_ROW, SELECT_COLUMN, type CellPosition, type EditableTable } from './editableTable';

/** Rows Page Up and Page Down move by. */
const PAGE_ROWS = 10;
/** Farther than any table: `activate` takes the last place inside. */
const END = Number.MAX_SAFE_INTEGER;

function producesCharacter(event: KeyboardEvent): boolean {
  return event.key.length === 1 && ((!event.ctrlKey && !event.metaKey && !event.altKey)
    || event.getModifierState('AltGraph') || (event.ctrlKey && event.altKey)); // AltGr: "@" and "€" of many keyboards
}

/**
 * W06.2, Q-UX-1: the keys of an editable table while no cell is edited (the grid pattern of WAI-ARIA). Tab goes from
 * one editable cell to the next as in a spreadsheet; so that the keyboard is never caught in the table, Tab after
 * Escape leaves it, as it does behind the last cell and before the first.
 */
export function useGridKeys<Row, F extends FilterDefinitions, S extends string>(grid: EditableTable<Row, F, S>):
  (event: KeyboardEvent) => void {
  let leaving = false;

  function movedBy(event: KeyboardEvent, { row, column }: CellPosition): CellPosition | undefined {
    const wide = event.ctrlKey || event.metaKey;
    const places: Partial<Record<string, CellPosition>> = {
      ArrowUp: { row: wide ? 0 : row - 1, column },
      ArrowDown: { row: wide ? END : row + 1, column },
      ArrowLeft: { row, column: wide ? 1 : column - 1 },
      ArrowRight: { row, column: wide ? END : column + 1 },
      Home: { row: wide ? 0 : row, column: 1 },
      End: { row: wide ? END : row, column: END },
      PageUp: { row: Math.max(0, row - PAGE_ROWS), column },
      PageDown: { row: row + PAGE_ROWS, column },
    };
    return places[event.key];
  }

  /** Returns whether the key was used. */
  function editing(event: KeyboardEvent, column: GridColumn<Row, S> | undefined): boolean {
    if (event.key === 'F2') {
      grid.startEditing();
      return true;
    }
    if (event.key === 'Delete' || event.key === 'Backspace') {
      grid.clearCell();
      return true;
    }
    if (column === undefined || event.key.length !== 1) {
      if (event.key === 'Dead' || event.key === 'Process') {
        grid.startEditing(''); // the accent or the composition itself lands in the editor
      }
      return false;
    }
    if (event.key !== ' ') {
      if (column.type !== 'boolean') {
        grid.startEditing(event.key);
      }
    } else if (column.type === 'boolean') {
      grid.toggleBoolean();
    } else {
      grid.startEditing();
    }
    return true;
  }

  function handle(event: KeyboardEvent, place: CellPosition): boolean {
    const { row, column } = place;
    if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'z' && !event.shiftKey && !event.altKey) {
      void grid.undo();
      return true;
    }
    if (event.key === 'Tab') {
      const target = leaving || row === HEADER_ROW ? undefined
        : grid.editableBeside(place, event.shiftKey ? -1 : 1);
      if (target !== undefined) {
        void grid.activate(target);
      }
      return target !== undefined;
    }
    const target = event.altKey ? undefined : movedBy(event, place);
    if (target !== undefined) {
      void grid.activate(target);
      return true;
    }
    if (row === HEADER_ROW || ((event.ctrlKey || event.metaKey || event.altKey) && !producesCharacter(event))) {
      return false;
    }
    if (event.key === ' ' && event.shiftKey) {
      grid.selection.toggle(row);
      return true;
    }
    if (event.key === 'Enter') {
      void grid.activate({ row: Math.max(0, row + (event.shiftKey ? -1 : 1)), column });
      return true;
    }
    return column !== SELECT_COLUMN && editing(event, grid.columns.value[column - 1]);
  }

  return (event) => {
    const place = grid.chosen.value;
    const used = place !== undefined && handle(event, place);
    if (event.key !== 'Shift') {
      leaving = event.key === 'Escape';
    }
    if (used) {
      event.preventDefault();
    }
  };
}
