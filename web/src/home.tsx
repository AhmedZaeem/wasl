import { createClient, mount } from './mount.tsx';
import { HomeScreen } from './screens.tsx';

const client = createClient();

mount((locale) => <HomeScreen client={client} locale={locale} />);
