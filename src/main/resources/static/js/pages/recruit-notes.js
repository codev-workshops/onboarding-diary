import { initPage, pageHeader } from '../layout.js';
import { el, clear, queryParam } from '../ui.js';
import { mountEntryList, TYPES } from '../entries.js';

const user = await initPage({ roles: ['NEW_RECRUIT'], active: 'notes' });
const openNew = queryParam('new') === '1';
const app = document.getElementById('app');
const listHost = el('div');
clear(app, pageHeader(TYPES.notes.plural, 'Links, acronyms, people to meet. Visible to your manager.'), listHost);
const list = mountEntryList(listHost, { type: 'notes', user, canCreate: true });
if (openNew) list.openCreate();
