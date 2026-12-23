import { Blob as NodeBlob, File as NodeFile } from 'node:buffer';
import { vi } from 'vitest';

/**
 * Test support only: lets the application upload files in a test. The `Request` of the tests is Node's and cannot read
 * the files of this jsdom version ("Vitest cannot read the bytes of a jsdom Blob"), so the application gets the file
 * and form classes of Node, too, as in a browser, where all of them are of one kind. Undone after each test
 * (`unstubGlobals`).
 */
export async function enableUploads(): Promise<void> {
  const { constructor } = await new Response(new URLSearchParams()).formData();
  vi.stubGlobal('FormData', constructor);
  vi.stubGlobal('Blob', NodeBlob);
  vi.stubGlobal('File', NodeFile);
}

/** A file as the user chooses it; create it after `enableUploads`. */
export function fileOf(content: string | Uint8Array<ArrayBuffer>, name: string, type: string): File {
  return new File([content], name, { type });
}
