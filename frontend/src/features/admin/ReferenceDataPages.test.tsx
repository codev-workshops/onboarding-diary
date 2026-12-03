import { describe, it, expect, beforeAll, afterAll, afterEach } from 'vitest';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ThemeProvider } from '@mui/material';
import { setupServer } from 'msw/node';
import { http, HttpResponse } from 'msw';
import { appTheme } from '../../theme/theme';
import { AuthProvider } from '../../auth/AuthContext';
import { AppRoutes } from '../../App';
import type { UserProfile } from '../../api/types';
import type { AdminDepartment, AdminTaskCategory } from '../../api/adminApi';

const adminProfile: UserProfile = {
  id: '00000000-0000-0000-0000-000000000001',
  email: 'admin@onboardingdiary.local',
  name: 'System Admin',
  role: 'ADMIN',
  accountStatus: 'ACTIVE',
  departmentId: null,
  departmentName: null,
  managerId: null,
  managerName: null,
  startDate: null,
  version: 0,
};

const page = <T,>(content: T[]) => ({
  content,
  page: 0,
  size: 20,
  totalElements: content.length,
  totalPages: 1,
  first: true,
  last: true,
});

const engineering: AdminDepartment = {
  id: 'd-eng', code: 'ENGINEERING', name: 'Engineering', active: true, userCount: 4, inUse: true, version: 0, updatedAt: '2026-12-01T00:00:00Z',
};
const legacy: AdminDepartment = {
  id: 'd-old', code: 'LEGACY', name: 'Legacy', active: false, userCount: 0, inUse: false, version: 2, updatedAt: '2026-12-01T00:00:00Z',
};
const training: AdminTaskCategory = {
  id: 'c-train', code: 'TRAINING', name: 'Training', departmentId: null, departmentName: null, departmentActive: true,
  active: true, taskCount: 3, version: 0, updatedAt: '2026-12-01T00:00:00Z',
};
const legacyTools: AdminTaskCategory = {
  id: 'c-legacy', code: 'LEGACY_TOOLS', name: 'Legacy tools', departmentId: 'd-old', departmentName: 'Legacy', departmentActive: false,
  active: true, taskCount: 0, version: 1, updatedAt: '2026-12-01T00:00:00Z',
};

const calls: { method: string; path: string; body?: unknown; search?: string }[] = [];

const server = setupServer(
  http.get('*/api/admin/notifications', () => HttpResponse.json(page([]))),
  http.get('*/api/departments', () =>
    HttpResponse.json([
      { id: 'd-eng', code: 'ENGINEERING', name: 'Engineering', active: true, departmentId: null },
      { id: 'd-old', code: 'LEGACY', name: 'Legacy', active: false, departmentId: null },
    ]),
  ),
  http.get('*/api/admin/departments', ({ request }) => {
    calls.push({ method: 'GET', path: 'departments', search: new URL(request.url).search });
    return HttpResponse.json(page([engineering, legacy]));
  }),
  http.post('*/api/admin/departments', async ({ request }) => {
    const body = (await request.json()) as { code: string; name: string };
    calls.push({ method: 'POST', path: 'departments', body });
    if (body.code === 'ENGINEERING') {
      return HttpResponse.json(
        { error: { code: 'DUPLICATE_CODE', message: 'A department with this code already exists.' } },
        { status: 409 },
      );
    }
    return HttpResponse.json({ ...legacy, id: 'd-new', ...body, active: true }, { status: 201 });
  }),
  http.post('*/api/admin/departments/:id/:action', ({ params }) => {
    calls.push({ method: 'POST', path: `departments/${String(params.id)}/${String(params.action)}` });
    return HttpResponse.json({ ...legacy, active: params.action === 'reactivate' });
  }),
  http.delete('*/api/admin/departments/:id', ({ params }) => {
    calls.push({ method: 'DELETE', path: `departments/${String(params.id)}` });
    return new HttpResponse(null, { status: 204 });
  }),
  http.get('*/api/admin/task-categories', ({ request }) => {
    calls.push({ method: 'GET', path: 'task-categories', search: new URL(request.url).search });
    return HttpResponse.json(page([training, legacyTools]));
  }),
  http.post('*/api/admin/task-categories', async ({ request }) => {
    const body = await request.json();
    calls.push({ method: 'POST', path: 'task-categories', body });
    return HttpResponse.json({ ...legacyTools, id: 'c-new' }, { status: 201 });
  }),
);

beforeAll(() => server.listen({ onUnhandledRequest: 'error' }));
afterEach(() => {
  server.resetHandlers();
  calls.length = 0;
});
afterAll(() => server.close());

function renderAt(path: string) {
  return render(
    <ThemeProvider theme={appTheme}>
      <MemoryRouter initialEntries={[path]}>
        <AuthProvider initialUser={adminProfile} initialToken="fake-jwt">
          <AppRoutes />
        </AuthProvider>
      </MemoryRouter>
    </ThemeProvider>,
  );
}

function row(name: string) {
  return screen.getByRole('row', { name: new RegExp(name) });
}

describe('DepartmentsPage (US-54)', () => {
  it('lists departments, disables Delete when in use and toggles active state', async () => {
    const user = userEvent.setup();
    renderAt('/admin/departments');

    expect(await screen.findByText('ENGINEERING')).toBeInTheDocument();
    expect(within(row('Engineering')).getByRole('button', { name: 'Delete' })).toBeDisabled();
    expect(within(row('Legacy')).getByText('Inactive')).toBeInTheDocument();

    await user.click(within(row('Legacy')).getByRole('button', { name: 'Reactivate' }));
    await waitFor(() => expect(calls.some((c) => c.path === 'departments/d-old/reactivate')).toBe(true));

    await user.click(within(row('Legacy')).getByRole('button', { name: 'Delete' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Delete' }));
    await waitFor(() => expect(calls.some((c) => c.method === 'DELETE' && c.path === 'departments/d-old')).toBe(true));
  });

  it('creates a department with an uppercase code and shows server conflicts', async () => {
    const user = userEvent.setup();
    renderAt('/admin/departments');
    await screen.findByText('ENGINEERING');

    await user.click(screen.getByRole('button', { name: 'Create Department' }));
    const dialog = screen.getByRole('dialog');
    await user.type(within(dialog).getByLabelText(/Code/), 'engineering');
    await user.type(within(dialog).getByLabelText(/Name/), 'Eng 2');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    expect(await within(dialog).findByText('A department with this code already exists.')).toBeInTheDocument();
    expect(calls.find((c) => c.method === 'POST')?.body).toEqual({ code: 'ENGINEERING', name: 'Eng 2' });

    await user.clear(within(dialog).getByLabelText(/Code/));
    await user.type(within(dialog).getByLabelText(/Code/), 'people-ops');
    expect(within(dialog).getByRole('button', { name: 'Save' })).toBeDisabled();
  });

  it('keeps the code read-only when editing', async () => {
    const user = userEvent.setup();
    renderAt('/admin/departments');
    await screen.findByText('ENGINEERING');
    await user.click(within(row('Engineering')).getByRole('button', { name: 'Edit' }));
    expect(within(screen.getByRole('dialog')).getByLabelText(/Code/)).toBeDisabled();
  });
});

describe('TaskCategoriesPage (US-55)', () => {
  it('shows scope with inactive departments, locks scope when tasks use it, and filters by scope', async () => {
    const user = userEvent.setup();
    renderAt('/admin/task-categories');

    expect(await screen.findByText('TRAINING')).toBeInTheDocument();
    expect(within(row('Training')).getByText('Global')).toBeInTheDocument();
    expect(within(row('Legacy tools')).getByText('Inactive')).toBeInTheDocument();
    expect(within(row('Training')).getByRole('button', { name: 'Delete' })).toBeDisabled();
    expect(within(row('Legacy tools')).getByRole('button', { name: 'Delete' })).toBeEnabled();

    await user.click(within(row('Training')).getByRole('button', { name: 'Edit' }));
    expect(screen.getByText("Scope can't change while tasks use this category.")).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Cancel' }));

    await user.click(screen.getByLabelText('Scope'));
    await user.click(screen.getByRole('option', { name: 'Global' }));
    await waitFor(() =>
      expect(calls.some((c) => c.path === 'task-categories' && c.search?.includes('global=true'))).toBe(true),
    );
  });

  it('creates a department-scoped category and offers only active departments', async () => {
    const user = userEvent.setup();
    renderAt('/admin/task-categories');
    await screen.findByText('TRAINING');

    await user.click(screen.getByRole('button', { name: 'Create Category' }));
    const dialog = screen.getByRole('dialog');
    await user.type(within(dialog).getByLabelText(/Code/), 'ENG_TOOLS');
    await user.type(within(dialog).getByLabelText(/Name/), 'Engineering tools');
    await user.click(within(dialog).getByLabelText('Scope'));
    expect(screen.queryByRole('option', { name: /Legacy/ })).not.toBeInTheDocument();
    await user.click(screen.getByRole('option', { name: 'Engineering' }));
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    await waitFor(() =>
      expect(calls.find((c) => c.method === 'POST')?.body).toEqual({
        code: 'ENG_TOOLS',
        name: 'Engineering tools',
        departmentId: 'd-eng',
      }),
    );
  });
});
