import { ErrorCode, isApiError } from '@/api';
import { isAnswerLost, isRefusal } from '@/shared/composables/lostAnswer';

/** The header every booking is sent with (FM-BK-6, D54). */
export type IdempotencyHeaders = Readonly<{ 'Idempotency-Key': string }>;

const UUID_BYTES = 16;
const HEX = 16;
const VERSION_BYTE = 6;
const VARIANT_BYTE = 8;

/**
 * A random UUID (version 4). Not `crypto.randomUUID()`: browsers offer it only on https and localhost, and a household may
 * use plain http in its own network.
 */
export function newIdempotencyKey(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(UUID_BYTES));
  bytes[VERSION_BYTE] = ((bytes[VERSION_BYTE] ?? 0) & 0x0f) | 0x40;
  bytes[VARIANT_BYTE] = ((bytes[VARIANT_BYTE] ?? 0) & 0x3f) | 0x80;
  const hex = [...bytes].map((byte) => byte.toString(HEX).padStart(2, '0')).join('');
  return hex.replace(/^(.{8})(.{4})(.{4})(.{4})(.{12})$/, '$1-$2-$3-$4-$5');
}

export interface BookingSenderOptions<Body, Answer> {
  /** The request itself: passes body and headers to the operation. */
  post: (body: Body, headers: IdempotencyHeaders) => Promise<Answer>;
  /** The answer to the booking was lost: nobody knows whether it was booked. Runs before `send` rejects with `error`. */
  lost?: (error: unknown) => void;
}

export interface BookingSender<Body, Answer> {
  /**
   * Books. `input` is everything the user entered, as one text; `build` makes the request of it and is asked only for a new
   * booking (what it throws goes on; nothing was sent then).
   */
  send(input: string, build: () => Body | Promise<Body>): Promise<Answer>;
  /** Whether this input was sent already without an answer, so that `send` would repeat it. */
  isRepeat(input: string): boolean;
}

/**
 * FM-BK-6, D54: sends a booking exactly once. The key belongs to one request: it is made when a booking is sent for the
 * first time and kept, together with the very body it was sent with, while its answer is lost (network, timeout, 5xx).
 * Sending the same input again then repeats that request, byte for byte: whatever happened to the first one, it is booked
 * once, and the answer is that of the first. There is a new key
 * - after every booking that was answered: the same input again is another booking;
 * - for another input: it is another booking, also when the answer before was lost (which the user is told); going back to
 *   the first input goes back to its key;
 * - after a refusal: the server keeps no key of a refused request, and the request is built anew. Only a repetition that is
 *   refused with `CONCURRENT_MODIFICATION` keeps its key, because the first request may still be running.
 */
export function createBookingSender<Body, Answer>({ post, lost }: BookingSenderOptions<Body, Answer>):
  BookingSender<Body, Answer> {
  const unanswered = new Map<string, { key: string; body: Body }>();
  return {
    isRepeat: (input) => unanswered.has(input),
    async send(input, build) {
      const repeated = unanswered.get(input);
      const request = repeated ?? { key: newIdempotencyKey(), body: await build() };
      try {
        const answer = await post(request.body, { 'Idempotency-Key': request.key });
        unanswered.clear();
        return answer;
      } catch (error) {
        if (isAnswerLost(error)) {
          unanswered.set(input, request);
          lost?.(error);
        } else if (isRefusal(error) && !isApiError(error, ErrorCode.CONCURRENT_MODIFICATION)) {
          unanswered.delete(input);
        }
        throw error;
      }
    },
  };
}
