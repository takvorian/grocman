import { describe, expect, it } from 'vitest';
import { codeModules, pictureBox } from './qrPicture';

describe('the code of a label in the preview (W27.3, FM-QR-1)', () => {
  it('FM-QR-1: the longer the number of the product, the more modules', () => {
    expect([1, 9999, 10_000, Number.MAX_SAFE_INTEGER].map(codeModules)).toEqual([21, 21, 25, 25]);
  });

  it('W27.3: the picture is drawn larger by its white margin of 4 modules, so that the code has its place', () => {
    expect(pictureBox(7, { codeX: 10, codeY: 5, codeSize: 21 })).toEqual({ x: 6, y: 1, size: 29 });
  });
});
