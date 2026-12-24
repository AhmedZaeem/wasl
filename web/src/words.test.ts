import { expect, test } from 'vitest';
import { localeOf, wordsOf } from './words.ts';

test.each([['ar-PS', 'ar'], ['fr', 'fr'], ['de-DE', 'en'], ['', 'en']])('picks a language for %s', (tag, locale) => {
  expect(localeOf(tag)).toBe(locale);
});

test('has its own words in Arabic and falls back to English', () => {
  expect(wordsOf('ar').linked).toBe('تم، ارجع للتطبيق.');
  expect(wordsOf('fr')).toBe(wordsOf('en'));
});
