import BinaryBitmap from '@zxing/library/es2015/core/BinaryBitmap';
import HybridBinarizer from '@zxing/library/es2015/core/common/HybridBinarizer';
import QRCodeReader from '@zxing/library/es2015/core/qrcode/QRCodeReader';
import RGBLuminanceSource from '@zxing/library/es2015/core/RGBLuminanceSource';
import { barsOf } from './barsReader';
import type { CodeDecoder } from './decoder';
import { halved, turned, type GreyPicture } from './greyPicture';

/** The longer edge read: more pixels cost time and add nothing to a code that fills a third of the picture. */
const MAX_EDGE = 1280;
const BYTES_PER_PIXEL = 4;

/** Shades of grey from the colours, green counting twice, as eye and sensor do. */
export function toGrey({ data, width, height }: ImageData): GreyPicture {
  const grey = new Uint8ClampedArray(width * height);
  for (let pixel = 0, at = 0; pixel < grey.length; pixel += 1, at += BYTES_PER_PIXEL) {
    grey[pixel] = ((data[at] ?? 0) + 2 * (data[at + 1] ?? 0) + (data[at + 2] ?? 0)) >> 2;
  }
  return { data: grey, width, height };
}

/** The library throws when it finds nothing. */
function qrCodeOf({ data, width, height }: GreyPicture): string | undefined {
  try {
    const bitmap = new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(data, width, height)));
    return new QRCodeReader().decode(bitmap).getText();
  } catch {
    return undefined;
  }
}

/**
 * FM-P-4, FM-QR-2: the codes in a picture: EAN-13, EAN-8, UPC-A, Code 128 and ITF-14, upright or on their side, and QR codes.
 * No UPC-E: the left half of an EAN-13 whose rest is covered looks like one. At most one of the bars and one QR code. The picture is read as it is; one of half the size, in which a blurred
 * code has sharper edges but thin bars run together, only when that gives nothing.
 */
export function readCodes(picture: GreyPicture): string[] {
  const small = halved(picture);
  function* sizes(): Generator<readonly GreyPicture[]> {
    yield [picture, turned(picture)];
    yield [small, turned(small)];
  }
  return [barsOf(sizes()), qrCodeOf(picture) ?? qrCodeOf(small)].filter((text) => text !== undefined);
}

export function createLibraryDecoder(): CodeDecoder {
  const canvas = document.createElement('canvas');
  const context = canvas.getContext('2d', { willReadFrequently: true });
  if (context === null) {
    throw new Error('no canvas');
  }
  return {
    read(video) {
      const scale = Math.min(1, MAX_EDGE / Math.max(video.videoWidth, video.videoHeight));
      const width = Math.round(video.videoWidth * scale);
      const height = Math.round(video.videoHeight * scale);
      if (canvas.width !== width || canvas.height !== height) {
        canvas.width = width;
        canvas.height = height;
      }
      context.drawImage(video, 0, 0, width, height);
      return Promise.resolve(readCodes(toGrey(context.getImageData(0, 0, width, height))));
    },
  };
}
