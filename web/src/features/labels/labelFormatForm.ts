import type { LabelFormatCreateRequest } from '@/api';
import { decimal, maxLength, positive, required, wholeNumber, type FormRules, type Validator } from '@/shared/form';
import { fromApiNumber, toApiNumber } from '@/shared/format';
import { textKey } from '@/shared/i18n';
import {
  COLUMNS, FONT_SIZE, MEASURE_FRACTION_DIGITS, MEASURE_INTEGER_DIGITS, MIN_CODE_SIZE, NAME_MAX_LENGTH, ROWS, SHEET_SIDE,
} from './limits';
import type { LabelFormat } from './labelsApi';

/** The numbers of a format; the form edits each as a canonical decimal. */
const NUMBERS = ['pageWidth', 'pageHeight', 'marginTop', 'marginLeft', 'columns', 'rows', 'gapHorizontal', 'gapVertical',
  'labelWidth', 'labelHeight', 'qrSize', 'textLines', 'fontSize'] as const;
export type FormatNumber = (typeof NUMBERS)[number];

/** W27.5: the values of a label format as its form edits them (dialog and panel). */
export interface LabelFormatForm extends Record<FormatNumber, string> {
  name: string;
  layout: LabelFormat['layout'];
  showBorder: boolean;
  active: boolean;
}

/** An A4 sheet; what depends on the labels bought is left to the user. */
export const NEW_FORMAT: LabelFormatForm = {
  name: '', pageWidth: '210', pageHeight: '297', marginTop: '0', marginLeft: '0', columns: '', rows: '',
  gapHorizontal: '0', gapVertical: '0', labelWidth: '', labelHeight: '', qrSize: '20', textLines: '2', fontSize: '7',
  layout: 'TEXT_BELOW', showBorder: false, active: true,
};

const measure = (range: { min?: number; max?: number } = {}): Validator[] => [required(),
  decimal({ fractionDigits: MEASURE_FRACTION_DIGITS, integerDigits: MEASURE_INTEGER_DIGITS, ...range })];
const labelSide = [...measure(), positive(textKey('web.labels.formats.sidePositive'))];

/** Each field by itself; whether all of it fits on the sheet is checked by the server, which names the field (FM-QR-6). */
export const FORMAT_RULES: FormRules = {
  name: [required(), maxLength(NAME_MAX_LENGTH)],
  pageWidth: measure(SHEET_SIDE), pageHeight: measure(SHEET_SIDE),
  marginTop: measure({ min: 0 }), marginLeft: measure({ min: 0 }),
  columns: [required(), wholeNumber(COLUMNS)], rows: [required(), wholeNumber(ROWS)],
  gapHorizontal: measure({ min: 0 }), gapVertical: measure({ min: 0 }),
  labelWidth: labelSide, labelHeight: labelSide,
  qrSize: measure({ min: MIN_CODE_SIZE }), fontSize: measure(FONT_SIZE),
};

export function formatValues(format: LabelFormat): LabelFormatForm {
  const numbers = Object.fromEntries(NUMBERS.map((field) => [field, fromApiNumber(format[field])])) as
    Record<FormatNumber, string>;
  const { name, layout, showBorder, active } = format;
  return { ...numbers, name, layout, showBorder, active };
}

/** The request of the values, checked by the rules. */
export function formatBody(values: LabelFormatForm): LabelFormatCreateRequest {
  const numbers = Object.fromEntries(NUMBERS.map((field) => [field, toApiNumber(values[field])])) as
    Record<FormatNumber, number>;
  const { layout, showBorder, active } = values;
  return { ...numbers, name: values.name.trim(), layout, showBorder, active };
}
