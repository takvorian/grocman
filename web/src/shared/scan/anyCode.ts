import { textKey } from '@/shared/i18n';
import { codeOf, isCode } from './codeText';
import type { CodeCheck } from './useCameraScan';

/**
 * FM-QR-2: for a place that takes barcodes and the codes of labels alike, whose product the server finds. Refuses only
 * what is neither, such as the address of its maker on a package.
 */
export const anyCode: CodeCheck = (code) => (isCode(codeOf(code)) ? undefined
  : { code: 'NO_CODE', key: textKey('web.scan.noCode') });
