import { describe, expect, it, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { TagCloudCard, tagStepIndex } from '../dashboard/TagCloudCard';
import { SearchPage } from './SearchPage';
import type { UserProfile } from '../../api/types';

const mockUseAuth = vi.fn();
vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => mockUseAuth(),
}));

const mockSearchRecords = vi.fn();
vi.mock('../../api/searchApi', () => ({
  searchRecords: (...args: unknown[]) => mockSearchRecords(...args),
}));

vi.mock('../../api/adminApi', () => ({
  listDepartments: vi.fn().mockResolvedValue([]),
  listRecruits: vi.fn().mockResolvedValue([]),
}));

vi.mock('../../api/tagsApi', async () => {
  const actual = await vi.importActual<typeof import('../../api/tagsApi')>('../../api/tagsApi');
  return {
    ...actual,
    suggestTags: vi.fn().mockResolvedValue([]),
  };
});

const recruitUser: UserProfile = {
  id: 'rec-1',
  email: 'rec@test.local',
  name: 'Recruit One',
  role: 'RECRUIT',
  accountStatus: 'ACTIVE',
  departmentId: 'dept-1',
  departmentName: 'Engineering',
  managerId: 'mgr-1',
  managerName: 'Manager One',
  startDate: '2026-12-01',
  version: 1,
};

const managerUser: UserProfile = {
  ...recruitUser,
  id: 'mgr-1',
  email: 'mgr@test.local',
  name: 'Manager One',
  role: 'MANAGER',
};

describe('TagCloudCard & SearchPage (US-73, US-74)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('renders empty state and 5 linear steps alphabetically in TagCloudCard', () => {
    expect(tagStepIndex(1, 1, 1)).toBe(2);
    expect(tagStepIndex(1, 1, 5)).toBe(0);
    expect(tagStepIndex(5, 1, 5)).toBe(4);

    const { rerender } = render(
      <MemoryRouter>
        <TagCloudCard tags={[]} />
      </MemoryRouter>,
    );
    expect(screen.getByText('No tags yet.')).toBeInTheDocument();

    rerender(
      <MemoryRouter>
        <TagCloudCard
          tags={[
            { tag: 'vpn', count: 10 },
            { tag: 'aws', count: 2 },
          ]}
        />
      </MemoryRouter>,
    );
    const links = screen.getAllByRole('link');
    expect(links.map((el) => el.textContent)).toEqual(['aws', 'vpn']);
    expect(links[0]).toHaveAttribute('href', '/search?tags=aws');
    expect(links[0]).toHaveAttribute('aria-label', 'aws, 2 records');
    expect(links[1]).toHaveAttribute('aria-label', 'vpn, 10 records');
  });

  it('shows short-query hint without calling search API and renders grouped results with Type filter', async () => {
    const user = userEvent.setup();
    mockUseAuth.mockReturnValue({ user: managerUser });
    mockSearchRecords.mockResolvedValue({
      query: 'vpn',
      type: 'ALL',
      tags: [],
      tagMatch: 'ANY',
      counts: { tasks: 1, issues: 1, feedback: 0, notes: 0, total: 2 },
      tasks: {
        items: [
          {
            id: 't-1',
            type: 'TASK',
            title: 'Set up VPN',
            status: 'TODO',
            entryDate: '2026-12-04',
            recruitId: 'rec-1',
            recruitName: 'Recruit One',
            tags: ['vpn'],
          },
        ],
        totalElements: 1,
        totalPages: 1,
        page: 0,
        size: 20,
      },
      issues: {
        items: [
          {
            id: 'i-1',
            type: 'ISSUE',
            title: 'VPN timeout',
            status: 'OPEN',
            entryDate: '2026-12-04',
            recruitId: 'rec-1',
            recruitName: 'Recruit One',
            tags: ['vpn'],
          },
        ],
        totalElements: 1,
        totalPages: 1,
        page: 0,
        size: 20,
      },
      feedback: { items: [], totalElements: 0, totalPages: 0, page: 0, size: 20 },
      notes: { items: [], totalElements: 0, totalPages: 0, page: 0, size: 20 },
    });

    render(
      <MemoryRouter initialEntries={['/search?q=a']}>
        <Routes>
          <Route path="/search" element={<SearchPage />} />
        </Routes>
      </MemoryRouter>,
    );

    expect(screen.getByText('Enter at least 2 characters to search.')).toBeInTheDocument();
    expect(mockSearchRecords).not.toHaveBeenCalled();

    const input = screen.getByLabelText('Search records');
    await user.clear(input);
    await user.type(input, 'vpn');
    await user.click(screen.getByRole('button', { name: 'Search' }));

    await waitFor(() => expect(mockSearchRecords).toHaveBeenCalled());
    expect(await screen.findByText('Set up VPN')).toBeInTheDocument();
    expect(screen.getByText('VPN timeout')).toBeInTheDocument();
    expect(screen.getAllByText('Recruit One').length).toBeGreaterThanOrEqual(2);
    expect(screen.getByRole('button', { name: 'Tasks (1)' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Issues (1)' })).toBeInTheDocument();
  });

  it('shows No results when a valid search matches nothing', async () => {
    mockUseAuth.mockReturnValue({ user: recruitUser });
    mockSearchRecords.mockResolvedValue({
      query: 'nonexistent',
      type: 'ALL',
      tags: [],
      tagMatch: 'ANY',
      counts: { tasks: 0, issues: 0, feedback: 0, notes: 0, total: 0 },
      tasks: { items: [], totalElements: 0, totalPages: 0, page: 0, size: 20 },
      issues: { items: [], totalElements: 0, totalPages: 0, page: 0, size: 20 },
      feedback: { items: [], totalElements: 0, totalPages: 0, page: 0, size: 20 },
      notes: { items: [], totalElements: 0, totalPages: 0, page: 0, size: 20 },
    });

    render(
      <MemoryRouter initialEntries={['/search?q=nonexistent']}>
        <Routes>
          <Route path="/search" element={<SearchPage />} />
        </Routes>
      </MemoryRouter>,
    );

    expect(await screen.findByText('No results.')).toBeInTheDocument();
  });

  it('narrows type to the paged group when paginating from ALL', async () => {
    const user = userEvent.setup();
    mockUseAuth.mockReturnValue({ user: recruitUser });
    mockSearchRecords.mockResolvedValue({
      query: 'vpn',
      type: 'ALL',
      tags: [],
      tagMatch: 'ANY',
      counts: { tasks: 25, issues: 1, feedback: 0, notes: 0, total: 26 },
      tasks: {
        items: [
          {
            id: 't1',
            type: 'TASK',
            title: 'Set up VPN',
            status: 'TO_DO',
            entryDate: '2026-12-01',
            recruitId: 'rec-1',
            recruitName: 'Recruit One',
            tags: ['setup'],
          },
        ],
        totalElements: 25,
        totalPages: 2,
        page: 0,
        size: 20,
      },
      issues: {
        items: [
          {
            id: 'i1',
            type: 'ISSUE',
            title: 'VPN timeout',
            status: 'OPEN',
            entryDate: '2026-12-02',
            recruitId: 'rec-1',
            recruitName: 'Recruit One',
            tags: ['vpn'],
          },
        ],
        totalElements: 1,
        totalPages: 1,
        page: 0,
        size: 20,
      },
      feedback: { items: [], totalElements: 0, totalPages: 0, page: 0, size: 20 },
      notes: { items: [], totalElements: 0, totalPages: 0, page: 0, size: 20 },
    });

    render(
      <MemoryRouter initialEntries={['/search?q=vpn']}>
        <Routes>
          <Route path="/search" element={<SearchPage />} />
        </Routes>
      </MemoryRouter>,
    );

    expect(await screen.findByText('Set up VPN')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Go to page 2' }));

    await waitFor(() =>
      expect(mockSearchRecords).toHaveBeenLastCalledWith(
        expect.objectContaining({ q: 'vpn', type: 'TASK', page: 1 }),
      ),
    );
  });
});
