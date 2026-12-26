import { describe, expect, it, vi } from 'vitest';
import { barsPicture, code128, ean13, ean8, itf, outOfFocus, qrPicture, sideways, stacked, upcE, upsideDown } from '@/test/scan/drawnCodes';
import type { GreyPicture } from './greyPicture';
import { createLibraryDecoder, readCodes, toGrey } from './libraryDecoder';
import { upcAOf } from './upcEReader';

const EAN_13 = '4001234567891';
const LABEL = 'grocman:p:42';

function imageOf({ data, width, height }: GreyPicture): ImageData {
  const colours = new Uint8ClampedArray(width * height * 4);
  data.forEach((value, index) => colours.fill(value, index * 4, index * 4 + 4));
  return { data: colours, width, height } as unknown as ImageData;
}

describe('codes read by the library (W04.4, FM-P-4, FM-QR-2)', () => {
  it.each([
    ['EAN-13', EAN_13, ean13(EAN_13)],
    ['EAN-8', '40123455', ean8('40123455')],
    ['UPC-A, an EAN-13 that begins with 0', '036000291452', ean13('0036000291452')],
    ['UPC-E', '01234565', upcE('01234565')],
    ['UPC-E with zeros left out before the last digits', '04252614', upcE('04252614')],
    ['ITF-14', '10012345678902', itf('10012345678902')],
    ['Code 128', 'ABC123', code128('ABC123')],
  ])('FM-P-4: %s upright, sideways and upside down', (_format, code, bars) => {
    const picture = barsPicture(bars);
    expect(readCodes(picture)).toEqual([code]);
    expect(readCodes(sideways(picture))).toEqual([code]);
    expect(readCodes(upsideDown(picture))).toEqual([code]);
  });

  it('FM-P-4: a UPC-E of number system 1, whose bars are the other way round', () => {
    expect(readCodes(barsPicture(upcE('12345670')))).toEqual(['12345670']);
  });

  it.each([
    ['04252614', '042100005264'], ['01234531', '012300000451'], ['01234543', '012340000053'], ['01234565', '012345000065'],
  ])('FM-P-4: UPC-E %s is short for UPC-A %s', (short, long) => {
    expect(upcAOf(short)).toBe(long);
  });

  it('FM-P-4: a UPC-E with a wrong check digit or more bars before or right behind its end, as in the half of a longer code, is none', () => {
    expect(readCodes(barsPicture(upcE('01234567')))).toEqual([]);
    expect(readCodes(barsPicture(`${upcE('01234565')}0110011`))).toEqual([]);
    const digits = upcE('01234565').slice(0, -6);
    expect(readCodes(barsPicture(`${digits}00001111010101`))).toEqual([]); // bars between the digits and the end
  });

  it('FM-QR-2: the QR code of a label, however it is turned', () => {
    const picture = qrPicture(LABEL);
    expect([picture, sideways(picture), upsideDown(picture)].map(readCodes)).toEqual([[LABEL], [LABEL], [LABEL]]);
  });

  it('W04.4: a picture as cameras deliver it: out of focus, with grain, on a table of another shade', () => {
    expect(readCodes(outOfFocus(barsPicture(ean13(EAN_13), 160, 4), 3, 25))).toEqual([EAN_13]);
    expect(readCodes(outOfFocus(qrPicture(LABEL), 3, 25))).toEqual([LABEL]);
  });

  it('FM-QR-2: a barcode and a QR code in one picture are both read', () => {
    expect(readCodes(stacked(barsPicture(ean13(EAN_13)), qrPicture(LABEL)))).toEqual([EAN_13, LABEL]);
  });

  it('W04.4: a picture without a code, one with a wrong check digit and a part of an ITF code give nothing', () => {
    expect(readCodes({ data: new Uint8ClampedArray(640 * 480).fill(200), width: 640, height: 480 })).toEqual([]);
    expect(readCodes(barsPicture(ean13('4001234567893')))).toEqual([]);
    expect(readCodes(barsPicture(itf('123456')))).toEqual([]);
  });

  it('W04.4: the picture of the camera is read in shades of grey, a large one made smaller', async () => {
    const image = imageOf(barsPicture(ean13(EAN_13)));
    expect(toGrey({ data: new Uint8ClampedArray([100, 200, 40, 255]), width: 1, height: 1 } as unknown as ImageData).data[0])
      .toBe(135);
    const drawImage = vi.fn();
    vi.spyOn(HTMLCanvasElement.prototype, 'getContext')
      .mockReturnValue({ drawImage, getImageData: () => image } as unknown as null);
    const decoder = createLibraryDecoder();
    const video = { videoWidth: 1920, videoHeight: 1080 } as HTMLVideoElement;
    expect(await decoder.read(video)).toEqual([EAN_13]);
    expect(await decoder.read(video)).toEqual([EAN_13]);
    expect(drawImage).toHaveBeenLastCalledWith(video, 0, 0, 1280, 720);
    const small = { videoWidth: 640, videoHeight: 480 } as HTMLVideoElement;
    await decoder.read(small);
    expect(drawImage).toHaveBeenLastCalledWith(small, 0, 0, 640, 480);
  });

  it('W04.4: a browser without a canvas cannot read', () => {
    vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue(null);
    expect(() => createLibraryDecoder()).toThrow();
  });
});
