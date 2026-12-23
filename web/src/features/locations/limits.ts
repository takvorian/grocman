/** The longest name of a location or container type (backend `NAME_MAX_LENGTH` of both). */
export const NAME_MAX_LENGTH = 100;
/** The longest description of a location and note of a container type (backend `LocationRequest`, `ContainerType`). */
export const TEXT_MAX_LENGTH = 500;
/** An empty weight and a capacity are stored as DECIMAL(15,4) (backend `@Amount`). */
export const AMOUNT_INTEGER_DIGITS = 11;
export const AMOUNT_FRACTION_DIGITS = 4;
