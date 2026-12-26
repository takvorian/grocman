import { CameraError } from './camera';

/** Reads the codes in the current picture of a video; none is an empty list. */
export interface CodeDecoder {
  read(picture: HTMLVideoElement): Promise<readonly string[]>;
}

/** The part of the Barcode Detection API used here; the types of the DOM do not have it. */
interface DetectedBarcode {
  readonly rawValue: string;
  readonly format: string;
}
interface BarcodeDetectorClass {
  new (options: { formats: readonly string[] }): { detect(picture: HTMLVideoElement): Promise<DetectedBarcode[]> };
  getSupportedFormats(): Promise<string[]>;
}

/** What the browser must be able to read. UPC-A is not asked for: it is an EAN-13 that begins with 0. */
const NEEDED_FORMATS: readonly string[] = ['ean_13', 'ean_8', 'upc_e', 'code_128', 'itf', 'qr_code'];
const UPC_A = 'upc_a';
const ITF = 'itf';
/**
 * ITF-14, the code of outer packages. The format has no check of its own, and a part of the bars is a valid shorter
 * code: every reading of a tilted code would find one.
 */
export const ITF_LENGTH = 14;

/** The browser's own decoder, if it has one for all formats. */
async function browserDecoder(): Promise<CodeDecoder | undefined> {
  const { BarcodeDetector } = globalThis as { BarcodeDetector?: BarcodeDetectorClass };
  if (BarcodeDetector === undefined) {
    return undefined;
  }
  try {
    const supported = await BarcodeDetector.getSupportedFormats();
    if (!NEEDED_FORMATS.every((format) => supported.includes(format))) {
      return undefined;
    }
    const detector = new BarcodeDetector({ formats: [...NEEDED_FORMATS, UPC_A].filter((format) => supported.includes(format)) });
    return {
      read: async (picture) => (await detector.detect(picture))
        .filter(({ rawValue, format }) => format !== ITF || rawValue.length >= ITF_LENGTH).map(({ rawValue }) => rawValue),
    };
  } catch {
    return undefined;
  }
}

/** Loaded only when it is needed: a chunk of its own. */
async function libraryDecoder(): Promise<CodeDecoder> {
  try {
    const { createLibraryDecoder } = await import('./libraryDecoder');
    return createLibraryDecoder();
  } catch (error) {
    throw new CameraError('NO_DECODER', { cause: error });
  }
}

/**
 * W04.4: the browser's own decoder where it can read every format, else a library that comes with the application.
 * Some devices promise the former and then fail (its service is missing): the library takes over.
 */
export async function createDecoder(): Promise<CodeDecoder> {
  const own = await browserDecoder();
  let current = own ?? await libraryDecoder();
  return {
    async read(picture) {
      try {
        return await current.read(picture);
      } catch (error) {
        if (current !== own) {
          throw error;
        }
        current = await libraryDecoder();
        return current.read(picture);
      }
    },
  };
}
