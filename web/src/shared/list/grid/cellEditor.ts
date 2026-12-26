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
  /** Where its row stands: another number, and what it unfolds must move. */
  place?: number | undefined;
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
 * How the input is kept: `confirmed` by a key or a chosen option, `left` by going elsewhere, `interrupted` when the
 * editor was taken from the user (its row left the page, the window lost the focus).
 */
export type CellEnding = 'confirmed' | 'left' | 'interrupted';

/**
 * How the editing of a cell ends, once: Enter and Tab keep the value and move on, Escape drops it, and any other end
 * keeps it as well, so that no input is lost; the table says what it cannot take because the row has left the page.
 */
export function useCellEditor(field: Readonly<Ref<HTMLElement | null>>, value: (ending: CellEnding) => GridValue, emit: {
  (event: 'commit', value: GridValue, move: EditMove): void;
  (event: 'cancel'): void;
}): { commit: (move: EditMove) => void; onKeydown: (event: KeyboardEvent) => void; onFocusout: (event: FocusEvent) => void } {
  let ended = false;
  /** The mouse was pressed outside the editor since the last key: leaving it is the user's doing. */
  let pressed = false;
  const onPress = ({ target }: PointerEvent): void => {
    pressed = !(target instanceof Node && field.value?.contains(target));
  };

  function commit(move: EditMove, ending: CellEnding = 'confirmed'): void {
    if (!ended) {
      ended = true;
      emit('commit', value(ending), move);
    }
  }

  onMounted(() => {
    field.value?.focus();
    window.addEventListener('pointerdown', onPress, true);
  });
  onBeforeUnmount(() => {
    window.removeEventListener('pointerdown', onPress, true);
    commit('none', 'interrupted');
  });

  return {
    commit,
    onKeydown(event) {
      event.stopPropagation(); // the keys of the table are for the cells that are not edited
      pressed = false;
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
        commit('none', relatedTarget !== null || pressed ? 'left' : 'interrupted');
      }
    },
  };
}
