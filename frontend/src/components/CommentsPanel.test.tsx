import { describe, expect, it, vi, beforeEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { CommentsPanel } from './CommentsPanel';

const mockList = vi.fn();
const mockUpdate = vi.fn();
const mockDelete = vi.fn();
vi.mock('../api/commentsApi', () => ({
  listComments: (...args: unknown[]) => mockList(...args),
  addComment: vi.fn(),
  updateComment: (...args: unknown[]) => mockUpdate(...args),
  deleteComment: (...args: unknown[]) => mockDelete(...args),
}));

const base = {
  authorRole: 'RECRUIT',
  createdAt: '2026-12-03T10:00:00Z',
  updatedAt: '2026-12-03T10:00:00Z',
  edited: false,
  editableUntil: '2026-12-03T10:15:00Z',
  version: 0,
};

describe('CommentsPanel (US-60)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockList.mockResolvedValue([
      { ...base, id: 'c-1', authorId: 'u-1', authorName: 'Riley Recruit', body: 'Mine', canModify: true },
      { ...base, id: 'c-2', authorId: 'u-2', authorName: 'Morgan Manager', authorRole: 'MANAGER', body: 'Theirs', canModify: false },
    ]);
  });

  it('lets the author edit and delete only their own comment within the window', async () => {
    const user = userEvent.setup();
    render(<CommentsPanel parent="tasks" parentId="t-1" canComment />);
    expect(await screen.findByText('Mine')).toBeInTheDocument();
    expect(screen.getAllByRole('button', { name: 'Edit' })).toHaveLength(1);
    expect(screen.getByText('You can edit or delete your comment for 15 minutes. 0/2000')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Edit' }));
    const field = screen.getByLabelText('Edit comment');
    await user.clear(field);
    await user.type(field, 'Mine, fixed');
    mockUpdate.mockResolvedValue({});
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(mockUpdate).toHaveBeenCalledWith('c-1', 'Mine, fixed', 0);

    mockDelete.mockResolvedValue(undefined);
    await user.click(await screen.findByRole('button', { name: 'Delete' }));
    expect(mockDelete).toHaveBeenCalledWith('c-1', 0);
  });

  it('is read-only for Admins and closed records', async () => {
    render(<CommentsPanel parent="tasks" parentId="t-1" canComment={false} closedText="Completed tasks accept no new comments." />);
    expect(await screen.findByText('Theirs')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Post comment' })).not.toBeInTheDocument();
    expect(screen.getByText('Completed tasks accept no new comments.')).toBeInTheDocument();
  });
});
