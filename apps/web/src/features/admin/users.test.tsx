import type { PublicUser } from '@onboarding-diary/shared';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { apiError, MANAGER, mockApi, RECRUIT, signedIn } from '../../test/mock-api';
import { renderApp } from '../../test/render-app';

const ADMIN: PublicUser = {
  ...MANAGER,
  id: '44444444-4444-4444-8444-444444444444',
  email: 'admin@onboarding.local',
  name: 'Ada Admin',
  role: 'ADMIN',
};
const OLD_MANAGER: PublicUser = {
  ...MANAGER,
  id: '55555555-5555-4555-8555-555555555555',
  name: 'Old Manager',
  isActive: false,
};

const page = (data: PublicUser[]) =>
  Response.json({ data, page: 1, pageSize: 20, total: data.length });

const usersHandler = ({ query }: { query: string }) =>
  query.includes('role=MANAGER&pageSize=100')
    ? page([MANAGER, OLD_MANAGER])
    : page([ADMIN, MANAGER, RECRUIT]);

describe('admin user list', () => {
  it('lists users and keeps filters in the URL', async () => {
    const api = mockApi({ ...signedIn(ADMIN), 'GET /users': usersHandler });
    const router = renderApp('/admin/users');
    const user = userEvent.setup();

    const table = within(await screen.findByRole('table'));
    expect(table.getByRole('link', { name: 'Nimal Silva' })).toHaveAttribute(
      'href',
      `/admin/users/${RECRUIT.id}`,
    );
    expect(screen.queryByRole('link', { name: /New/ })).not.toBeInTheDocument();
    const filters = within(screen.getByRole('region', { name: 'Filters' }));

    await user.selectOptions(filters.getByLabelText('Role'), 'RECRUIT');
    await user.selectOptions(filters.getByLabelText('Manager'), 'Unassigned recruits');
    await waitFor(() => expect(router.state.location.search).toBe('?role=RECRUIT&unassigned=true'));
    await user.selectOptions(filters.getByLabelText('Manager'), 'Old Manager (inactive)');
    await waitFor(() =>
      expect(router.state.location.search).toBe(`?role=RECRUIT&managerId=${OLD_MANAGER.id}`),
    );
    await user.selectOptions(filters.getByLabelText('Status'), 'Inactive');
    await waitFor(() =>
      expect(api.callsTo('GET /users').at(-1)?.query).toBe(
        `role=RECRUIT&isActive=false&managerId=${OLD_MANAGER.id}`,
      ),
    );
  });

  it('is admin-only', async () => {
    mockApi(signedIn(MANAGER));
    renderApp('/admin/users');
    expect(await screen.findByRole('heading', { name: 'Access denied' })).toBeInTheDocument();
  });
});

describe('admin user edit', () => {
  function setup(patch: (body: unknown) => Response) {
    let current = RECRUIT;
    const api = mockApi({
      ...signedIn(ADMIN),
      'GET /users': usersHandler,
      [`GET /users/${RECRUIT.id}`]: () => Response.json({ data: current }),
      [`PATCH /users/${RECRUIT.id}`]: ({ body }) => {
        const res = patch(body);
        if (res.ok) current = { ...current, ...(body as object) } as PublicUser;
        return res;
      },
    });
    renderApp(`/admin/users/${RECRUIT.id}`);
    return { api, user: userEvent.setup() };
  }

  it('sends only changed fields and offers only active managers', async () => {
    const { api, user } = setup(() => Response.json({ data: { ...RECRUIT, manager: null } }));
    const manager = await screen.findByLabelText('Manager');
    await waitFor(() =>
      expect(within(manager).getByRole('option', { name: 'Maya Perera' })).toBeInTheDocument(),
    );
    expect(within(manager).queryByRole('option', { name: /Old Manager/ })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'View entries' })).toHaveAttribute(
      'href',
      `/recruits/${RECRUIT.id}/tasks`,
    );

    await user.selectOptions(manager, 'Not assigned');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    await waitFor(() =>
      expect(api.callsTo(`PATCH /users/${RECRUIT.id}`)[0]?.body).toEqual({ managerId: null }),
    );
  });

  it('clears and disables the manager when the role is not Recruit', async () => {
    const { api, user } = setup(() =>
      Response.json({ data: { ...RECRUIT, role: 'MANAGER', manager: null } }),
    );
    await user.selectOptions(await screen.findByLabelText('Role'), 'MANAGER');
    expect(screen.getByLabelText('Manager')).toBeDisabled();
    expect(screen.getByLabelText('Manager')).toHaveValue('');
    expect(screen.getByText('Only recruits have a manager.')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    await waitFor(() =>
      expect(api.callsTo(`PATCH /users/${RECRUIT.id}`)[0]?.body).toEqual({ role: 'MANAGER' }),
    );
  });

  it('shows invalid-state errors from the server', async () => {
    const { user } = setup(() =>
      apiError(422, 'INVALID_STATE', 'The last active admin cannot be demoted or deactivated'),
    );
    await user.selectOptions(await screen.findByLabelText('Role'), 'ADMIN');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    expect(await screen.findByRole('alert')).toHaveTextContent(/last active admin/);
  });

  it('asks before deactivating', async () => {
    const { api, user } = setup(() => Response.json({ data: { ...RECRUIT, isActive: false } }));
    await user.click(await screen.findByRole('button', { name: 'Deactivate' }));
    const dialog = within(screen.getByRole('dialog'));
    expect(dialog.getByText(/signed out everywhere/)).toBeInTheDocument();
    await user.click(dialog.getByRole('button', { name: 'Deactivate' }));
    await waitFor(() =>
      expect(api.callsTo(`PATCH /users/${RECRUIT.id}`)[0]?.body).toEqual({ isActive: false }),
    );
    expect(await screen.findByRole('button', { name: 'Reactivate' })).toBeInTheDocument();
  });

  it('does not let admins deactivate themselves', async () => {
    mockApi({
      ...signedIn(ADMIN),
      'GET /users': usersHandler,
      [`GET /users/${ADMIN.id}`]: () => Response.json({ data: ADMIN }),
    });
    renderApp(`/admin/users/${ADMIN.id}`);
    expect(await screen.findByText('You can’t deactivate your own account.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Deactivate' })).not.toBeInTheDocument();
  });

  it('sends a self-demoted admin to the dashboard', async () => {
    mockApi({
      ...signedIn(ADMIN),
      'GET /users': usersHandler,
      [`GET /users/${ADMIN.id}`]: () => Response.json({ data: ADMIN }),
      [`PATCH /users/${ADMIN.id}`]: () => Response.json({ data: { ...ADMIN, role: 'MANAGER' } }),
    });
    const router = renderApp(`/admin/users/${ADMIN.id}`);
    const user = userEvent.setup();
    await user.selectOptions(await screen.findByLabelText('Role'), 'MANAGER');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/dashboard'));
    expect(screen.queryByText(/access denied/i)).not.toBeInTheDocument();
    // The demoted user is published as the edit page unmounts, a render after the redirect.
    await waitFor(() =>
      expect(screen.queryByRole('link', { name: 'Users' })).not.toBeInTheDocument(),
    );
  });
});
