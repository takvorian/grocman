export { FACTOR_FRACTION_DIGITS, FACTOR_INTEGER_DIGITS } from '@/shared/units/limits';
/** D36 (h): the longest shelf life in days (backend `ShelfLife.MAX_DAYS`). */
export const MAX_DUE_DAYS = 36_500;
/** W09.3: the most products of one copy (backend `TransitionCopyRequest`). */
export const MAX_COPY_PRODUCTS = 500;
/** W09.3: the names a sentence gives before it only counts: a household can have hundreds of products. */
export const NAMES_IN_SENTENCE = 5;
