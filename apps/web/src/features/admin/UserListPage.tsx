import { ROLE_LABELS, USER_SEARCH_MAX, USER_SORT_LABELS } from '@onboarding-diary/shared';
import { Link } from 'react-router-dom';
import { Badge } from '../../components/ui/Badge';
import { optionsFrom } from '../../components/ui/options';
import { SelectField } from '../../components/ui/SelectField';
import { listUsers, userKeys } from '../../lib/users-api';
import { DebouncedTextField } from '../entries/DebouncedTextField';
import { EntryListBody, EntryListLayout } from '../entries/EntryList';
import { useEntryList } from '../entries/entry-list';
import { InactiveBadge } from '../recruits/recruit-ui';
import { formatDate } from '../tasks/task-format';
import { useManagers } from './use-managers';

const FILTER_KEYS = ['q', 'role', 'isActive', 'managerId', 'unassigned'] as const;
const ROLE_OPTIONS = optionsFrom(ROLE_LABELS);
const SORT_OPTIONS = optionsFrom(USER_SORT_LABELS);
const STATUS_OPTIONS = [
  { value: 'true', label: 'Active' },
  { value: 'false', label: 'Inactive' },
];
const UNASSIGNED = 'unassigned';

function FilterFields({
  params,
  onChange,
}: {
  params: URLSearchParams;
  onChange: (changes: Record<string, string>) => void;
}) {
  const value = (key: string) => params.get(key) ?? '';
  const managers = useManagers().data ?? [];
  return (
    <>
      <DebouncedTextField
        label="Search"
        placeholder="Name or email"
        maxLength={USER_SEARCH_MAX}
        value={value('q')}
        onCommit={(q) => onChange({ q })}
      />
      <SelectField
        label="Role"
        emptyOption="All roles"
        options={ROLE_OPTIONS}
        value={value('role')}
        onChange={(e) => onChange({ role: e.target.value })}
      />
      <SelectField
        label="Status"
        emptyOption="Active and inactive"
        options={STATUS_OPTIONS}
        value={value('isActive')}
        onChange={(e) => onChange({ isActive: e.target.value })}
      />
      <SelectField
        label="Manager"
        emptyOption="Any manager"
        options={[
          { value: UNASSIGNED, label: 'Unassigned recruits' },
          ...managers.map((m) => ({
            value: m.id,
            label: m.isActive ? m.name : `${m.name} (inactive)`,
          })),
        ]}
        value={value('unassigned') ? UNASSIGNED : value('managerId')}
        onChange={(e) =>
          onChange(
            e.target.value === UNASSIGNED
              ? { unassigned: 'true', managerId: '' }
              : { unassigned: '', managerId: e.target.value },
          )
        }
      />
      <SelectField
        label="Sort by"
        options={SORT_OPTIONS}
        value={value('sort') || 'name:asc'}
        onChange={(e) => onChange({ sort: e.target.value === 'name:asc' ? '' : e.target.value })}
      />
    </>
  );
}

function StatusBadge({ isActive }: { isActive: boolean }) {
  return isActive ? <Badge tone="green">Active</Badge> : <InactiveBadge isActive={false} />;
}

/** Spec §7.7: find users and open one to edit. */
export function UserListPage() {
  const list = useEntryList({ filterKeys: FILTER_KEYS, queryKey: userKeys.list, fetch: listUsers });
  const { params, update, detailState } = list;

  return (
    <EntryListLayout
      title="Users"
      description="Roles, managers and account status for everyone in the organisation."
      list={list}
      filters={
        <FilterFields params={params} onChange={(changes) => update({ ...changes, page: '' })} />
      }
    >
      <EntryListBody list={list} result={list.result} noun="users" emptyMessage="No users yet.">
        {(data) => (
          <>
            <div className="hidden overflow-x-auto rounded-xl bg-white shadow-sm ring-1 ring-slate-200 md:block">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-slate-200 bg-slate-50 text-xs text-slate-600 uppercase">
                  <tr>
                    {['Name', 'Role', 'Department', 'Manager', 'Start date', 'Status'].map(
                      (heading) => (
                        <th key={heading} scope="col" className="px-4 py-3 font-medium">
                          {heading}
                        </th>
                      ),
                    )}
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {data.data.map((user) => (
                    <tr key={user.id}>
                      <td className="px-4 py-2">
                        <Link
                          to={`/admin/users/${user.id}`}
                          state={detailState}
                          className="font-medium text-slate-900 hover:underline"
                        >
                          {user.name}
                        </Link>
                        <p className="text-slate-500">{user.email}</p>
                      </td>
                      <td className="px-4 py-2 text-slate-600">{ROLE_LABELS[user.role]}</td>
                      <td className="px-4 py-2 text-slate-600">{user.department}</td>
                      <td className="px-4 py-2 text-slate-600">
                        {user.manager?.name ?? (user.role === 'RECRUIT' ? 'Unassigned' : '—')}
                      </td>
                      <td className="px-4 py-2 whitespace-nowrap text-slate-600">
                        {formatDate(user.startDate)}
                      </td>
                      <td className="px-4 py-2">
                        <StatusBadge isActive={user.isActive} />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <ul aria-label="Users" className="flex flex-col gap-3 md:hidden">
              {data.data.map((user) => (
                <li
                  key={user.id}
                  className="rounded-xl bg-white p-4 shadow-sm ring-1 ring-slate-200"
                >
                  <div className="flex items-start justify-between gap-2">
                    <div className="min-w-0">
                      <Link
                        to={`/admin/users/${user.id}`}
                        state={detailState}
                        className="font-medium break-words text-slate-900 hover:underline"
                      >
                        {user.name}
                      </Link>
                      <p className="mt-0.5 text-sm break-words text-slate-600">{user.email}</p>
                    </div>
                    <StatusBadge isActive={user.isActive} />
                  </div>
                  <p className="mt-2 text-sm text-slate-600">
                    {ROLE_LABELS[user.role]} · {user.department}
                    {user.role === 'RECRUIT' && ` · ${user.manager?.name ?? 'Unassigned'}`}
                  </p>
                </li>
              ))}
            </ul>
          </>
        )}
      </EntryListBody>
    </EntryListLayout>
  );
}
