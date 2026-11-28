import { initPage, pageHeader } from '../layout.js';
import { el, clear, queryParam } from '../ui.js';
import { mountEntryList, TYPES } from '../entries.js';

const user = await initPage({ roles: ['NEW_RECRUIT'], active: 'tasks' });
const openNew = queryParam('new') === '1';
const app = document.getElementById('app');
const listHost = el('div');
clear(app, pageHeader(TYPES.tasks.plural, 'Everything you worked on during onboarding.'), listHost);
const list = mountEntryList(listHost, { type: 'tasks', user, canCreate: true });
if (openNew) list.openCreate();
