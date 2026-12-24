import type { Locale } from '@tensorpass/aiconnect-react';

export interface Words {
  waiting: string;
  link: string;
  linked: string;
}

const LOCALES: readonly Locale[] = ['en', 'fr', 'he', 'ar', 'zh'];

const ENGLISH: Words = {
  waiting: 'Waiting for the app. This page works from inside it.',
  link: 'Connect your account, then go back to the app.',
  linked: 'Done. Go back to the app.',
};

const ARABIC: Words = {
  waiting: 'بانتظار التطبيق. هالصفحة بتشتغل من جوّاه.',
  link: 'اربط حسابك، وبعدها ارجع للتطبيق.',
  linked: 'تم، ارجع للتطبيق.',
};

export function localeOf(tag: string): Locale {
  return LOCALES.find((locale) => locale === tag.slice(0, 2)) ?? 'en';
}

export function wordsOf(locale: Locale): Words {
  return locale === 'ar' ? ARABIC : ENGLISH;
}
