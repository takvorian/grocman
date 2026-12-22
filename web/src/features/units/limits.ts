/** The longest name and plural of a unit (backend `Unit.NAME_MAX_LENGTH`). */
export const UNIT_NAME_MAX_LENGTH = 100;
/** The longest abbreviation of a unit (backend `Unit.ABBREVIATION_MAX_LENGTH`). */
export const UNIT_ABBREVIATION_MAX_LENGTH = 20;
/** The longest description of a unit (backend `Unit.DESCRIPTION_MAX_LENGTH`). */
export const UNIT_DESCRIPTION_MAX_LENGTH = 500;
/** The decimal places a unit can show (backend `Unit.MIN_DECIMALS` to `Unit.MAX_DECIMALS`). */
export const UNIT_DECIMALS = [0, 1, 2, 3] as const;
/** The longest note of a conversion (backend `UnitConversion.NOTE_MAX_LENGTH`). */
export const CONVERSION_NOTE_MAX_LENGTH = 500;
/** A conversion factor is stored as DECIMAL(18,6) (backend `@Factor`). */
export const FACTOR_INTEGER_DIGITS = 12;
export const FACTOR_FRACTION_DIGITS = 6;
