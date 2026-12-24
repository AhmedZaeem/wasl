import { AiConnect } from '@tensorpass/aiconnect';
import type { Locale } from '@tensorpass/aiconnect-react';
import type { ReactNode } from 'react';
import { createRoot } from 'react-dom/client';
import '@tensorpass/aiconnect-react/styles.css';
import './site.css';
import { appOrigins } from './appOrigins.ts';
import { localeOf } from './words.ts';

declare const SITE_KEY: string | undefined;
declare const ANDROID_PACKAGES: string[];
declare const OPENROUTER_MODEL: string | undefined;

export const APPS = appOrigins(location.hostname, ANDROID_PACKAGES);

export function createClient(): AiConnect {
  return new AiConnect({ siteKey: SITE_KEY, openRouterModel: OPENROUTER_MODEL });
}

export function mount(screen: (locale: Locale) => ReactNode): void {
  const locale = localeOf(navigator.language);
  document.documentElement.lang = locale;
  document.documentElement.dir = locale === 'ar' || locale === 'he' ? 'rtl' : 'ltr';
  createRoot(document.getElementById('root') as HTMLElement).render(screen(locale));
}
