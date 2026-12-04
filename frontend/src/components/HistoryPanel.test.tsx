import { describe, expect, it, vi, beforeEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { HistoryPanel } from './HistoryPanel';

const mockList = vi.fn();
vi.mock('../api/historyApi', () => ({
  listHistory: (...args: unknown[]) => mockList(...args),
}));

const entry = (id: string, field: string, oldValue: string | null, newValue: string | null) => ({
  id,
  actorId: 'u-1',
  actorName: 'Morgan Manager',
  actorRole: 'MANAGER',
  occurredAt: '2026-12-03T10:00:00Z',
  field,
  oldValue,
  newValue,
});

const page = (content: unknown[], last: boolean) => ({
  content,
  page: 0,
  size: 20,
  totalElements: content.length,
  totalPages: 1,
  first: true,
  last,
});

describe('HistoryPanel (US-62)', () => {
  beforeEach(() => vi.clearAllMocks());

  it('lists changes newest first with actor, old and new values, and loads more pages', async () => {
    const user = userEvent.setup();
    mockList
      .mockResolvedValueOnce(page([entry('h-2', 'Status', 'To Do', 'Blocked'), entry('h-1', 'Linked issue', null, 'VPN broken')], false))
      .mockResolvedValueOnce(page([entry('h-0', 'Created', null, 'Read the handbook')], true));
    render(<HistoryPanel parent="tasks" parentId="t-1" />);

    expect(await screen.findByText('Status changed')).toBeInTheDocument();
    expect(screen.getByText('To Do')).toBeInTheDocument();
    expect(screen.getByText('Blocked')).toBeInTheDocument();
    expect(screen.getByText('Linked issue added')).toBeInTheDocument();
    expect(screen.getAllByText(/Morgan Manager \(Manager\)/)).toHaveLength(2);

    await user.click(screen.getByRole('button', { name: 'Load more' }));
    expect(await screen.findByText('Read the handbook')).toBeInTheDocument();
    expect(mockList).toHaveBeenLastCalledWith('tasks', 't-1', 1, 20);
    expect(screen.queryByRole('button', { name: 'Load more' })).not.toBeInTheDocument();
  });

  it('waits until its tab is active', async () => {
    mockList.mockResolvedValue(page([], true));
    const { rerender } = render(<HistoryPanel parent="notes" parentId="n-1" active={false} />);
    expect(mockList).not.toHaveBeenCalled();
    rerender(<HistoryPanel parent="notes" parentId="n-1" active />);
    expect(await screen.findByText('No history yet.')).toBeInTheDocument();
  });
});
