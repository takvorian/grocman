import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { fireEvent, render, screen, within } from '@testing-library/vue';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { nextTick } from 'vue';
import UiChartMarker from './UiChartMarker.vue';
import UiTimeChart from './UiTimeChart.vue';
import { APART_SHAPE, MARK_RADIUS, seriesStyle, type ChartSeries } from './timeChart';

const SERIES: ChartSeries[] = [
  { key: '1', label: 'ALDI', styleIndex: 1, color: '#FF0000', points: [
    { id: 1, date: '2026-01-01', value: 1, kind: 'regular', description: ['1 EUR', 'ALDI'] },
    { id: 2, date: '2026-01-05', value: 2, kind: 'marked', description: ['2 EUR', 'ALDI'] },
    { id: 3, date: '2026-01-09', value: 9, kind: 'apart', description: ['9 EUR', 'ALDI'] }] },
  { key: '', label: 'Without store', styleIndex: 0, points: [
    { id: 4, date: '2026-01-09', value: 1, kind: 'regular', description: ['1 EUR', 'none'] }] },
];

const draw = (series: ChartSeries[] = SERIES) => render(UiTimeChart, {
  props: { label: 'Prices of milk', description: 'The table has the same values.', legendLabel: 'Legend', series, period: {}, valueDecimals: 4,
    formatValue: (value: number) => `${value} EUR`, formatDate: (date: string) => `on ${date}` },
  slots: { legend: '<li>More</li>' },
});
const drawing = () => screen.getByRole('img', { name: 'Prices of milk' });
const markers = (container: Element, kind: string) => container.querySelectorAll(`.ui-time-chart__point--${kind}`);
const transformOf = (element: Element | undefined) => (/translate\(([\d.]+) ([\d.]+)\)/.exec(
  element?.getAttribute('transform') ?? '') ?? []).slice(1).map(Number) as [number, number];

afterEach(() => vi.restoreAllMocks());

describe('the line chart (W04.9)', () => {
  it('W04.9, Q-UX: it is one picture with a name and a description, its axes are written as given', () => {
    draw();
    expect(drawing()).toHaveAccessibleDescription('The table has the same values.');
    expect(drawing()).toHaveTextContent('1 EUR');
    expect(drawing()).toHaveTextContent('on 2026-01-01');
    expect(drawing().querySelector('[tabindex]')).toBeNull();
  });

  it('W04.9: every series has its colour, shape and dashes, the same in the legend that names it', () => {
    const { container } = draw();
    const { shape, dash } = seriesStyle(1);
    const line = container.querySelector('.ui-time-chart__line');
    expect(line).toHaveAttribute('stroke-dasharray', dash);
    expect((line?.parentElement as HTMLElement).style.getPropertyValue('--ui-chart-color')).toBe('#FF0000');
    expect(markers(container, 'regular')[0]?.querySelector('.ui-time-chart__marker')).toHaveAttribute('d', shape);
    const [first, second, more] = within(screen.getByRole('list', { name: 'Legend' })).getAllByRole('listitem');
    expect(first).toHaveTextContent('ALDI');
    expect(first?.querySelector('.ui-chart-marker__shape')).toHaveAttribute('d', shape);
    expect(first?.querySelector('.ui-chart-marker__stroke')).toHaveAttribute('stroke-dasharray', dash);
    expect(second).toHaveTextContent('Without store');
    expect(second?.querySelector('svg')?.style.getPropertyValue('--ui-chart-color')).toBe('');
    expect(more).toHaveTextContent('More');
  });

  it('FM-PR-4: a point set apart is a cross and not on the line; a marked one keeps the shape of its series', () => {
    const { container } = draw();
    expect(markers(container, 'apart')[0]?.querySelector('path')).toHaveAttribute('d', APART_SHAPE);
    expect(container.querySelector('.ui-time-chart__line')?.getAttribute('points')?.split(' ')).toHaveLength(2);
    expect(markers(container, 'marked')[0]?.querySelector('.ui-time-chart__marker')).toHaveAttribute('d', seriesStyle(1).shape);
  });

  it('W04.9: a colour that is none is not used', () => {
    const { container } = draw([{ ...SERIES[0]!, color: 'red;x' }]);
    expect((container.querySelector('.ui-time-chart__line')?.parentElement as HTMLElement).style
      .getPropertyValue('--ui-chart-color')).toBe('');
  });

  it('W04.9: pointing near a marker says what it is, elsewhere nothing', async () => {
    const { container, rerender } = draw();
    const [x, y] = transformOf(markers(container, 'regular')[0]);
    await fireEvent(drawing(), new MouseEvent('pointermove', { clientX: x + 3, clientY: y }));
    expect(container.querySelector('.ui-time-chart__tooltip')).toHaveTextContent('1 EURALDI');
    const [right, below] = transformOf(markers(container, 'regular')[1]);
    await fireEvent(drawing(), new MouseEvent('pointerdown', { clientX: right, clientY: below }));
    expect(container.querySelector('.ui-time-chart__tooltip')).toHaveTextContent('1 EURnone');
    expect((container.querySelector('.ui-time-chart__tooltip') as HTMLElement).style.right).not.toBe('');
    await rerender({ series: [SERIES[0]!] }); // the point is gone
    expect(container.querySelector('.ui-time-chart__tooltip')).toBeNull();
    await fireEvent(drawing(), new MouseEvent('pointermove', { clientX: x, clientY: y }));
    await fireEvent(drawing(), new MouseEvent('pointerleave'));
    expect(container.querySelector('.ui-time-chart__tooltip')).toBeNull();
  });

  it('W04.9, Q-UX: it is as wide as its frame and its labels stay inside', async () => {
    vi.spyOn(Element.prototype, 'clientWidth', 'get').mockReturnValue(300);
    const { container } = draw();
    await nextTick();
    expect(drawing()).toHaveAttribute('width', '300');
    [...container.querySelectorAll('.ui-time-chart__point')].forEach((marker) =>
      expect(transformOf(marker)[0]).toBeLessThanOrEqual(300));
    const last = [...container.querySelectorAll('.ui-time-chart__drawing text')].at(-1);
    expect(last).toHaveAttribute('text-anchor', 'end');
  });

  it('W04.9, Q-UX: it follows its frame when that becomes narrower, for example at 768 px', async () => {
    let resized: () => void = () => undefined;
    vi.stubGlobal('ResizeObserver', class {
      constructor(private readonly callback: () => void) {}
      observe(): void {
        resized = this.callback;
      }
      disconnect(): void {
        resized = () => undefined;
      }
    });
    const width = vi.spyOn(Element.prototype, 'clientWidth', 'get').mockReturnValue(900);
    draw();
    await nextTick();
    width.mockReturnValue(420);
    resized();
    await nextTick();
    expect(drawing()).toHaveAttribute('width', '420');
    vi.unstubAllGlobals();
  });

  it('W04.9: without any value it has no axes', () => {
    const { container } = draw([]);
    expect(container.querySelectorAll('.ui-time-chart__drawing text')).toHaveLength(0);
  });

  it.each([['regular', false], ['marked', true]] as const)('W04.9: a %s marker alone is decoration beside its text',
    (kind, isMarked) => {
      const { container } = render(UiChartMarker, { props: { styleIndex: 2, kind } });
      expect(container.querySelector('svg')).toHaveAttribute('aria-hidden', 'true');
      expect(container.querySelector('.ui-chart-marker__mark') !== null).toBe(isMarked);
      expect(container.querySelector('.ui-chart-marker__stroke')).toBeNull();
    });

  it.each([undefined, '#FFFFE0', '#050505'])('W04.9: the ring of a marked point is the same for a series of the colour %s', (color) => {
    const { container } = draw([{ ...SERIES[0]!, color }]);
    const ring = markers(container, 'marked')[0]?.querySelector('circle.ui-time-chart__mark');
    expect(ring).toHaveAttribute('r', String(MARK_RADIUS));
    expect(container.querySelectorAll('.ui-time-chart__mark')).toHaveLength(1);
    const { container: legend } = render(UiChartMarker, { props: { kind: 'marked', color } });
    expect(legend.querySelector('circle.ui-chart-marker__mark')).toHaveAttribute('r', String(MARK_RADIUS));
  });

  it.each(['UiTimeChart.vue', 'UiChartMarker.vue'])('W04.9: the ring has the colour of the text, never that of the series (%s)', (file) => {
    const source = readFileSync(resolve(import.meta.dirname, file), 'utf8');
    const [, rule = ''] = /__mark \{([^}]*)\}/.exec(source) ?? [];
    expect(rule).toMatch(/stroke: var\(--app-text\);/);
    expect(rule).toMatch(/fill: none;/);
  });

  it('FM-PR-4: the marker of a point set apart is the cross', () => {
    const { container } = render(UiChartMarker, { props: { kind: 'apart' } });
    expect(container.querySelector('.ui-chart-marker__cross')).toHaveAttribute('d', APART_SHAPE);
  });
});
