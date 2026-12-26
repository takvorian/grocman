import BinaryBitmap from '@zxing/library/es2015/core/BinaryBitmap';
import type BitArray from '@zxing/library/es2015/core/common/BitArray';
import HybridBinarizer from '@zxing/library/es2015/core/common/HybridBinarizer';
import DecodeHintType from '@zxing/library/es2015/core/DecodeHintType';
import Code128Reader from '@zxing/library/es2015/core/oned/Code128Reader';
import ITFReader from '@zxing/library/es2015/core/oned/ITFReader';
import MultiFormatUPCEANReader from '@zxing/library/es2015/core/oned/MultiFormatUPCEANReader';
import QRCodeReader from '@zxing/library/es2015/core/qrcode/QRCodeReader';
import RGBLuminanceSource from '@zxing/library/es2015/core/RGBLuminanceSource';
import { ITF_LENGTH, type CodeDecoder } from './decoder';
import UpcEReader from './upcEReader';

/** A picture in shades of grey, one byte per pixel, row by row. */
export interface GreyPicture {
  readonly data: Uint8ClampedArray<ArrayBuffer>;
  readonly width: number;
  readonly height: number;
}

interface Reader {
  decode(image: BinaryBitmap, hints: Map<DecodeHintType, unknown>): { getText(): string };
}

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

/** Rows become columns: bars that lie on their side stand upright. */
function turned({ data, width, height }: GreyPicture): GreyPicture {
  const result = new Uint8ClampedArray(data.length);
  for (let y = 0; y < height; y += 1) {
    for (let x = 0; x < width; x += 1) {
      result[x * height + y] = data[y * width + x] ?? 0;
    }
  }
  return { data: result, width: height, height: width };
}

/** Half as wide and high, each pixel the mean of four: less noise, and a blurred code has sharper edges. */
function halved({ data, width, height }: GreyPicture): GreyPicture {
  const [columns, rows] = [Math.floor(width / 2), Math.floor(height / 2)];
  const result = new Uint8ClampedArray(columns * rows);
  for (let y = 0; y < rows; y += 1) {
    for (let x = 0; x < columns; x += 1) {
      const at = 2 * (y * width + x);
      result[y * columns + x] = ((data[at] ?? 0) + (data[at + 1] ?? 0) + (data[at + width] ?? 0) + (data[at + width + 1] ?? 0)) >> 2;
    }
  }
  return { data: result, width: columns, height: rows };
}

/**
 * Black and white by the surroundings of each pixel, for the rows of bars as well. The library judges a row as a whole:
 * with a background of another shade beside the code, or a blurred picture, it then finds hardly anything.
 */
class LocalBitmap extends BinaryBitmap {
  constructor({ data, width, height }: GreyPicture) {
    super(new HybridBinarizer(new RGBLuminanceSource(data, width, height)));
  }

  override getBlackRow(y: number, row: BitArray): BitArray {
    return this.getBlackMatrix().getRow(y, row);
  }
}

/**
 * FM-P-4, FM-QR-2: the codes in a picture: EAN-13, EAN-8, UPC-A, UPC-E, Code 128 and ITF-14, upright or on their side, and
 * QR codes. At most one of the bars and one QR code. The readers of the library are used one by one: its reader for all
 * formats brings along three times as much code.
 */
export function createPictureReader(): (picture: GreyPicture) => string[] {
  const hints = new Map<DecodeHintType, unknown>([[DecodeHintType.ALLOWED_LENGTHS, [ITF_LENGTH]]]);
  const barReaders = [new MultiFormatUPCEANReader(hints), new UpcEReader(), new Code128Reader(), new ITFReader()];
  const qrReader = new QRCodeReader();

  /** The library throws when it finds nothing. */
  function textOf(reader: Reader, bitmap: BinaryBitmap): string | undefined {
    try {
      return reader.decode(bitmap, hints).getText();
    } catch {
      return undefined;
    }
  }

  function barsIn(bitmap: BinaryBitmap): string | undefined {
    for (const reader of barReaders) {
      const text = textOf(reader, bitmap);
      if (text !== undefined) {
        return text;
      }
    }
    return undefined;
  }

  return (picture) => {
    let bars: string | undefined;
    let qrCode: string | undefined;
    for (const size of [halved(picture), picture]) {
      const upright = new LocalBitmap(size);
      bars ??= barsIn(upright) ?? barsIn(new LocalBitmap(turned(size)));
      qrCode ??= textOf(qrReader, upright);
    }
    return [bars, qrCode].filter((text) => text !== undefined);
  };
}

export function createLibraryDecoder(): CodeDecoder {
  const read = createPictureReader();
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
      return Promise.resolve(read(toGrey(context.getImageData(0, 0, width, height))));
    },
  };
}
