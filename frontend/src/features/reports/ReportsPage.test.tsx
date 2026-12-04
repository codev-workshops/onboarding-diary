import { describe, expect, it, vi, beforeEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ThemeProvider } from '@mui/material';
import { appTheme } from '../../theme/theme';
import { ReportsPage } from './ReportsPage';
import type { UserProfile } from '../../api/types';

const mockUseAuth = vi.fn();
vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => mockUseAuth(),
}));

const mockDownloadReportCsv = vi.fn();
vi.mock('../../api/reportsApi', () => ({
  downloadReportCsv: (...args: unknown[]) => mockDownloadReportCsv(...args),
}));

vi.mock('../../api/adminApi', () => ({
  listDepartments: vi.fn().mockResolvedValue([]),
  listAdminUsers: vi.fn().mockResolvedValue({ items: [] }),
  listRecruits: vi.fn().mockResolvedValue([
    { id: 'rec-1', name: 'Rohan Recruit', email: 'rohan@example.com', departmentId: 'd1', departmentName: 'Engineering' },
  ]),
}));

const recruitUser: UserProfile = {
  id: 'rec-1',
  email: 'rohan@example.com',
  name: 'Rohan Recruit',
  role: 'RECRUIT',
  accountStatus: 'ACTIVE',
  departmentId: 'd1',
  departmentName: 'Engineering',
  managerId: 'mgr-1',
  managerName: 'Maya Manager',
  startDate: '2026-12-01',
  version: 0,
};

function renderPage() {
  return render(
    <ThemeProvider theme={appTheme}>
      <MemoryRouter initialEntries={['/reports']}>
        <ReportsPage />
      </MemoryRouter>
    </ThemeProvider>
  );
}

describe('ReportsPage (US-26..US-28)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockDownloadReportCsv.mockResolvedValue(undefined);
  });

  it('allows recruit to download combined CSV with optional notes and drafts and blocks invalid date range', async () => {
    const user = userEvent.setup();
    mockUseAuth.mockReturnValue({ user: recruitUser });
    renderPage();

    expect(screen.getByLabelText('Recruit')).toBeDisabled();
    await user.type(screen.getByLabelText('From'), '2026-12-10');
    await user.type(screen.getByLabelText('To'), '2026-12-01');
    expect(screen.getByText('From date cannot be after To date.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Download CSV/i })).toBeDisabled();

    await user.clear(screen.getByLabelText('To'));
    await user.type(screen.getByLabelText('To'), '2026-12-20');
    await user.click(screen.getByLabelText('Include Shared Notes'));
    await user.click(screen.getByLabelText('Include Own Drafts'));
    await user.click(screen.getByRole('button', { name: /Download CSV/i }));

    expect(mockDownloadReportCsv).toHaveBeenCalledWith({
      type: 'COMBINED',
      date_from: '2026-12-10',
      date_to: '2026-12-20',
      recruit_id: undefined,
      include_notes: true,
      include_drafts: true,
    });
    expect(await screen.findByText('Report downloaded.')).toBeInTheDocument();
  });

  it('hides Include Own Drafts for managers and lets them select a recruit', async () => {
    const user = userEvent.setup();
    mockUseAuth.mockReturnValue({ user: { ...recruitUser, id: 'mgr-1', role: 'MANAGER' } });
    renderPage();

    expect(screen.queryByLabelText('Include Own Drafts')).not.toBeInTheDocument();
    expect(screen.getByText('Leave blank for all my recruits.')).toBeInTheDocument();
    await user.click(screen.getByLabelText('Recruit'));
    await user.click(await screen.findByText('Rohan Recruit (rohan@example.com)'));
    await user.click(screen.getByRole('button', { name: /Download CSV/i }));

    expect(mockDownloadReportCsv).toHaveBeenCalledWith({
      type: 'COMBINED',
      date_from: undefined,
      date_to: undefined,
      recruit_id: 'rec-1',
      include_notes: false,
      include_drafts: undefined,
    });
  });

  it('blocks export when recruit text is typed but no recruit is selected', async () => {
    const user = userEvent.setup();
    mockUseAuth.mockReturnValue({ user: { ...recruitUser, id: 'adm-1', role: 'ADMIN' } });
    renderPage();

    await user.type(screen.getByLabelText('Recruit'), 'Nobody');
    expect(await screen.findByText('Select a recruit from the list or clear the field.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Download CSV/i })).toBeDisabled();
    expect(mockDownloadReportCsv).not.toHaveBeenCalled();
  });

  it('hides Include Shared Notes when report type is not COMBINED', async () => {
    const user = userEvent.setup();
    mockUseAuth.mockReturnValue({ user: { ...recruitUser, id: 'adm-1', role: 'ADMIN' } });
    renderPage();

    await user.click(screen.getByLabelText('Report Type'));
    await user.click(await screen.findByRole('option', { name: 'Tasks' }));
    expect(screen.queryByLabelText('Include Shared Notes')).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /Download CSV/i }));

    expect(mockDownloadReportCsv).toHaveBeenCalledWith({
      type: 'TASKS',
      date_from: undefined,
      date_to: undefined,
      recruit_id: undefined,
      include_notes: undefined,
      include_drafts: undefined,
    });
  });
});
