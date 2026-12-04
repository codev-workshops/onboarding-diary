import { describe, expect, it, vi, beforeEach } from 'vitest';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ThemeProvider } from '@mui/material';
import { appTheme } from '../../theme/theme';
import { FeedbackPage } from './FeedbackPage';
import { FeedbackDetailPage } from './FeedbackDetailPage';
import type { FeedbackItem } from '../../api/feedbackApi';
import type { UserProfile } from '../../api/types';

const mockUseAuth = vi.fn();
vi.mock('../../api/historyApi', () => ({
  listHistory: () =>
    Promise.resolve({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0, first: true, last: true }),
}));

vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => mockUseAuth(),
}));

const mockListFeedback = vi.fn();
const mockGetFeedback = vi.fn();
const mockUpdateFeedback = vi.fn();
const mockCloseFeedback = vi.fn();
const mockCreateFeedback = vi.fn();
const mockDeleteFeedback = vi.fn();
const mockDownloadFeedbackCsv = vi.fn();
const mockAcknowledgeFeedback = vi.fn();
const mockListComments = vi.fn();
const mockAddComment = vi.fn();

vi.mock('../../api/commentsApi', () => ({
  listComments: (...args: unknown[]) => mockListComments(...args),
  addComment: (...args: unknown[]) => mockAddComment(...args),
  updateComment: vi.fn(),
  deleteComment: vi.fn(),
}));

vi.mock('../../api/feedbackApi', () => ({
  listFeedback: (...args: unknown[]) => mockListFeedback(...args),
  getFeedback: (...args: unknown[]) => mockGetFeedback(...args),
  updateFeedback: (...args: unknown[]) => mockUpdateFeedback(...args),
  closeFeedback: (...args: unknown[]) => mockCloseFeedback(...args),
  createFeedback: (...args: unknown[]) => mockCreateFeedback(...args),
  deleteFeedback: (...args: unknown[]) => mockDeleteFeedback(...args),
  downloadFeedbackCsv: (...args: unknown[]) => mockDownloadFeedbackCsv(...args),
  acknowledgeFeedback: (...args: unknown[]) => mockAcknowledgeFeedback(...args),
}));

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

const sampleSubmittedFeedback: FeedbackItem = {
  id: 'fb-1',
  ownerId: 'u-recruit',
  ownerName: 'Rohan Recruit',
  ownerEmail: 'recruit@example.com',
  entryDate: '2026-12-03',
  subject: 'Great buddy program',
  type: 'POSITIVE',
  details: 'Pairing sessions accelerated my architecture understanding.',
  status: 'SUBMITTED',
  departmentId: 'dept-1',
  departmentName: 'Engineering',
  managerId: 'u-mgr',
  managerName: 'Maya Manager',
  version: 1,
  createdAt: '2026-12-03T10:00:00Z',
  updatedAt: '2026-12-03T10:00:00Z',
};

describe('FeedbackPage & FeedbackDetailPage (US-17..US-19)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockListFeedback.mockResolvedValue({
      content: [sampleSubmittedFeedback],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
      first: true,
      last: true,
    });
    mockGetFeedback.mockResolvedValue(sampleSubmittedFeedback);
    mockListComments.mockResolvedValue([]);
    mockCloseFeedback.mockResolvedValue({
      ...sampleSubmittedFeedback,
      status: 'CLOSED',
      version: 2,
    });
  });

  it('navigates from Feedback list to detail page and closes feedback with confirmation', async () => {
    const user = userEvent.setup();
    mockUseAuth.mockReturnValue({ user: recruitUser });

    render(
      <ThemeProvider theme={appTheme}>
        <MemoryRouter initialEntries={['/feedback']}>
          <Routes>
            <Route path="/feedback" element={<FeedbackPage />} />
            <Route path="/feedback/:id" element={<FeedbackDetailPage />} />
          </Routes>
        </MemoryRouter>
      </ThemeProvider>
    );

    const subjectLink = await screen.findByText('Great buddy program');
    await user.click(subjectLink);

    await screen.findByRole('button', { name: 'Close Feedback' });
    await user.click(screen.getByRole('button', { name: 'Close Feedback' }));
    await user.click(await screen.findByRole('button', { name: 'Confirm' }));

    expect(await screen.findByText('Feedback closed.')).toBeInTheDocument();
    expect(mockCloseFeedback).toHaveBeenCalledWith('fb-1', 1);
  });

  it('shows read-only detail page for Manager', async () => {
    mockUseAuth.mockReturnValue({ user: managerUser });

    render(
      <ThemeProvider theme={appTheme}>
        <MemoryRouter initialEntries={['/feedback/fb-1']}>
          <Routes>
            <Route path="/feedback/:id" element={<FeedbackDetailPage />} />
          </Routes>
        </MemoryRouter>
      </ThemeProvider>
    );

    expect(await screen.findByRole('heading', { name: 'Great buddy program' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Save Changes' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Close Feedback' })).not.toBeInTheDocument();
  });

  it('lets the Manager comment and acknowledge & close with an optional comment (US-60, US-61)', async () => {
    const user = userEvent.setup();
    mockUseAuth.mockReturnValue({ user: managerUser });
    const comment = {
      id: 'c-1',
      authorId: 'u-mgr',
      authorName: 'Maya Manager',
      authorRole: 'MANAGER',
      body: 'Glad it helped!',
      createdAt: '2026-12-03T10:05:00Z',
      updatedAt: '2026-12-03T10:05:00Z',
      edited: false,
      editableUntil: '2026-12-03T10:20:00Z',
      canModify: true,
      version: 0,
    };
    mockAddComment.mockResolvedValue(comment);
    mockAcknowledgeFeedback.mockResolvedValue({ ...sampleSubmittedFeedback, status: 'CLOSED', version: 2 });

    render(
      <ThemeProvider theme={appTheme}>
        <MemoryRouter initialEntries={['/feedback/fb-1']}>
          <Routes>
            <Route path="/feedback/:id" element={<FeedbackDetailPage />} />
          </Routes>
        </MemoryRouter>
      </ThemeProvider>
    );

    expect(await screen.findByRole('tab', { name: 'Comments (0)' })).toBeInTheDocument();
    await user.type(screen.getByPlaceholderText('Write a comment (max 2,000 characters)'), 'Glad it helped!');
    mockListComments.mockResolvedValue([comment]);
    await user.click(screen.getByRole('button', { name: 'Post comment' }));
    expect(mockAddComment).toHaveBeenCalledWith('feedback', 'fb-1', 'Glad it helped!');
    expect(await screen.findByText('Glad it helped!')).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Comments (1)' })).toBeInTheDocument();
    expect(screen.getByText(/Maya Manager \(Manager\)/)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Acknowledge & close' }));
    const dialog = await screen.findByRole('dialog');
    await user.type(within(dialog).getByLabelText('Comment (optional)'), 'Thanks, noted.');
    await user.click(within(dialog).getByRole('button', { name: 'Close feedback' }));
    expect(await screen.findByText('Feedback acknowledged and closed.')).toBeInTheDocument();
    expect(mockAcknowledgeFeedback).toHaveBeenCalledWith('fb-1', 1, 'Thanks, noted.');
    expect(screen.queryByRole('button', { name: 'Acknowledge & close' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Post comment' })).not.toBeInTheDocument();
    expect(screen.getByText('Closed feedback accepts no new comments.')).toBeInTheDocument();
  }, 15_000);
});
