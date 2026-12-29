import { describe, expect, it } from 'vitest';
import { CATEGORIES, DEMO_COLUMNS, demoRow, type DemoRow } from '@/test/demo/demoGrid';
import { clipboardCells, clipboardText, copiedText, inputText, matchingOptions, nameKeys, parseCell, type CellLanguage } from './cellText';
import type { GridColumn, GridValue } from './columns';

const DE: CellLanguage = { locale: 'de', yes: 'Ja', no: 'Nein' };
const EN: CellLanguage = { locale: 'en', yes: 'Yes', no: 'No' };
const column = (key: string) => DEMO_COLUMNS.find((entry) => entry.key === key) as GridColumn<DemoRow>;
const read = (key: string, text: string, language = DE): GridValue => parseCell(column(key), text, language);

describe('the texts of the cells (W06.2)', () => {
  it('W06.2: the clipboard of a spreadsheet: tabs, line breaks, quoted cells, no row after the last break', () => {
    expect(clipboardCells('a\tb\r\nc\t\r\n')).toEqual([['a', 'b'], ['c', '']]);
    expect(clipboardCells('"two\nlines"\t"say ""hi"""\n"Extra" fine\tx')).toEqual(
      [['two\nlines', 'say "hi"'], ['"Extra" fine', 'x']]);
    expect(clipboardCells('one')).toEqual([['one']]);
    expect(clipboardCells('a\n\nb')).toEqual([['a'], [''], ['b']]);
    expect(clipboardCells('""')).toEqual([['']]);
    expect(clipboardCells('"open')).toEqual([['"open']]);
    expect(clipboardCells('')).toEqual([]);
  });

  it('W06.2: decimals are read in the language of the user; nothing is guessed', () => {
    expect(read('quantity', ' 1.234,50 ')).toBe('1234.5');
    expect(read('quantity', '1,234.5', EN)).toBe('1234.5');
    expect(read('quantity', '1.5')).toEqual({ invalid: '1.5' });
    expect(read('quantity', '')).toBe('');
  });

  it('W06.2: booleans by the words of the language and those of spreadsheets', () => {
    expect(['ja', 'JA', 'x', '1', 'WAHR', 'true'].map((text) => read('active', text))).toEqual(Array(6).fill(true));
    expect(['nein', '0', 'FALSCH'].map((text) => read('active', text))).toEqual(Array(3).fill(false));
    expect(read('active', 'vielleicht')).toEqual({ invalid: 'vielleicht' });
    expect(read('active', '')).toEqual({ invalid: '' });
  });

  it('W06.1: records by name or abbreviation as the server compares names, never one of two', () => {
    expect(read('category', 'DRINKS')).toBe('2');
    expect(read('category', 'br')).toBe('1');
    expect(read('category', '')).toBe('');
    expect(read('category', 'Fish')).toEqual({ invalid: 'Fish' });
    const twice = { ...column('category'), options: () => [...CATEGORIES, { value: '9', label: 'bread' }] } as
      GridColumn<DemoRow>;
    expect(parseCell(twice, 'BREAD', EN)).toEqual({ invalid: 'BREAD' });
    expect(parseCell(twice, 'Bread', EN)).toBe('1');
    const required = { ...column('category'), none: undefined } as GridColumn<DemoRow>;
    expect(parseCell(required, '', EN)).toEqual({ invalid: '' });
  });

  it('W06.1: while typing, what the text names comes first, then what begins with it, then what contains it', () => {
    const options = ['Bottle', 'Millilitre', 'Milk drinks', 'Milk', 'Litre'].map((label, index) => ({ value: String(index),
      label, ...(label === 'Litre' ? { aliases: ['l'] } : {}) }));
    const order = (text: string) => matchingOptions(options, text, nameKeys()).map(({ label }) => label);
    expect(order('Milk')).toEqual(['Milk', 'Milk drinks']);
    expect(order('l')).toEqual(['Litre', 'Bottle', 'Millilitre', 'Milk drinks', 'Milk']);
    expect(order('MIL')).toEqual(['Millilitre', 'Milk drinks', 'Milk']);
    expect(order(' ')).toHaveLength(5);
    expect(order('x')).toEqual([]);
  });

  it('W06.2: a cell on the clipboard is read back as it was', () => {
    for (const text of ['plain', 'two\nlines', 'a\tb', 'say "hi"', '"all"', '"', '']) {
      expect(clipboardCells(clipboardText(text)), JSON.stringify(text)).toEqual([[text]]);
    }
  });

  it('W06.3: tags separated by commas or semicolons; a name with a comma is one tag', () => {
    expect(read('tags', 'vegan; Organic, vegan')).toEqual(['7', '8']);
    expect(read('tags', 'Salt, fine')).toEqual(['9']);
    expect(read('tags', 'Vegan, Salt, fine; Organic;')).toEqual(['7', '9', '8']);
    expect(read('tags', 'Vegan, Fish')).toEqual({ invalid: 'Vegan, Fish' });
    const alike = { ...column('tags'), options: () => [{ value: '1', label: 'Salt' }, { value: '2', label: 'fine' },
      { value: '3', label: 'Salt, fine' }] } as GridColumn<DemoRow>;
    expect(parseCell(alike, 'Salt, fine, Salt', EN), 'divided first').toEqual(['1', '2']);
    expect(parseCell(alike, '"Salt, fine", Salt', EN)).toEqual(['3', '1']);
    expect(read('tags', '')).toEqual([]);
  });

  it('W06.2, W06.3: tags are read back as they were copied, whatever their names', () => {
    const names = ['red', 'hot', 'red, hot', 'say "hi", twice', '"red"', 'a;b', '"', ', x'];
    const tags = { ...column('tags'), options: () => names.map((label, index) => ({ value: String(index), label })),
      labelOf: (id: string) => names[Number(id)] } as GridColumn<DemoRow>;
    const ids = names.map((_name, index) => String(index));
    const chosen = [...ids.map((id) => [id]), ...ids.flatMap((one) => ids.filter((id) => id !== one).map((id) => [one, id])), ids];
    for (const value of chosen) {
      const text = clipboardCells(clipboardText(copiedText(tags, value, EN)))[0]?.[0] ?? '';
      expect(parseCell(tags, text, EN), text).toEqual(value);
    }
    expect(copiedText(tags, ['0', '1'], EN)).toBe('red, hot');
    expect(copiedText(tags, ['2'], EN)).toBe('"red, hot"');
    expect(copiedText(tags, ['3'], EN)).toBe('"say ""hi"", twice"');
    expect(parseCell(tags, '"red, hot" red', EN), 'no name in quotes').toEqual({ invalid: '"red, hot" red' });
    expect(parseCell(tags, '"hot, red"', EN)).toEqual({ invalid: '"hot, red"' });
  });

  it('W06.3: an undivided name is found where its parts name nothing, however they are combined', () => {
    const names = ['red', 'red, hot', 'hot, spicy'];
    const tags = { ...column('tags'), options: () => names.map((label) => ({ value: label, label })) } as GridColumn<DemoRow>;
    expect(parseCell(tags, 'red, hot', EN)).toEqual(['red, hot']);
    expect(parseCell(tags, 'red, hot, spicy', EN)).toEqual(['red', 'hot, spicy']);
    expect(parseCell(tags, 'red, hot, mild', EN)).toEqual({ invalid: 'red, hot, mild' });
  });

  it('W06.2: only a text of several lines keeps its line breaks', () => {
    expect(read('note', 'a\r\nb')).toBe('a\nb');
    expect(read('name', 'a\r\nb')).toBe('a b');
  });

  it('W06.2: a cell is edited and copied as it is read', () => {
    const row = demoRow(1);
    expect(inputText(column('quantity'), '1234.5', DE)).toBe('1234,5');
    expect(inputText(column('active'), false, DE)).toBe('Nein');
    expect(inputText(column('category'), '2', DE, row)).toBe('Drinks');
    expect(inputText(column('category'), '', DE, row)).toBe('');
    expect(inputText(column('tags'), ['7', '8'], DE, row)).toBe('Vegan, Organic');
    expect(inputText(column('quantity'), { invalid: '1.5' }, DE)).toBe('1.5');
  });

  it('W06.2, W06.6: a date is typed, pasted, shown and copied as the language writes it; anything else stays as it was typed', () => {
    const due = { key: 'due', label: column('name').label, type: 'date', width: 8, read: () => '' } as GridColumn<DemoRow>;
    expect(parseCell(due, ' 9.1.27 ', DE)).toBe('2027-01-09');
    expect(parseCell(due, '1/9/2027', EN)).toBe('2027-01-09');
    expect(parseCell(due, '2027-01-09', DE)).toBe('2027-01-09');
    expect(parseCell(due, '', DE)).toBe('');
    expect(parseCell(due, '9.1.2027', EN)).toEqual({ invalid: '9.1.2027' });
    expect(parseCell(due, '1.1.1899', DE)).toEqual({ invalid: '1.1.1899', outOfRange: true });
    expect([inputText(due, '2027-01-09', DE), inputText(due, '2027-01-09', EN), inputText(due, '', DE)])
      .toEqual(['09.01.2027', '01/09/2027', '']);
    expect(parseCell(due, copiedText(due, '2027-01-09', EN), EN)).toBe('2027-01-09');
    expect(inputText(due, { invalid: 'soon' }, DE)).toBe('soon');
  });
});
