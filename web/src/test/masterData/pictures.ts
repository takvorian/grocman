import { invalid, type Violation } from './masterDataServer';

/** Test support only: what a test file contains in place of a picture (backend `PictureImages`): the formats taken. */
const PICTURES = ['PNG', 'JPEG', 'GIF'];
/** Why the server refuses the others. */
const REFUSED_PICTURES: Record<string, Violation> = {
  '': { field: 'file', code: 'FILE_EMPTY' },
  COMPLEX: { field: 'file', code: 'IMAGE_TOO_COMPLEX' },
  HUGE: { field: 'file', code: 'IMAGE_TOO_LARGE', args: ['16,384', '50,000,000'] },
  BROKEN: { field: 'file', code: 'IMAGE_UNREADABLE' },
};

/** The answer to an upload whose file is no picture the server takes; it is checked before the record. */
export async function refusedPicture(request: Request): Promise<Response | undefined> {
  const content = await ((await request.formData()).get('file') as File).text();
  return PICTURES.includes(content) ? undefined : invalid(REFUSED_PICTURES[content]
    ?? { field: 'file', code: 'FILE_TYPE_NOT_ALLOWED', args: ['image/png, image/jpeg, image/gif'] });
}
