import { describe, expect, it } from 'vitest';
import {
  dateTicks, dayNumber, layOut, nearestPoint, scale, seriesStyle, valueTicks, type ChartPoint, type ChartSeries,
} from './timeChart';

const AREA = { left: 0, right: 100, top: 0, bottom: 100 };
const VALUES = { count: 5, decimals: 4 };
const TICKS = { values: VALUES, dates: 5 };
let nextId = 0;
const point = (date: string, value: number, kind: ChartPoint['kind'] = 'regular'): ChartPoint =>
  ({ id: nextId++, date, value, kind, description: [] });
const series = (key: string, ...points: ChartPoint[]): ChartSeries => ({ key, label: key, styleIndex: 0, points });
const ticksBetween = (first: string, last: string, count: number) => dateTicks(dayNumber(first), dayNumber(last), count);

describe('the geometry of the line chart (W04.9)', () => {
  it('W04.9: days are counted without a time zone, also over a change of the clocks', () => {
    expect(dayNumber('1970-01-02')).toBe(1);
    expect(dayNumber('2026-03-30') - dayNumber('2026-03-28')).toBe(2);
  });

  it('W04.9: a scale maps a range to the other one, a range without extent to the middle', () => {
    expect([10, 15, 20].map(scale([10, 20], [100, 0]))).toEqual([100, 50, 0]);
    expect(scale([5, 5], [0, 80])(5)).toBe(40);
  });

  it.each([
    [1.99, 2.59, [1.8, 2, 2.2, 2.4, 2.6]],
    [0.0018, 0.0028, [0.0018, 0.002, 0.0022, 0.0024, 0.0026, 0.0028]],
    [0, 7, [0, 2, 4, 6, 8]],
    [120, 980, [0, 200, 400, 600, 800, 1000]],
  ])('W04.9: round values enclose %d to %d, without the noise of the arithmetic', (low, high, expected) => {
    expect(valueTicks(low, high, VALUES)).toEqual(expected);
  });

  it('W04.9: a single value stands between ticks; prices never lead to an axis below 0', () => {
    const ticks = valueTicks(2, 2, VALUES);
    expect(ticks[0]).toBeLessThan(2);
    expect(ticks.at(-1)).toBeGreaterThan(2);
    expect(valueTicks(0, 0, VALUES)[0]).toBe(0);
    expect(valueTicks(-3, -3, VALUES)[0]).toBeLessThan(-3);
  });

  it('W04.9: steps are never finer than what is shown, or two ticks would have the same text', () => {
    expect(valueTicks(0.0003, 0.0004, VALUES)).toEqual([0.0003, 0.0004]);
    expect(valueTicks(0.0004, 0.0004, VALUES)).toEqual([0.0003, 0.0004, 0.0005]);
  });

  it('W04.9: a short time has days as ticks, a longer one the first days of months, never more than fit', () => {
    expect(ticksBetween('2026-05-01', '2026-05-04', 5)).toEqual(['2026-05-01', '2026-05-02', '2026-05-03', '2026-05-04']);
    expect(ticksBetween('2026-05-01', '2026-06-01', 5)).toEqual(['2026-05-01', '2026-05-08', '2026-05-15', '2026-05-22', '2026-05-29']);
    expect(ticksBetween('2026-05-01', '2026-06-30', 2)).toEqual(['2026-05-01', '2026-06-30']);
    expect(ticksBetween('2026-05-01', '2026-05-01', 5)).toEqual(['2026-05-01']);
    expect(ticksBetween('2025-07-15', '2026-07-15', 5)).toEqual(['2025-10-01', '2026-01-01', '2026-04-01', '2026-07-01']);
    expect(ticksBetween('2016-07-15', '2026-07-15', 3)).toEqual(['2020-01-01', '2025-01-01']);
  });

  it('W04.9: for every period the fields allow there is a tick, and never more than fit', () => {
    const days = ['1900-01-01', '1999-12-31', '2024-02-29', '2025-07-15', '2026-05-01', '2026-06-30', '2027-01-02', '2031-08-09',
      '2050-01-01', '2126-05-01', '2500-12-31', '5000-06-15', '9999-01-01', '9999-12-31'];
    days.forEach((first, index) => days.slice(index).forEach((last) => [2, 3, 5, 8, 12].forEach((count) => {
      const ticks = ticksBetween(first, last, count);
      expect(ticks.length, `${first} to ${last}`).toBeLessThanOrEqual(count);
      expect(ticks.length, `${first} to ${last}`).toBeGreaterThan(0);
      expect(ticks.every((tick) => tick >= first && tick <= last), `${first} to ${last}`).toBe(true);
    })));
  });

  it('W04.9: nothing to show has no axes, a single price stands in the middle', () => {
    expect(layOut([], AREA, {}, TICKS)).toEqual({ valueTicks: [], dateTicks: [], series: [] });
    expect(layOut([series('a')], AREA, { from: '2026-01-01' }, TICKS).series).toEqual([]);
    const [only] = layOut([series('a', point('2026-05-01', 2))], AREA, {}, TICKS).series;
    expect(only?.points[0]?.x).toBe(50);
    expect(only?.points[0]?.y).toBeCloseTo(50);
  });

  it('W04.9: the time axis covers the period asked for, the points stand at their days and values', () => {
    const { series: [placed], valueTicks: values, dateTicks: dates } = layOut(
      [series('a', point('2026-01-11', 1), point('2026-01-21', 2))], AREA, { from: '2026-01-01', to: '2026-01-21' }, TICKS);
    expect(placed?.points.map(({ x, y }) => [x, y])).toEqual([[50, 100], [100, 0]]);
    expect(placed?.line).toBe('50,100 100,0');
    expect(values.map(({ value }) => value)).toEqual([1, 1.2, 1.4, 1.6, 1.8, 2]);
    expect(dates[0]).toEqual({ date: '2026-01-01', x: 0 });
  });

  it('W04.9: a period that goes on after the last point leaves room for it', () => {
    const { series: [placed] } = layOut([series('a', point('2026-01-11', 1), point('2026-01-21', 2))], AREA,
      { from: '2026-01-01', to: '2026-02-10' }, TICKS);
    expect(placed?.points.map(({ x }) => x)).toEqual([25, 50]);
  });

  it('FM-PR-4: a point set apart is on no line and does not stretch the axis: far off, it stands at the edge', () => {
    const { series: [placed], valueTicks: values } = layOut([series('a', point('2026-01-01', 1), point('2026-01-02', 99, 'apart'),
      point('2026-01-03', 2, 'marked'))], AREA, {}, TICKS);
    expect(placed?.line).toBe('0,100 100,0');
    expect(placed?.points[1]).toMatchObject({ x: 50, y: 0 });
    expect(values.at(-1)?.value).toBe(2);
  });

  it('FM-PR-4: only points set apart still have an axis of their own', () => {
    const { series: [placed], valueTicks: values } = layOut([series('a', point('2026-01-01', 5, 'apart'))], AREA, {}, TICKS);
    expect(placed?.line).toBe('');
    expect(values.length).toBeGreaterThan(1);
    expect(placed?.points[0]?.y).toBeCloseTo(50);
  });

  it('W04.9: the nearest point within reach is found, of two at one place the one on top', () => {
    const below = point('2026-01-01', 1);
    const top = point('2026-01-01', 1);
    const layout = layOut([series('a', below, point('2026-01-03', 2)), series('b', top)], AREA, {}, TICKS);
    expect(nearestPoint(layout, 3, 97, 10)?.point).toBe(top);
    expect(nearestPoint(layout, 50, 50, 10)).toBeUndefined();
  });

  it('W04.9: neighbouring series differ in shape and dashes, and the same index always looks the same', () => {
    const styles = Array.from({ length: 28 }, (_, index) => seriesStyle(index));
    expect(new Set(styles.map(({ shape, dash }) => `${shape}|${dash}`)).size).toBe(28);
    expect(new Set(styles.slice(0, 7).map(({ shape }) => shape)).size).toBe(7);
    expect(new Set(styles.slice(0, 4).map(({ dash }) => dash)).size).toBe(4);
    expect(seriesStyle(28)).toEqual(seriesStyle(0));
  });
});
