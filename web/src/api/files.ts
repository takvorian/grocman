import type { DownloadData, GetProductQrCodeData } from './generated/types.gen';

/** The paths are checked against the contract. */
const CONTENT_PATH: DownloadData['url'] = '/api/v1/files/{id}';
const QR_CODE_PATH: GetProductQrCodeData['url'] = '/api/v1/products/{id}/qr-code';

/** E6: where the browser itself loads the content of a stored file, for the `src` of a picture. */
export function fileUrl(id: number): string {
  return CONTENT_PATH.replace('{id}', String(id));
}

/** FM-QR-1: the QR code of a product as a vector picture (SVG) with its quiet zone, for the `src` of a picture. */
export function productQrCodeUrl(productId: number): string {
  return QR_CODE_PATH.replace('{id}', String(productId));
}
