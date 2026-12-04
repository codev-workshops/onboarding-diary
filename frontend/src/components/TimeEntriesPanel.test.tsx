import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { setupServer } from 'msw/node';
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { TimeEntriesPanel, toMinutes } from './TimeEntriesPanel';
import type { TimeEntry } from '../api/timeEntriesApi';

const entry: TimeEntry = {
  id: 'te-1',
  authorId: 'u-recruit',
  authorName: 'Alex Recruit',
  entryDate: '2026-12-02',
  minutes: 90,
  note: 'Pairing',
  canModify: true,
  version: 0,
  createdAt: '2026-12-02T10:00:00Z',
};

let entries: TimeEntry[] = [];
let posted: unknown = null;

const server = setupServer(
  http.get('/api/tasks/t-1/time-entries', () => HttpResponse.json(entries)),
  http.post('/api/tasks/t-1/time-entries', async ({ request }) => {
    posted = await request.json();
    entries = [...entries, { ...entry, id: 'te-2', minutes: 45, note: null }];
    return HttpResponse.json(entries[entries.length - 1], { status: 201 });
  }),
);

beforeAll(() => server.listen({ onUnhandledRequest: 'error' }));
afterEach(() => {
  server.resetHandlers();
  entries = [];
  posted = null;
});
afterAll(() => server.close());

describe('TimeEntriesPanel (US-63)', () => {
  it('converts typed hours to whole minutes within 1 minute to 24 hours', () => {
    expect(toMinutes('1.5')).toBe(90);
    expect(toMinutes('0.25')).toBe(15);
    expect(toMinutes('0')).toBeNull();
    expect(toMinutes('25')).toBeNull();
    expect(toMinutes('abc')).toBeNull();
  });

  it('lists entries with the total and lets the assignee log time', async () => {
    entries = [entry];
    const onTotal = vi.fn();
    const user = userEvent.setup();
    render(<TimeEntriesPanel taskId="t-1" canLog onTotalChange={onTotal} />);

    expect(await screen.findByText('Pairing')).toBeInTheDocument();
    expect(screen.getByText('1h 30m', { selector: 'strong' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Log time' }));
    await user.type(screen.getByLabelText('Hours'), '0.75');
    await user.click(screen.getByRole('button', { name: 'Add' }));

    await waitFor(() => expect(screen.getAllByTestId('time-entry')).toHaveLength(2));
    expect(posted).toMatchObject({ minutes: 45 });
    expect(onTotal).toHaveBeenLastCalledWith(135);
    expect(screen.getByText('2h 15m', { selector: 'strong' })).toBeInTheDocument();
  });

  it('hides Log time and entry actions when the user cannot log', async () => {
    entries = [{ ...entry, canModify: false }];
    render(<TimeEntriesPanel taskId="t-1" canLog={false} />);

    expect(await screen.findByText('Pairing')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Log time' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument();
  });
});
