import { describe, expect, it, vi, beforeEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ThemeProvider } from '@mui/material';
import { appTheme } from '../../theme/theme';
import { AdditionalNotesPage } from './AdditionalNotesPage';
import { NoteDetailPage } from './NoteDetailPage';
import type { NoteItem } from '../../api/notesApi';
import type { UserProfile } from '../../api/types';

const mockUseAuth = vi.fn();
vi.mock('../../api/historyApi', () => ({
  listHistory: () =>
    Promise.resolve({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0, first: true, last: true }),
}));

vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => mockUseAuth(),
}));

const mockListNotes = vi.fn();
const mockGetNote = vi.fn();
const mockUpdateNote = vi.fn();
const mockShareNote = vi.fn();
const mockCloseNote = vi.fn();
const mockCreateNote = vi.fn();
const mockDeleteNote = vi.fn();
const mockDownloadNotesCsv = vi.fn();

vi.mock('../../api/notesApi', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/notesApi')>();
  return {
    ...actual,
    listNotes: (...args: unknown[]) => mockListNotes(...args),
    getNote: (...args: unknown[]) => mockGetNote(...args),
    updateNote: (...args: unknown[]) => mockUpdateNote(...args),
    shareNote: (...args: unknown[]) => mockShareNote(...args),
    closeNote: (...args: unknown[]) => mockCloseNote(...args),
    createNote: (...args: unknown[]) => mockCreateNote(...args),
    deleteNote: (...args: unknown[]) => mockDeleteNote(...args),
    downloadNotesCsv: (...args: unknown[]) => mockDownloadNotesCsv(...args),
  };
});

vi.mock('../../api/adminApi', () => ({
  listDepartments: vi.fn().mockResolvedValue([]),
  listRecruits: vi.fn().mockResolvedValue([]),
}));

const recruitUser: UserProfile = {
  id: 'u-recruit',
  email: 'recruit@example.com',
  name: 'Rohan Recruit',
  role: 'RECRUIT',
  accountStatus: 'ACTIVE',
  departmentId: 'dept-1',
  departmentName: 'Engineering',
  managerId: 'u-mgr',
  managerName: 'Maya Manager',
  startDate: '2026-12-01',
  version: 0,
};

const managerUser: UserProfile = {
  ...recruitUser,
  id: 'u-mgr',
  email: 'manager@example.com',
  name: 'Maya Manager',
  role: 'MANAGER',
  managerId: null,
  managerName: null,
};

const privateNote: NoteItem = {
  id: 'note-1',
  ownerId: 'u-recruit',
  ownerName: 'Rohan Recruit',
  ownerEmail: 'recruit@example.com',
  entryDate: '2026-12-03',
  title: 'Architecture notes',
  content: 'Key service boundaries.',
  tags: ['backend', 'liquibase'],
  status: 'PRIVATE',
  departmentId: null,
  departmentName: null,
  managerId: null,
  managerName: null,
  version: 0,
  createdAt: '2026-12-03T10:00:00Z',
  updatedAt: '2026-12-03T10:00:00Z',
};

function renderAt(path: string) {
  return render(
    <ThemeProvider theme={appTheme}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/notes" element={<AdditionalNotesPage />} />
          <Route path="/notes/:id" element={<NoteDetailPage />} />
        </Routes>
      </MemoryRouter>
    </ThemeProvider>
  );
}

describe('AdditionalNotesPage & NoteDetailPage (US-20..US-22)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockListNotes.mockResolvedValue({
      content: [privateNote],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
      first: true,
      last: true,
    });
    mockGetNote.mockResolvedValue(privateNote);
    mockShareNote.mockResolvedValue({
      ...privateNote,
      status: 'SHARED_WITH_MANAGER',
      departmentId: 'dept-1',
      departmentName: 'Engineering',
      managerId: 'u-mgr',
      managerName: 'Maya Manager',
      version: 1,
    });
  });

  it('shows user-friendly status and tags, then shares a note with unsaved edits after confirmation', async () => {
    const user = userEvent.setup();
    mockUseAuth.mockReturnValue({ user: recruitUser });
    renderAt('/notes');

    expect(await screen.findByText('Architecture notes')).toBeInTheDocument();
    expect(screen.getAllByText('Private').length).toBeGreaterThan(0);
    expect(screen.getByText('liquibase')).toBeInTheDocument();

    await user.click(screen.getByText('Architecture notes'));
    const titleField = await screen.findByLabelText('Title');
    await user.clear(titleField);
    await user.type(titleField, 'Architecture notes v2');

    await user.click(screen.getByRole('button', { name: 'Share with Manager' }));
    await user.click(await screen.findByRole('button', { name: 'Confirm' }));

    expect(await screen.findByText('Note shared with your manager.')).toBeInTheDocument();
    expect(mockShareNote).toHaveBeenCalledWith('note-1', expect.objectContaining({
      title: 'Architecture notes v2',
      tags: ['backend', 'liquibase'],
      version: 0,
    }));
  });

  it('rejects tags longer than 30 characters before sending a request', async () => {
    const user = userEvent.setup();
    mockUseAuth.mockReturnValue({ user: recruitUser });
    renderAt('/notes/note-1');

    const tagsField = await screen.findByLabelText('Tags (comma separated)');
    await user.clear(tagsField);
    await user.type(tagsField, 'a'.repeat(31));
    await user.click(screen.getByRole('button', { name: 'Save Changes' }));

    expect(await screen.findByText('Each tag must be at most 30 characters.')).toBeInTheDocument();
    expect(mockUpdateNote).not.toHaveBeenCalled();
  });

  it('shows read-only detail page for Manager', async () => {
    mockUseAuth.mockReturnValue({ user: managerUser });
    mockGetNote.mockResolvedValue({ ...privateNote, status: 'SHARED_WITH_MANAGER', managerId: 'u-mgr' });
    renderAt('/notes/note-1');

    expect(await screen.findByRole('heading', { name: 'Architecture notes' })).toBeInTheDocument();
    expect(screen.getByText('Shared')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Save Changes' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Close Note' })).not.toBeInTheDocument();
  });
});
