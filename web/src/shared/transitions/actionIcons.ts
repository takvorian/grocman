import type { ActionResponse } from '@/api';
import type { IconName } from '@/shared/ui';

/** The picture of every symbol the contract offers. */
export const ACTION_ICON_NAMES: Readonly<Record<ActionResponse['icon'], IconName>> = {
  COOK: 'actionCook', BAKE: 'actionBake', FRY: 'actionFry', GRILL: 'actionGrill', STEAM: 'actionSteam',
  BLANCH: 'actionBlanch', FREEZE: 'actionFreeze', THAW: 'actionThaw', SOAK: 'actionSoak', CUT: 'actionCut',
  PEEL: 'actionPeel', GRATE: 'actionGrate', MIX: 'actionMix', PORTION: 'actionPortion', MARINATE: 'actionMarinate',
  PICKLE: 'actionPickle', FERMENT: 'actionFerment', DRY: 'actionDry', OPEN: 'actionOpen', OTHER: 'actionOther',
};
