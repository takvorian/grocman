import { ErrorCode, isApiError, type ApiError } from '@/api';
import { isAnswerLost } from '@/shared/composables/lostAnswer';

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
  /**
   * The user has given up what was sent without an answer (discarded the input, cancelled, began anew, chose another product):
   * whatever is entered from now on is another booking, also the same input. That is final: a request that is still running
   * is given up as well, and is not kept if its answer is lost afterwards (`lost` still tells the page).
   */
  forget(): void;
  /** Something was sent without an answer and can still be repeated. */
  hasUnanswered(): boolean;
  /** Whether this input was sent already without an answer, so that `send` would repeat it. */
  isRepeat(input: string): boolean;
}

/** The answers a booking itself gives: not found, a wrong value, a rule or the state of the stock. */
const ANSWERS_OF_BOOKINGS: readonly number[] = [400, 404, 409, 422];
/** 4xx of these codes say nothing about it: a lock that was waited for too long, or an answer that is not of the application. */
const NO_ANSWERS: readonly string[] = [ErrorCode.CONCURRENT_MODIFICATION, ErrorCode.UNEXPECTED_RESPONSE];

/** D72: a conflict that names the version of an entry is found by the booking itself, unlike a lock that was waited for too long. */
const namesVersion = ({ fieldErrors }: ApiError): boolean => fieldErrors.some(({ field }) => /(^|\.)version$/.test(field));

const isAnswerOfBooking = (error: unknown): boolean => isApiError(error) && ANSWERS_OF_BOOKINGS.includes(error.status)
  && (!NO_ANSWERS.includes(error.code) || namesVersion(error));

/**
 * FM-BK-6, D54: sends a booking exactly once. The key belongs to one request: it is made when a booking is sent for the first
 * time.
 *
 * It is kept, together with the very body it was sent with, when the answer to that first request is lost (network, timeout,
 * 5xx). Sending the same input again then repeats the request, byte for byte: whatever happened to the first one, it is booked
 * once, and the answer is that of the first. Another input meanwhile is another booking with a key of its own (the user is told
 * that nobody knows about the first); going back to the first input goes back to its key.
 *
 * A key that is kept ends only with
 * - a booking that was answered, whichever: the same input again is another booking;
 * - a refusal by the booking itself (400, 404, 409, 422) of its repetition. The server looks the key up before anything else of
 *   the booking (`BookingRequests.once`) and answers a request that was booked with its first answer, so a refusal proves that
 *   it was not. What is refused before that is the form of the request alone, which is that of the first one;
 * - `forget`: the user has given it up.
 *
 * It outlasts every answer that says nothing about the first request: 401 and 403 of the security layer (it answers before the
 * key is looked up), 429, 5xx, network, and 409 `CONCURRENT_MODIFICATION` (the first request may still be running) unless that names the
 * version of an entry: the versions are compared after the key was looked up.
 *
 * A request that is refused at once leaves no key behind, here as on the server: the next one is built anew.
 */
export function createBookingSender<Body, Answer>({ post, lost }: BookingSenderOptions<Body, Answer>):
  BookingSender<Body, Answer> {
  const unanswered = new Map<string, { key: string; body: Body }>();
  /** How often the user has given up. */
  let givenUp = 0;
  return {
    isRepeat: (input) => unanswered.has(input),
    hasUnanswered: () => unanswered.size > 0,
    forget() {
      givenUp += 1;
      unanswered.clear();
    },
    async send(input, build) {
      const before = givenUp;
      const repeated = unanswered.get(input);
      const request = repeated ?? { key: newIdempotencyKey(), body: await build() };
      try {
        const answer = await post(request.body, { 'Idempotency-Key': request.key });
        unanswered.clear();
        return answer;
      } catch (error) {
        if (isAnswerLost(error)) {
          if (givenUp === before) {
            unanswered.set(input, request);
          }
          lost?.(error);
        } else if (isAnswerOfBooking(error)) {
          unanswered.delete(input);
        }
        throw error;
      }
    },
  };
}
