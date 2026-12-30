import { getDocument, OPS, type PDFPageProxy } from 'pdfjs-dist/legacy/build/pdf.mjs';

/** A PDF counts in points, 72 to the inch. */
const POINTS_PER_MILLIMETRE = 72 / 25.4;

/** A text on a page: millimetres from the left and from the top edge. */
interface PlacedText {
  text: string;
  left: number;
  baseline: number;
  width: number;
}

/** A shape drawn once and placed on the page as a whole, as QR codes are: where its ink stands, in millimetres. */
interface PlacedShape {
  left: number;
  top: number;
  width: number;
  height: number;
  /** The outline in the shape's own units: two shapes that look the same have the same one. */
  outline: string;
}

export interface PdfPage {
  /** In points, as the file states it. */
  width: number;
  height: number;
  /** In the order in which they are drawn. */
  texts: PlacedText[];
  shapes: PlacedShape[];
}

/** From coordinates of a drawing to those of the page: x' = ax + cy + e, y' = bx + dy + f. */
type Matrix = [a: number, b: number, c: number, d: number, e: number, f: number];
type Box = [left: number, bottom: number, right: number, top: number];

const UNCHANGED: Matrix = [1, 0, 0, 1, 0, 0];

/** `inner` first, then `outer`. */
function combined(outer: Matrix, inner: Matrix): Matrix {
  const [a, b, c, d, e, f] = outer;
  const [p, q, r, s, t, u] = inner;
  return [a * p + c * q, b * p + d * q, a * r + c * s, b * r + d * s, a * t + c * u + e, b * t + d * u + f];
}

function millimetresIn([left, , , top]: Box) {
  return {
    fromLeft: (x: number) => (x - left) / POINTS_PER_MILLIMETRE,
    fromTop: (y: number) => (top - y) / POINTS_PER_MILLIMETRE,
  };
}

async function textsOf(page: PDFPageProxy): Promise<PlacedText[]> {
  const { fromLeft, fromTop } = millimetresIn(page.view as Box);
  const { items } = await page.getTextContent();
  return items.flatMap((item) => ('str' in item && item.str.trim() !== '' ? [{ text: item.str,
    left: fromLeft(item.transform[4] as number), baseline: fromTop(item.transform[5] as number),
    width: item.width / POINTS_PER_MILLIMETRE }] : []));
}

/** Follows the drawing instructions of the page: only they say where a shape ends up. */
async function shapesOf(page: PDFPageProxy): Promise<PlacedShape[]> {
  const { fromLeft, fromTop } = millimetresIn(page.view as Box);
  const { fnArray, argsArray } = await page.getOperatorList();
  const shapes: PlacedShape[] = [];
  const outer: Matrix[] = [];
  let current = UNCHANGED;
  let depth = 0;
  for (const [index, instruction] of fnArray.entries()) {
    const values = argsArray[index] as unknown[] | null;
    if (instruction === OPS.save || instruction === OPS.paintFormXObjectBegin) {
      outer.push(current);
    }
    if (instruction === OPS.transform) {
      current = combined(current, values as Matrix);
    } else if (instruction === OPS.paintFormXObjectBegin) {
      current = combined(current, (values?.[0] ?? UNCHANGED) as Matrix);
      depth++;
    } else if (instruction === OPS.restore || instruction === OPS.paintFormXObjectEnd) {
      current = outer.pop() ?? UNCHANGED;
      depth -= instruction === OPS.paintFormXObjectEnd ? 1 : 0;
    } else if (instruction === OPS.constructPath && depth > 0) {
      const [, [outline], [left, bottom, right, top]] = values as [unknown, [Float32Array], Box];
      const [a, b, c, d, e, f] = current;
      const [x, y] = [fromLeft(a * left + c * top + e), fromTop(b * left + d * top + f)];
      shapes.push({ left: x, top: y, width: fromLeft(a * right + c * bottom + e) - x,
        height: fromTop(b * right + d * bottom + f) - y, outline: outline.join(' ') });
    }
  }
  return shapes;
}

/** What a printer gets: the pages of a PDF with their size and the places of their texts and shapes. */
export async function readPdf(file: Uint8Array): Promise<PdfPage[]> {
  const loading = getDocument({ data: new Uint8Array(file) });
  try {
    const document = await loading.promise;
    const pages: PdfPage[] = [];
    for (let number = 1; number <= document.numPages; number++) {
      const page = await document.getPage(number);
      const [left, bottom, right, top] = page.view as Box;
      pages.push({
        width: right - left, height: top - bottom, texts: await textsOf(page), shapes: await shapesOf(page) });
    }
    return pages;
  } finally {
    await loading.destroy();
  }
}
