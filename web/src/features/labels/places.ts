import type { LabelFormat, LabelSheet, PlacedLabel } from './labelsApi';

/** One label of the sheet of paper: where it is, and what becomes of it (W27.3). */
export interface Place {
  /** Counted from 1, row by row. */
  position: number;
  row: number;
  column: number;
  /** From the upper left corner of the sheet, in mm. */
  x: number;
  y: number;
  /** `skipped`: before the start position, used already; `free`: stays empty. */
  state: 'skipped' | 'label' | 'free';
  label?: PlacedLabel;
}

export const placesPerSheet = ({ columns, rows }: Pick<LabelFormat, 'columns' | 'rows'>): number => columns * rows;

/** The first sheet when nothing is to be printed yet: the start position can be chosen all the same. */
export function emptySheet(format: LabelFormat, start: number): LabelSheet {
  return { number: 1, skipped: start - 1, free: placesPerSheet(format) - start + 1, labels: [] };
}

/** Every place of a sheet, row by row (FM-QR-5: margins, sizes and gaps of the format). */
export function placesOf(format: LabelFormat, sheet: LabelSheet): Place[] {
  const labels = new Map(sheet.labels.map((label) => [label.position, label]));
  return Array.from({ length: placesPerSheet(format) }, (_none, index): Place => {
    const position = index + 1;
    const column = index % format.columns;
    const row = Math.floor(index / format.columns);
    const label = labels.get(position);
    return {
      position, row: row + 1, column: column + 1,
      x: format.marginLeft + column * (format.labelWidth + format.gapHorizontal),
      y: format.marginTop + row * (format.labelHeight + format.gapVertical),
      ...(label === undefined ? { state: position <= sheet.skipped ? 'skipped' as const : 'free' as const }
        : { state: 'label' as const, label }),
    };
  });
}

/** Neighbouring places with the same content, for the sheet in words. */
export interface PlaceRun {
  state: Place['state'];
  productId: number | undefined;
  from: number;
  to: number;
  label: PlacedLabel | undefined;
}

export function runsOf(places: readonly Place[]): PlaceRun[] {
  const runs: PlaceRun[] = [];
  for (const { state, position, label } of places) {
    const last = runs.at(-1);
    if (last?.state === state && last.productId === label?.productId) {
      last.to = position;
    } else {
      runs.push({ state, productId: label?.productId, from: position, to: position, label });
    }
  }
  return runs;
}
