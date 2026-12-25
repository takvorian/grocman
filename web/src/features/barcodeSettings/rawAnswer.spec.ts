import { describe, expect, it } from 'vitest';
import { partsOf, readableAnswer } from './rawAnswer';

const nested = (levels: number) => '['.repeat(levels) + ']'.repeat(levels);

describe('the raw answer of a service (W23.3)', () => {
  it('W23.3: JSON gets lines and indents; numbers, escapes and strings stay as sent', () => {
    expect(readableAnswer('{"a":[1.50,{"b":"x, \\"y\\": {z}"}],"c":{},"d":[ ],"e":12345678901234567890}')).toEqual({
      asSent: false, text: [
        '{', '  "a": [', '    1.50,', '    {', '      "b": "x, \\"y\\": {z}"', '    }', '  ],', '  "c": {},', '  "d": [],',
        '  "e": 12345678901234567890', '}'].join('\n') });
  });

  it.each(['<html lang="en"> x </html>', '[error] not  found: the  end', '', '{"broken": ', '{"a":  {"b":"cut o'])(
    'W23.3: %j is no complete JSON and keeps every space', (body) => {
      expect(readableAnswer(body)).toEqual({ text: body, asSent: false });
    });

  it('W23.3: JSON nested more than 50 levels deep is shown as sent', () => {
    expect(readableAnswer(nested(50)).text).toContain(`\n${'  '.repeat(49)}[]\n`);
    expect(readableAnswer(nested(51))).toEqual({ text: nested(51), asSent: true });
    expect(readableAnswer(nested(50_000))).toEqual({ text: nested(50_000), asSent: true });
  });

  it('W23.3: JSON that would become too long is shown as sent', () => {
    const items = `[${'1,'.repeat(49_990)}1]`;
    expect(readableAnswer(items).asSent).toBe(false);
    const deep = '['.repeat(40) + items + ']'.repeat(40);
    expect(readableAnswer(deep)).toEqual({ text: deep, asSent: true });
  });

  it('W23.3: a long answer is drawn in short parts that end with a line where they can; nothing is lost', () => {
    const lines = `${'x'.repeat(98)}\n\n`.repeat(100);
    expect(partsOf(lines)).toHaveLength(5);
    expect(partsOf(`${lines}y`).slice(0, -1).every((part) => part.endsWith('\n'))).toBe(true);
    for (const text of [lines, `a${'\u{1F34E}'.repeat(5000)}`, `${'\u05D0 '.repeat(5000)}\n1`, `\n${'b'.repeat(5000)}`, 'short', '']) {
      const parts = partsOf(text);
      expect(parts.join('')).toBe(text);
      expect(parts.every((part) => part.length <= 2000 && !/[\uD800-\uDBFF]$/.test(part))).toBe(true);
    }
  });
});
