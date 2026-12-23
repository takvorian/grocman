/** One option of a choice: the value, its label and an optional short form and language of the label. */
export interface ChoiceOption {
  value: string;
  label: string;
  /** Shown instead of the label where space is short (`DE`); the label stays the accessible name. */
  short?: string;
  /** Language of the label (`lang`), e.g. language names in their own language. */
  lang?: string;
  /** `#RRGGBB`: `UiMultiSelect` shows the label on this colour (FM-K-4: tags). */
  color?: string;
}
