import { vi } from 'vitest';

/** Test support only: a file the page offered for download. */
export interface Download {
  name: string;
  /** As bytes would say it: with the byte-order mark, if any. */
  text: string;
}

/** Catches the files offered from now on; jsdom downloads nothing. `vi.restoreAllMocks()` ends it. */
export function catchDownloads(): Download[] {
  const downloads: Download[] = [];
  const blobs = new Map<string, Blob>();
  Object.assign(URL, {
    createObjectURL: (blob: Blob) => {
      const url = `blob:test/${blobs.size + 1}`;
      blobs.set(url, blob);
      return url;
    },
    revokeObjectURL: () => undefined,
  });
  vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function click(this: HTMLAnchorElement) {
    void blobs.get(this.href)?.arrayBuffer().then((buffer) =>
      downloads.push({ name: this.download, text: new TextDecoder('utf-8', { ignoreBOM: true }).decode(buffer) }));
  });
  return downloads;
}
