import { describe, expect, it } from 'vitest';
import { readableAnswer } from './rawAnswer';

const readable = (body: string, truncated = false) => readableAnswer({ body, truncated });

describe('the raw answer of a service (W23.3)', () => {
  it('W23.3: JSON gets lines and indents; numbers, escapes and strings stay as sent', () => {
    expect(readable('{"a":[1.50,{"b":"x, \\"y\\": {z}"}],"c":{},"d":[ ],"e":12345678901234567890}')).toBe([
      '{', '  "a": [', '    1.50,', '    {', '      "b": "x, \\"y\\": {z}"', '    }', '  ],', '  "c": {},', '  "d": [],',
      '  "e": 12345678901234567890', '}'].join('\n'));
  });

  it('W23.3: an answer that was cut off is indented, too', () => {
    expect(readable('{"a":{"b":"the end is miss', true)).toBe('{\n  "a": {\n    "b": "the end is miss');
  });

  it.each(['<html lang="en"> x </html>', '[error] not  found', '', '{"broken": '])(
    'W23.3: %j is no JSON and shown as it is', (body) => {
      expect(readable(body)).toBe(body);
    });
});
