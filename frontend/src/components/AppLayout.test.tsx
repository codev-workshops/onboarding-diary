import { describe, it, expect, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ThemeProvider } from '@mui/material';
import { appTheme } from '../theme/theme';
import { AuthProvider } from '../auth/AuthContext';
import { AppRoutes } from '../App';
import { MultiToggleGroup } from './MultiToggleGroup';
import { StatusChip } from './StatusChip';
import type { UserProfile } from '../api/types';

function makeUser(role: UserProfile['role']): UserProfile {
  return {
    id: '00000000-0000-0000-0000-000000000001',
    email: `${role.toLowerCase()}@example.com`,
    name: `Test ${role}`,
    role,
    accountStatus: 'ACTIVE',
    departmentId: null,
    departmentName: null,
    managerId: null,
    managerName: null,
    startDate: null,
    version: 0,
  };
}

function renderApp(initialEntries: string[], user: UserProfile | null) {
  return render(
    <ThemeProvider theme={appTheme}>
      <MemoryRouter initialEntries={initialEntries}>
        <AuthProvider initialUser={user} initialToken={user ? 'fake-jwt' : null}>
          <AppRoutes />
        </AuthProvider>
      </MemoryRouter>
    </ThemeProvider>,
  );
}

describe('Role-aware routing and shell (PLAT-04)', () => {
  it('redirects unauthenticated visitors to /login', () => {
    renderApp(['/dashboard'], null);
    expect(screen.getByText('Sign In')).toBeInTheDocument();
  });

  it('restricts PENDING users to /account and hides diary/admin nav links', () => {
    renderApp(['/dashboard'], makeUser('PENDING'));
    expect(screen.getByText('Account & Profile')).toBeInTheDocument();
    expect(screen.queryByText('Task Log')).not.toBeInTheDocument();
    expect(screen.queryByText('Manage Users')).not.toBeInTheDocument();
  });

  it('shows diary links for RECRUIT and hides Manage Users', () => {
    renderApp(['/dashboard'], makeUser('RECRUIT'));
    expect(screen.getAllByText('Task Log').length).toBeGreaterThan(0);
    expect(screen.queryByText('Manage Users')).not.toBeInTheDocument();
  });

  it('shows Manage Users link for ADMIN and allows /admin/users', () => {
    renderApp(['/admin/users'], makeUser('ADMIN'));
    expect(screen.getAllByText('Manage Users').length).toBeGreaterThan(0);
  });

  it('renders user-friendly labels on StatusChip (Shared instead of SHARED_WITH_MANAGER)', () => {
    render(
      <ThemeProvider theme={appTheme}>
        <StatusChip code="SHARED_WITH_MANAGER" />
      </ThemeProvider>,
    );
    expect(screen.getByText('Shared')).toBeInTheDocument();
  });

  it('supports multi-select toggling and All reset in MultiToggleGroup', async () => {
    const user = userEvent.setup();
    const onChange = vi.fn();
    render(
      <ThemeProvider theme={appTheme}>
        <MultiToggleGroup
          label="Status"
          options={['TODO', 'IN_PROGRESS']}
          selected={['TODO']}
          onChange={onChange}
        />
      </ThemeProvider>,
    );

    await user.click(screen.getByRole('button', { name: 'In Progress' }));
    expect(onChange).toHaveBeenCalledWith(['TODO', 'IN_PROGRESS']);

    await user.click(screen.getByRole('button', { name: 'All' }));
    expect(onChange).toHaveBeenCalledWith([]);
  });
});
