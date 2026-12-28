/** A part of a settings page with a heading of its own (W23.2: mail server, sender, events, …). */
export interface SettingGroup {
  /** Names the slot `after-<id>` of `<SettingEntriesForm>`: what stands below the settings of the group. */
  readonly id: string;
  readonly legend: string;
  /** The keys of its settings; they are shown in the order of the texts table. */
  readonly keys: readonly string[];
  /**
   * The settings are sets of the same enum and are shown as one table of check boxes, a row for each; the text is the
   * head of the first column, which names the settings ("Event").
   */
  readonly table?: string;
}
