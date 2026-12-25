import { onBeforeUnmount, onMounted, type Ref } from 'vue';
import type { CellLanguage } from './cellText';
import type { GridColumn, GridValue } from './columns';
import type { EditMove } from './editableTable';
import type { RowState } from './edits';

/** What every editor of a cell gets. */
export interface CellEditorProps<Row> {
  id: string;
  /** Names the field for screen readers: "<column>, <row>". */
  label: string;
  column: GridColumn<Row>;
  state: RowState<Row>;
  language: CellLanguage;
  /** The character that opened the editor; it replaces the value. */
  typed?: string | undefined;
}

export interface CellEditorEvents {
  commit: [value: GridValue, move: EditMove];
  cancel: [];
}

/** W06.2: the keys that end the editing of a cell, and where the focus goes from there. */
function endingMove(event: KeyboardEvent): EditMove | undefined {
  if (event.key === 'Enter') {
    return event.shiftKey ? 'up' : 'down';
  }
  if (event.key === 'Tab') {
    return event.shiftKey ? 'previous' : 'next';
  }
  return undefined;
}

/**
 * How the editing of a cell ends, once: Enter and Tab keep the value and move on, Escape drops it, and leaving the
 * editor any other way (a click elsewhere, the row leaving the page) keeps it, so that no input is lost.
 */
export function useCellEditor(field: Readonly<Ref<HTMLElement | null>>, value: () => GridValue, emit: {
  (event: 'commit', value: GridValue, move: EditMove): void;
  (event: 'cancel'): void;
}): { commit: (move: EditMove) => void; onKeydown: (event: KeyboardEvent) => void; onFocusout: (event: FocusEvent) => void } {
  let ended = false;

  function commit(move: EditMove): void {
    if (!ended) {
      ended = true;
      emit('commit', value(), move);
    }
  }

  onMounted(() => field.value?.focus());
  onBeforeUnmount(() => commit('none'));

  return {
    commit,
    onKeydown(event) {
      event.stopPropagation(); // the keys of the table are for the cells that are not edited
      if (event.isComposing || event.ctrlKey || event.metaKey || event.altKey) {
        return;
      }
      if (event.key === 'Escape') {
        event.preventDefault();
        ended = true;
        emit('cancel');
        return;
      }
      const move = endingMove(event);
      if (move !== undefined) {
        event.preventDefault();
        commit(move);
      }
    },
    onFocusout({ currentTarget, relatedTarget }) {
      if (!(relatedTarget instanceof Node && (currentTarget as HTMLElement).contains(relatedTarget))) {
        commit('none');
      }
    },
  };
}
