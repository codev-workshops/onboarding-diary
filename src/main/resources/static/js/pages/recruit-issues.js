import { initPage, pageHeader } from '../layout.js';
import { el, clear, queryParam } from '../ui.js';
import { mountEntryList, TYPES } from '../entries.js';

const user = await initPage({ roles: ['NEW_RECRUIT'], active: 'issues' });
const openNew = queryParam('new') === '1';
const app = document.getElementById('app');
const listHost = el('div');
clear(app, pageHeader(TYPES.issues.plural, 'Blockers and problems — your manager can see these.'), listHost);
const list = mountEntryList(listHost, { type: 'issues', user, canCreate: true });
if (openNew) list.openCreate();
