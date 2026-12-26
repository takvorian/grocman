import { render, screen } from '@testing-library/vue';
import { describe, expect, it } from 'vitest';
import UiExternalLink from './UiExternalLink.vue';
import { webAddress } from './webAddress';

describe('links to pages a service names (D34 (b))', () => {
  it.each(['https://food.example.org/product/1', 'http://food.example.org', 'HTTPS://Food.Example.org/a?b=c#d',
    'https://food.example.org:8443/@milk?by=a@b#c@d', 'https://food.example.org?a@b'])(
    'D34 (b): %s is linked as it is', (address) => {
      expect(webAddress(address)).toBe(address);
    });

  it.each(['javascript:alert(1)', 'JavaScript:alert(1)', ' javascript:alert(1)', 'java\nscript:alert(1)',
    'data:text/html,<script>alert(1)</script>', '/product/1', 'product/1', '//food.example.org', ' https://food.example.org',
    '\thttps://food.example.org', 'https:food.example.org', 'https://', 'https:///food', 'https://[broken', 'ftp://food.example.org',
    'https://user:pw@food.example.org/', 'https://user@food.example.org', 'https://food.example.org@other.example/',
    'https://@food.example.org/', 'https://food.example.org\\@other.example/', 'https://food.example.org\t@other.example/',
    ''])('D34 (b): %j is not linked', (address) => {
    expect(webAddress(address)).toBeUndefined();
  });

  it('D34 (b): the page opened learns nothing about the user; what is no address is shown as text', async () => {
    const { rerender } = render(UiExternalLink, { props: { address: 'https://food.example.org/1' },
      slots: { default: 'Milk' } });
    const link = screen.getByRole('link', { name: 'Milk' });
    expect(link).toHaveAttribute('href', 'https://food.example.org/1');
    expect(link).toHaveAttribute('rel', 'noopener noreferrer');
    await rerender({ address: 'JavaScript:alert(1)' });
    expect(screen.queryByRole('link')).toBeNull();
    expect(screen.getByText('Milk')).toBeInTheDocument();
  });
});
