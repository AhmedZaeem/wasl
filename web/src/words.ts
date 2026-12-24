import type { Locale } from '@tensorpass/aiconnect-react';

export interface Words {
  waiting: string;
  link: string;
  linked: string;
  back: string;
  ended: string;
  replaced: string;
}

const LOCALES: readonly Locale[] = ['en', 'fr', 'he', 'ar', 'zh'];

const ENGLISH: Words = {
  waiting: 'Waiting for the app. This page works from inside it.',
  link: 'Connect your account, then go back to the app.',
  linked: 'Done. Go back to the app.',
  back: 'Back to the app',
  ended: 'This page has ended. Go back to the app to open a new one.',
  replaced: 'This page is open somewhere else. You can close it here.',
};

const ARABIC: Words = {
  waiting: 'بانتظار التطبيق. هالصفحة بتشتغل من جوّاه.',
  link: 'اربط حسابك، وبعدها ارجع للتطبيق.',
  linked: 'تم، ارجع للتطبيق.',
  back: 'ارجع للتطبيق',
  ended: 'هالصفحة خلصت. ارجع للتطبيق وافتح وحدة جديدة.',
  replaced: 'هالصفحة مفتوحة بمكان تاني. فيك تسكّرها من هون.',
};

export function localeOf(tag: string): Locale {
  return LOCALES.find((locale) => locale === tag.slice(0, 2)) ?? 'en';
}

export function wordsOf(locale: Locale): Words {
  return locale === 'ar' ? ARABIC : ENGLISH;
}
