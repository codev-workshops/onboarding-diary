import { USER_SEARCH_MAX } from '@onboarding-diary/shared';
import { Link } from 'react-router-dom';
import { useCurrentUser } from '../../auth/auth-context';
import { listRecruits, recruitKeys } from '../../lib/users-api';
import { PageHeader } from '../../pages/PageHeader';
import { DebouncedTextField } from '../entries/DebouncedTextField';
import { EntryListBody } from '../entries/EntryList';
import { useEntryList } from '../entries/entry-list';
import { formatDate } from '../tasks/task-format';
import { formatDaysSinceStart, formatLastActivity } from './recruit-format';
import { InactiveBadge, TaskProgress } from './recruit-ui';

const FILTER_KEYS = ['q'] as const;

/** Spec §7.6: managers see their assigned recruits, admins every recruit. */
export function RecruitListPage() {
  const isAdmin = useCurrentUser().role === 'ADMIN';
  const list = useEntryList({
    filterKeys: FILTER_KEYS,
    queryKey: recruitKeys.list,
    fetch: listRecruits,
  });
  const { params, setFilter, detailState } = list;
  const recruitPath = (id: string) => `/recruits/${id}/tasks`;

  return (
    <>
      <PageHeader
        title="Recruits"
        description={
          isAdmin ? 'Every recruit and how their onboarding is going.' : 'Recruits assigned to you.'
        }
      />
      <section aria-label="Filters" className="mb-4 max-w-sm">
        <DebouncedTextField
          label="Search"
          placeholder="Recruit name"
          maxLength={USER_SEARCH_MAX}
          value={params.get('q') ?? ''}
          onCommit={(q) => setFilter('q', q)}
        />
      </section>
      <EntryListBody
        list={list}
        result={list.result}
        noun="recruits"
        emptyMessage={isAdmin ? 'No recruits yet.' : 'No recruits are assigned to you yet.'}
      >
        {(data) => (
          <>
            <div className="hidden overflow-x-auto rounded-xl bg-white shadow-sm ring-1 ring-slate-200 md:block">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-slate-200 bg-slate-50 text-xs text-slate-600 uppercase">
                  <tr>
                    {['Name', 'Start date', 'Days in', 'Tasks', 'Open issues', 'Last activity'].map(
                      (heading) => (
                        <th key={heading} scope="col" className="px-4 py-3 font-medium">
                          {heading}
                        </th>
                      ),
                    )}
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {data.data.map((recruit) => (
                    <tr key={recruit.id}>
                      <td className="px-4 py-2">
                        <div className="flex items-center gap-2">
                          <Link
                            to={recruitPath(recruit.id)}
                            state={detailState}
                            className="font-medium text-slate-900 hover:underline"
                          >
                            {recruit.name}
                          </Link>
                          <InactiveBadge isActive={recruit.isActive} />
                        </div>
                        <p className="text-slate-500">{recruit.department}</p>
                      </td>
                      <td className="px-4 py-2 whitespace-nowrap text-slate-600">
                        {formatDate(recruit.startDate)}
                      </td>
                      <td className="px-4 py-2 whitespace-nowrap text-slate-600">
                        {formatDaysSinceStart(recruit.daysSinceStart)}
                      </td>
                      <td className="px-4 py-2">
                        <TaskProgress completion={recruit.taskCompletion} />
                      </td>
                      <td className="px-4 py-2 text-slate-600">{recruit.openIssues}</td>
                      <td className="px-4 py-2 whitespace-nowrap text-slate-600">
                        {formatLastActivity(recruit.lastActivityAt)}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <ul aria-label="Recruits" className="flex flex-col gap-3 md:hidden">
              {data.data.map((recruit) => (
                <li
                  key={recruit.id}
                  className="rounded-xl bg-white p-4 shadow-sm ring-1 ring-slate-200"
                >
                  <div className="flex items-start justify-between gap-2">
                    <div className="min-w-0">
                      <Link
                        to={recruitPath(recruit.id)}
                        state={detailState}
                        className="font-medium break-words text-slate-900 hover:underline"
                      >
                        {recruit.name}
                      </Link>
                      <p className="mt-0.5 text-sm text-slate-600">
                        {recruit.department} · {formatDaysSinceStart(recruit.daysSinceStart)}
                      </p>
                    </div>
                    <InactiveBadge isActive={recruit.isActive} />
                  </div>
                  <div className="mt-3">
                    <TaskProgress completion={recruit.taskCompletion} />
                  </div>
                  <p className="mt-2 text-sm text-slate-600">
                    {recruit.openIssues} open issue{recruit.openIssues === 1 ? '' : 's'} · Last
                    activity: {formatLastActivity(recruit.lastActivityAt)}
                  </p>
                </li>
              ))}
            </ul>
          </>
        )}
      </EntryListBody>
    </>
  );
}
