import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api, ApiError, query } from '../api/client'
import type { Dashboard } from '../api/types'
import { Badge } from '../components/Badge'
import { Card, ErrorBanner, PageHeader } from '../components/Card'
import { useViewing } from '../components/Viewing'
import { NoRecruitSelected } from './EntryPage'

const KIND_ROUTE: Record<string, string> = { Task: '/tasks', Issue: '/issues', Feedback: '/feedback', Note: '/notes' }

export function DashboardPage() {
  const { recruitId, readOnly } = useViewing()
  const [data, setData] = useState<Dashboard | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (recruitId === null) return
    api<Dashboard>(`/dashboard${query({ recruitId: readOnly ? recruitId : null })}`)
      .then((d) => {
        setData(d)
        setError(null)
      })
      .catch((e) => setError(e instanceof ApiError ? e.message : 'Failed to load dashboard.'))
  }, [recruitId, readOnly])

  if (recruitId === null) return <NoRecruitSelected />

  const stats = data && [
    { label: 'Tasks', value: data.tasks.total, to: '/tasks' },
    { label: 'Open issues', value: data.issues.open, to: '/issues' },
    { label: 'Feedback', value: data.feedbackCount, to: '/feedback' },
    { label: 'Notes', value: data.notesCount, to: '/notes' },
  ]

  return (
    <>
      <PageHeader title="Dashboard" subtitle={data ? `Onboarding progress for ${data.recruit.fullName}` : undefined} />
      <ErrorBanner message={error} />
      {!data ? (
        !error && <p className="text-14 text-muted">Loading…</p>
      ) : (
        <div className="flex flex-col gap-6">
          <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
            {stats!.map((s) => (
              <Link key={s.label} to={s.to} className="focus-ring rounded-box bg-card p-6 shadow-float transition-shadow hover:shadow-lift">
                <p className="text-10 font-semibold tracking-wide text-muted uppercase">{s.label}</p>
                <p className="mt-2 text-20 font-bold text-heading">{s.value}</p>
              </Link>
            ))}
          </div>

          <Card title="Task completion">
            <div className="flex items-center gap-4">
              <div className="h-3 flex-1 overflow-hidden rounded-full bg-page" role="progressbar" aria-valuenow={data.taskCompletionPercent} aria-valuemin={0} aria-valuemax={100} aria-label="Task completion">
                <div className="h-full rounded-full bg-brand" style={{ width: `${data.taskCompletionPercent}%` }} />
              </div>
              <span className="text-16 font-bold text-heading">{data.taskCompletionPercent}%</span>
            </div>
            <p className="mt-2 text-14 text-muted">
              {data.tasks.byStatus.Completed ?? 0} of {data.tasks.total} tasks completed · {data.tasks.byStatus.Blocked ?? 0} blocked
            </p>
          </Card>

          <div className="grid gap-6 lg:grid-cols-2">
            <Card title="Open issues">
              {data.openIssues.length === 0 ? (
                <p className="text-14 text-muted">No open issues.</p>
              ) : (
                <ul className="flex flex-col divide-y divide-line">
                  {data.openIssues.map((i) => (
                    <li key={i.id} className="flex items-center justify-between gap-2 py-2">
                      <span className="text-14 text-ink">{i.title}</span>
                      <span className="flex gap-2">
                        <Badge value={i.severity} />
                        <Badge value={i.status} />
                      </span>
                    </li>
                  ))}
                </ul>
              )}
            </Card>
            <Card title="Recent entries">
              {data.recentEntries.length === 0 ? (
                <p className="text-14 text-muted">{readOnly ? 'No entries yet.' : 'No entries yet — start by adding a task.'}</p>
              ) : (
                <ul className="flex flex-col divide-y divide-line">
                  {data.recentEntries.map((e) => (
                    <li key={`${e.kind}-${e.id}`} className="flex items-center justify-between gap-2 py-2">
                      <span className="min-w-0">
                        <Link to={KIND_ROUTE[e.kind]} className="text-10 font-semibold tracking-wide text-link uppercase hover:underline">
                          {e.kind}
                        </Link>
                        <span className="block truncate text-14 text-ink">{e.title}</span>
                      </span>
                      <span className="flex shrink-0 items-center gap-2">
                        {e.status && <Badge value={e.status} />}
                        <span className="text-12 text-muted">{e.date}</span>
                      </span>
                    </li>
                  ))}
                </ul>
              )}
            </Card>
          </div>
        </div>
      )}
    </>
  )
}
