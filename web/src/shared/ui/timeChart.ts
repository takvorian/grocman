/**
 * W04.9: the geometry of `UiTimeChart` – scales, ticks, lines and markers – as plain calculations in the units of the
 * drawing (pixels), apart from how it is drawn.
 */

/** `regular` counts; `marked` counts and stands out (a special offer); `apart` is shown but belongs to no line. */
export type ChartPointKind = 'regular' | 'marked' | 'apart';

export interface ChartPoint {
  /** Unique among the points of the chart. */
  id: number;
  /** A calendar date, `YYYY-MM-DD`. */
  date: string;
  value: number;
  kind: ChartPointKind;
  /** What is said about it beside the pointer, line by line. */
  description: readonly string[];
}

export interface ChartSeries {
  key: string;
  label: string;
  /** Chooses the shape of the markers and the dashes of the line (`seriesStyle`): the same one always looks the same. */
  styleIndex: number;
  /** `#RRGGBB`; without it the line has a neutral colour. */
  color?: string | undefined;
  /** In the order of their dates. */
  points: readonly ChartPoint[];
}

export interface ChartArea {
  left: number;
  right: number;
  top: number;
  bottom: number;
}

export interface ChartPeriod {
  /** The first and the last day; `undefined`: that of the first and the last point. */
  from?: string | undefined;
  to?: string | undefined;
}

export interface PlacedPoint {
  point: ChartPoint;
  x: number;
  y: number;
}

export interface PlacedSeries {
  series: ChartSeries;
  /** `points` of an SVG `polyline`; `apart` points are not on it. */
  line: string;
  points: PlacedPoint[];
}

export interface ChartLayout {
  valueTicks: { value: number; y: number }[];
  dateTicks: { date: string; x: number }[];
  series: PlacedSeries[];
}

const MS_PER_DAY = 86_400_000;
const ISO_DATE_LENGTH = 10;
const MONTHS_PER_YEAR = 12;
const DAY_STEPS = [1, 2, 7, 14, 28] as const;
const MONTH_STEPS = [1, 2, 3, 6, 12, 24, 60, 120, 240, 600] as const;
const LONGEST_STEP_IN_MONTHS = 1200;
/** Up to this many days the ticks are days, then the first days of months. */
const LONGEST_SPAN_IN_DAYS = 62;
const NICE_STEPS = [1, 2, 5, 10] as const;
/** 0.0003 / 0.0001 is a little less than 3. */
const NOISE = 1e-9;
/** Far more than a value is shown with; the rest is the noise of the arithmetic. */
const TICK_DECIMALS = 8;
/** The free space above and below when all values are the same, as a share of the value. */
const FLAT_MARGIN = 0.1;

/** Days since 1970-01-01, without any time zone. */
export function dayNumber(date: string): number {
  return Date.parse(`${date}T00:00:00Z`) / MS_PER_DAY;
}

function dateOf(day: number): string {
  return new Date(day * MS_PER_DAY).toISOString().slice(0, ISO_DATE_LENGTH);
}

/** Maps a range to another one; a range without extent maps to the middle. */
export function scale(domain: readonly [number, number], range: readonly [number, number]): (value: number) => number {
  const [start, end] = domain;
  const [from, to] = range;
  return (value) => (start === end ? (from + to) / 2 : from + ((value - start) / (end - start)) * (to - from));
}

export interface ValueTicks {
  count: number;
  /** The decimals a value is shown with: finer steps would give two ticks the same text. */
  decimals: number;
}

/** Round values that enclose `lowest` to `highest` in at most about `count` steps, never below 0 for values from 0 on. */
export function valueTicks(lowest: number, highest: number, { count, decimals }: ValueTicks): number[] {
  const margin = lowest === highest ? Math.abs(lowest) * FLAT_MARGIN || 1 : 0;
  const [low, high] = [lowest < 0 ? lowest - margin : Math.max(0, lowest - margin), highest + margin];
  const rough = (high - low) / count;
  const magnitude = 10 ** Math.floor(Math.log10(rough));
  const step = Math.max((NICE_STEPS.find((nice) => nice * magnitude >= rough) ?? 1) * magnitude, 10 ** -decimals);
  const first = Math.floor(low / step + NOISE);
  const last = Math.ceil(high / step - NOISE);
  return Array.from({ length: last - first + 1 }, (_, index) => Number(((first + index) * step).toFixed(TICK_DECIMALS)));
}

/** Months since the year 0. */
function monthNumber(date: Date): number {
  return date.getUTCFullYear() * MONTHS_PER_YEAR + date.getUTCMonth();
}

/** At most `count` (2 or more) dates from `first` to `last`: every so many days, or the first days of months. */
export function dateTicks(first: number, last: number, count: number): string[] {
  const span = last - first;
  if (span <= LONGEST_SPAN_IN_DAYS) {
    const step = DAY_STEPS.find((days) => Math.floor(span / days) + 1 <= count) ?? (span || 1);
    return Array.from({ length: Math.floor(span / step) + 1 }, (_, index) => dateOf(first + index * step));
  }
  const firstMonth = monthNumber(new Date((first - 1) * MS_PER_DAY)) + 1;
  const lastMonth = monthNumber(new Date(last * MS_PER_DAY));
  const marks = (step: number): number => Math.floor(lastMonth / step) - Math.ceil(firstMonth / step) + 1;
  let step = MONTH_STEPS.find((months) => marks(months) <= count) ?? LONGEST_STEP_IN_MONTHS;
  while (marks(step) > count) {
    step += LONGEST_STEP_IN_MONTHS;
  }
  return Array.from({ length: marks(step) }, (_, index) => {
    const month = (Math.ceil(firstMonth / step) + index) * step;
    return dateOf(Date.UTC(Math.floor(month / MONTHS_PER_YEAR), month % MONTHS_PER_YEAR, 1) / MS_PER_DAY);
  });
}

function limit(value: number, low: number, high: number): number {
  return Math.min(Math.max(value, low), high);
}

/**
 * The values that count decide the height: one far off, set apart as an error, would press all others together, so it
 * stands at the edge.
 */
function valueRange(points: readonly ChartPoint[]): [number, number] {
  const counting = points.filter(({ kind }) => kind !== 'apart');
  const values = (counting.length > 0 ? counting : points).map(({ value }) => value);
  return [Math.min(...values), Math.max(...values)];
}

/** The ticks of the values of a chart that has points, highest last. */
export function valueTicksOf(series: readonly ChartSeries[], ticks: ValueTicks): number[] {
  return valueTicks(...valueRange(series.flatMap(({ points }) => points)), ticks);
}

/** Places everything in the area; without any point there is nothing to place. */
export function layOut(series: readonly ChartSeries[], area: ChartArea, period: ChartPeriod,
  ticks: { values: ValueTicks; dates: number }): ChartLayout {
  const points = series.flatMap((entry) => entry.points);
  if (points.length === 0) {
    return { valueTicks: [], dateTicks: [], series: [] };
  }
  const days = points.map(({ date }) => dayNumber(date));
  const first = Math.min(...days, ...(period.from === undefined ? [] : [dayNumber(period.from)]));
  const last = Math.max(...days, ...(period.to === undefined ? [] : [dayNumber(period.to)]));
  const x = scale([first, last], [area.left, area.right]);
  const values = valueTicksOf(series, ticks.values);
  const y = scale([values[0] as number, values[values.length - 1] as number], [area.bottom, area.top]);

  const place = (point: ChartPoint): PlacedPoint => ({ point, x: x(dayNumber(point.date)),
    y: limit(y(point.value), area.top, area.bottom) });
  return {
    valueTicks: values.map((value) => ({ value, y: y(value) })),
    dateTicks: dateTicks(first, last, ticks.dates).map((date) => ({ date, x: x(dayNumber(date)) })),
    series: series.map((entry) => {
      const placed = entry.points.map(place);
      return { series: entry, points: placed, line: placed.filter(({ point }) => point.kind !== 'apart')
        .map((point) => `${point.x},${point.y}`).join(' ') };
    }),
  };
}

/** The point nearest to a place, if one is within `reach`; of several at the same place the one drawn on top. */
export function nearestPoint(layout: ChartLayout, x: number, y: number, reach: number): PlacedPoint | undefined {
  let nearest: PlacedPoint | undefined;
  let shortest = reach;
  for (const point of layout.series.flatMap(({ points }) => points)) {
    const distance = Math.hypot(point.x - x, point.y - y);
    if (distance <= shortest) {
      nearest = point;
      shortest = distance;
    }
  }
  return nearest;
}

/** Closed shapes, so that each can be told from the others; around 0,0 and about the same size to the eye. */
const SHAPES = [
  'M-4,0a4,4 0 1,0 8,0a4,4 0 1,0 -8,0Z',
  'M-3.6,-3.6H3.6V3.6H-3.6Z',
  'M0,-4.8L4.6,3.4H-4.6Z',
  'M0,-5.2L5.2,0L0,5.2L-5.2,0Z',
  'M0,4.8L4.6,-3.4H-4.6Z',
  'M-4.8,-2H-2V-4.8H2V-2H4.8V2H2V4.8H-2V2H-4.8Z',
  'M0,-4.8L4.6,-1.5L2.8,3.9H-2.8L-4.6,-1.5Z',
] as const;
/** The ring around the marker of a `marked` point: it needs neither the colour nor the shape of the series. */
export const MARK_RADIUS = 8.5;
/** The marker of `apart` points: a cross. */
export const APART_SHAPE = 'M-4,-4L4,4M-4,4L4,-4';
const DASHES = ['', '7 3', '2 3', '9 3 2 3'] as const;

export interface SeriesStyle {
  /** `d` of the SVG `path` of a marker around 0,0. */
  shape: string;
  /** `stroke-dasharray` of the line; `''` for a continuous one. */
  dash: string;
}

/** Shape and dashes that belong to an index; the pair repeats only after 28 series. */
export function seriesStyle(index: number): SeriesStyle {
  return { shape: SHAPES[index % SHAPES.length] as string, dash: DASHES[index % DASHES.length] as string };
}
