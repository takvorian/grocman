import { useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import type { LabelFormat } from './labelsApi';
import { MEASURE_FRACTION_DIGITS } from './limits';

/** The measures of a label format in words (W27.2, W27.5). */
export function useFormatText() {
  const { t } = useText();
  const format = useFormat();
  const measure = (value: number): string => format.number(value, MEASURE_FRACTION_DIGITS);
  const size = (width: number, height: number): string => t('web.labels.format.size', [measure(width), measure(height)]);
  return {
    sheet: ({ pageWidth, pageHeight }: LabelFormat) => size(pageWidth, pageHeight),
    division: ({ columns, rows }: LabelFormat) => t('web.labels.format.division', [format.number(columns),
      format.number(rows), format.number(columns * rows)]),
    label: ({ labelWidth, labelHeight }: LabelFormat) => size(labelWidth, labelHeight),
    margins: ({ marginLeft, marginTop }: LabelFormat) => t('web.labels.format.margins',
      [measure(marginLeft), measure(marginTop)]),
    gaps: ({ gapHorizontal, gapVertical }: LabelFormat) => t('web.labels.format.gaps',
      [measure(gapHorizontal), measure(gapVertical)]),
    code: ({ qrSize }: LabelFormat) => t('web.labels.format.millimetres', [measure(qrSize)]),
    text: ({ textLines, fontSize, layout }: LabelFormat) => t('web.labels.format.text',
      [format.number(textLines), measure(fontSize), t(enumKey('LabelLayout', layout))]),
  };
}
