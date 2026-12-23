import type { DownloadData } from './generated/types.gen';

/** The path is checked against the contract. */
const CONTENT_PATH: DownloadData['url'] = '/api/v1/files/{id}';

/** E6: where the browser itself loads the content of a stored file, for the `src` of a picture. */
export function fileUrl(id: number): string {
  return CONTENT_PATH.replace('{id}', String(id));
}
