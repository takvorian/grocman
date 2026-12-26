import { getDocument } from 'pdfjs-dist/legacy/build/pdf.mjs';

/** A PDF counts in points, 72 to the inch. */
const POINTS_PER_MILLIMETRE = 72 / 25.4;

/** A text on a page with the place where it begins: millimetres from the left and from the top edge. */
interface PlacedText {
  text: string;
  left: number;
  top: number;
}

export interface PdfPage {
  /** In points, as the file states it. */
  width: number;
  height: number;
  texts: PlacedText[];
}

/** What a printer gets: the pages of a PDF with their size and the places of their texts. */
export async function readPdf(file: Uint8Array): Promise<PdfPage[]> {
  const loading = getDocument({ data: new Uint8Array(file) });
  try {
    const document = await loading.promise;
    const pages: PdfPage[] = [];
    for (let number = 1; number <= document.numPages; number++) {
      const page = await document.getPage(number);
      const [left, bottom, right, top] = page.view as [number, number, number, number];
      const { items } = await page.getTextContent();
      pages.push({
        width: right - left,
        height: top - bottom,
        texts: items.flatMap((item) => ('str' in item && item.str.trim() !== '' ? [{ text: item.str,
          left: ((item.transform[4] as number) - left) / POINTS_PER_MILLIMETRE,
          top: (top - (item.transform[5] as number)) / POINTS_PER_MILLIMETRE }] : [])),
      });
    }
    return pages;
  } finally {
    await loading.destroy();
  }
}
