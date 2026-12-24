import { createClient, mount } from './mount.tsx';
import { SheetScreen } from './screens.tsx';
import { SheetLink } from './sheetLink.ts';

const client = createClient();
const link = new SheetLink(client, location.hostname);
window.addEventListener('message', (event) => link.accept(event));

mount((locale) => <SheetScreen client={client} link={link} locale={locale} />);
