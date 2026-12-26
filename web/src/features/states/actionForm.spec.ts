// @vitest-environment node
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, expect, it } from 'vitest';
import { ACTION_ICON_NAMES } from '@/shared/transitions';
import { actionBody } from './actionForm';

interface Contract {
  components: { schemas: { ActionResponse: { properties: { icon: { enum: string[] } } } } };
}

/** The symbols of the contract and the picture of each. */
const PICTURES = {
  COOK: 'actionCook', BAKE: 'actionBake', FRY: 'actionFry', GRILL: 'actionGrill', STEAM: 'actionSteam',
  BLANCH: 'actionBlanch', FREEZE: 'actionFreeze', THAW: 'actionThaw', SOAK: 'actionSoak', CUT: 'actionCut',
  PEEL: 'actionPeel', GRATE: 'actionGrate', MIX: 'actionMix', PORTION: 'actionPortion', MARINATE: 'actionMarinate',
  PICKLE: 'actionPickle', FERMENT: 'actionFerment', DRY: 'actionDry', OPEN: 'actionOpen', OTHER: 'actionOther',
};

describe('the values of an action (W09.1)', () => {
  it.each(Object.entries(PICTURES))('W09.1: the symbol %s has the picture %s', (icon, picture) => {
    expect(ACTION_ICON_NAMES).toHaveProperty(icon, picture);
  });

  it('W09.1: every symbol of the contract has a picture, and no other', () => {
    const contract = JSON.parse(readFileSync(resolve(process.cwd(), '../backend/openapi/openapi.json'), 'utf8')) as
      Contract;
    expect(Object.keys(ACTION_ICON_NAMES).sort())
      .toEqual([...contract.components.schemas.ActionResponse.properties.icon.enum].sort());
  });

  it('W09.1: the name is sent without white space around it', () => {
    expect(actionBody({ name: '  Slow cook ', icon: 'COOK', defaultStateId: '', active: true }).name).toBe('Slow cook');
  });
});
