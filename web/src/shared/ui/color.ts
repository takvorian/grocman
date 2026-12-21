/** A colour as the API takes it: `#` and six hex digits (`#C0392B`, either case). */
export const HEX_COLOR = /^#[0-9A-Fa-f]{6}$/;

/** Black and white: for every background one of them reaches at least 4.58:1 (WCAG AA 4.5:1). */
const DARK_TEXT = '#000000';
const LIGHT_TEXT = '#ffffff';
const FLARE = 0.05;
const CHANNEL_MAX = 255;
const LINEAR_LIMIT = 0.04045;
const LINEAR_DIVISOR = 12.92;
const GAMMA_OFFSET = 0.055;
const GAMMA_DIVISOR = 1.055;
const GAMMA = 2.4;
const RED_WEIGHT = 0.2126;
const GREEN_WEIGHT = 0.7152;
const BLUE_WEIGHT = 0.0722;
const HEX_RADIX = 16;
/** WCAG 2: relative luminance of the two text colours. */
const DARK_TEXT_LUMINANCE = luminance(DARK_TEXT);
const LIGHT_TEXT_LUMINANCE = 1;

export function isHexColor(value: string): boolean {
  return HEX_COLOR.test(value);
}

function linear(channel: number): number {
  const value = channel / CHANNEL_MAX;
  return value <= LINEAR_LIMIT ? value / LINEAR_DIVISOR : ((value + GAMMA_OFFSET) / GAMMA_DIVISOR) ** GAMMA;
}

/** WCAG 2 relative luminance of a `#RRGGBB` colour (0 black … 1 white). */
export function luminance(hex: string): number {
  const [red, green, blue] = [1, 3, 5].map((start) => parseInt(hex.substring(start, start + 2), HEX_RADIX));
  return RED_WEIGHT * linear(red ?? 0) + GREEN_WEIGHT * linear(green ?? 0) + BLUE_WEIGHT * linear(blue ?? 0);
}

/** WCAG 2 contrast ratio of two luminances (1 … 21). */
export function contrastRatio(first: number, second: number): number {
  const [lighter, darker] = first > second ? [first, second] : [second, first];
  return (lighter + FLARE) / (darker + FLARE);
}

/**
 * The text colour (dark or white) with the higher contrast on a background of this colour, so a label on any colour
 * the user picks stays readable in the light and the dark scheme alike (FM-K-1: keys as coloured markers).
 */
export function readableTextColor(background: string): string {
  const own = luminance(background);
  return contrastRatio(own, DARK_TEXT_LUMINANCE) >= contrastRatio(own, LIGHT_TEXT_LUMINANCE) ? DARK_TEXT : LIGHT_TEXT;
}
