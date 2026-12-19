/**
 * D10: the UI kit of the application. Features use these components and never import OpenVue themselves, so that a
 * change of the library stays in this folder. Add a component here when a feature needs it.
 */
export { default as Button } from 'openvue/button';
export { default as Checkbox } from 'openvue/checkbox';
export { default as Drawer } from 'openvue/drawer';
export { default as InputText } from 'openvue/inputtext';
export { default as Menu } from 'openvue/menu';
export { default as Message } from 'openvue/message';
export { default as Select } from 'openvue/select';
export { default as SelectButton } from 'openvue/selectbutton';
export type { MenuItem } from 'openvue/menuitem';
export { default as AppIcon } from './AppIcon.vue';
export { default as AppLogo } from './AppLogo.vue';
export { default as FieldErrors } from './FieldErrors.vue';
export { installUiKit } from './install';
