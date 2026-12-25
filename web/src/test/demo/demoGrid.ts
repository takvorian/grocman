import { shallowRef } from 'vue';
import { decimal, required, type FormRules } from '@/shared/form';
import { textKey } from '@/shared/i18n';
import { gridColumns, type GridEdits, type GridOption } from '@/shared/list/grid';

/** Test support only: the rows of an editable table (W06) with every kind of column, without a server. */
export interface DemoRow {
  id: number;
  version: number;
  name: string;
  quantity: string;
  category: string;
  tags: readonly string[];
  note: string;
  active: boolean;
}

export const CATEGORIES: readonly GridOption[] = [
  { value: '1', label: 'Bread', aliases: ['Br'] }, { value: '2', label: 'Drinks' }, { value: '3', label: 'Dairy' },
];
export const TAGS: readonly GridOption[] = [
  { value: '7', label: 'Vegan', color: '#2e7d32' }, { value: '8', label: 'Organic' }, { value: '9', label: 'Salt, fine' },
];

export function demoRow(id: number, values: Partial<DemoRow> = {}): DemoRow {
  return { id, version: 0, name: `Item ${id}`, quantity: String(id), category: '1', tags: [], note: '', active: true,
    ...values };
}

const nameOf = (options: readonly GridOption[], id: string): string =>
  options.find(({ value }) => value === id)?.label ?? id;

export const DEMO_COLUMNS = gridColumns<DemoRow>()([
  { key: 'name', label: textKey('web.demo.name'), type: 'text', width: 10, sortField: 'name', hideable: false,
    unique: true, read: (row) => row.name },
  { key: 'quantity', label: textKey('web.demo.quantity'), type: 'decimal', fractionDigits: 4, width: 6,
    read: (row) => row.quantity,
    blocked: (read) => (read('active') === false ? { reason: textKey('web.demo.active'), clears: true } : undefined) },
  { key: 'category', label: textKey('web.demo.category'), type: 'choice', width: 8, none: textKey('web.list.all'),
    read: (row) => row.category, options: (row) => CATEGORIES.filter(({ value }) => row?.id !== 3 || value !== '2'),
    labelOf: (id) => nameOf(CATEGORIES, id) },
  { key: 'tags', label: textKey('web.demo.categories'), type: 'choices', width: 8, read: (row) => row.tags,
    options: () => TAGS, labelOf: (id) => nameOf(TAGS, id) },
  { key: 'active', label: textKey('web.demo.active'), type: 'boolean', width: 5, read: (row) => row.active },
  { key: 'note', label: textKey('web.demo.note'), type: 'text', multiline: true, width: 10, hiddenByDefault: true,
    read: (row) => row.note },
]);

export const DEMO_RULES: FormRules = { name: [required()], quantity: [decimal({ fractionDigits: 2, min: 0 })] };

/** The rows the table shows; a test sets them before it renders the page. */
export const demoRows = shallowRef<readonly DemoRow[]>([]);
/** What the next answers of the list wait for; a test sets it to hold them. */
export const demoAnswers: { gate?: Promise<void> | undefined } = {};
/** The changes of the table rendered last, for a test that plays the server. */
export const demoTable: { edits?: GridEdits<DemoRow> } = {};
