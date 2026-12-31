/**
 * D10: the UI kit of the application. Everything outside this folder uses only these components and types; none of
 * them exposes a prop, slot, type or CSS class of OpenVue, so a change of the library stays in this folder. A
 * component is wrapped here when the application first needs it (complex ones, such as the data table, once in their
 * shared building block); keep the wrappers thin.
 */
export { default as AppLogo } from './AppLogo.vue';
export { DIALOG_ACTIONS_CLASS, LAYER, NOTICE_AREA_HEIGHT, OUTSIDE_MODALS, PAGE_LAYER_LIMIT } from './layers';
export { isCovered, isTopModal, keepFocusInModal, returnFocusToModal } from './modal';
export { default as FieldErrors, type FieldMessage } from './FieldErrors.vue';
export { default as UiBadge, type BadgeTone } from './UiBadge.vue';
export { default as UiButton, type ButtonVariant } from './UiButton.vue';
export { default as UiChartMarker } from './UiChartMarker.vue';
export { default as UiCheckbox } from './UiCheckbox.vue';
export { default as UiCheckboxGroup } from './UiCheckboxGroup.vue';
export { default as UiColorField } from './UiColorField.vue';
export { default as UiColorMarker } from './UiColorMarker.vue';
export { default as UiComboField } from './UiComboField.vue';
export { default as UiDateField } from './UiDateField.vue';
export { default as UiDateTimeField } from './UiDateTimeField.vue';
export { default as UiDecimalField } from './UiDecimalField.vue';
export { default as UiDialog } from './UiDialog.vue';
export { default as UiDrawer } from './UiDrawer.vue';
export { default as UiExternalLink } from './UiExternalLink.vue';
export { default as UiFileField } from './UiFileField.vue';
export { default as UiIcon } from './UiIcon.vue';
export { default as UiIconChoice, type IconOption } from './UiIconChoice.vue';
export { default as UiLiveRegion } from './UiLiveRegion.vue';
export { default as UiMenuButton } from './UiMenuButton.vue';
export { default as UiMessage, type MessageTone } from './UiMessage.vue';
export { default as UiMultiSelect } from './UiMultiSelect.vue';
export { usePopupClosing, type PopupOptions } from './popup';
export { default as UiOrderableList } from './UiOrderableList.vue';
export { default as UiPageHeader } from './UiPageHeader.vue';
export { default as UiProgress } from './UiProgress.vue';
export { default as UiQrCode } from './UiQrCode.vue';
export { default as UiRadioGroup } from './UiRadioGroup.vue';
export { default as UiSegmented } from './UiSegmented.vue';
export { default as UiSelect } from './UiSelect.vue';
export { default as UiSelectField } from './UiSelectField.vue';
export { default as UiTabs, type TabItem } from './UiTabs.vue';
/** W05.1: marks an input whose value was filled in for the user; its hint says from where. */
export const PREFILLED_FIELD_CLASS = 'ui-field-prefilled';
export { default as UiTextArea } from './UiTextArea.vue';
export { default as UiTextField } from './UiTextField.vue';
export { default as UiTimeChart } from './UiTimeChart.vue';
export { default as UiTimeField } from './UiTimeField.vue';
export { ANNOUNCEMENT_DELAY_MS, useAnnouncer, type Announcer } from './announcer';
export type { ChoiceOption } from './choice';
export { HEX_COLOR, isHexColor } from './color';
export type { IconName } from './icons';
export type { MenuAction, MenuEntry, MenuGroup, MenuSeparator } from './menu';
export { installUiKit } from './install';
export { moveItem, type OrderableTexts } from './orderable';
export type { ChartPeriod, ChartPoint, ChartPointKind, ChartSeries } from './timeChart';
