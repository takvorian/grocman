import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { openMenu } from './pageActions';

describe('helpers of page tests (Q-QA-2)', () => {
  it('Q-QA-2: a button whose menu is not on the page is named at once', async () => {
    const button = document.createElement('button');
    button.setAttribute('aria-label', 'Actions for Fridge');
    button.setAttribute('aria-expanded', 'true');
    document.body.append(button);
    await expect(openMenu(userEvent.setup(), button)).rejects.toThrow('no menu of the button "Actions for Fridge"');
    button.remove();
  });
});
