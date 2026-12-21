import { useQuery } from '@tanstack/react-query';
import { ArrowLeft, CheckCircle2, Pencil, Trash2 } from 'lucide-react';
import { useState } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import { Button } from '../../components/ui/Button';
import { buttonClasses } from '../../components/ui/button-classes';
import { Card } from '../../components/ui/Card';
import { getIssue, issueKeys } from '../../lib/issues-api';
import { useEntryScope } from '../entries/entry-scope';
import { formatDate } from '../tasks/task-format';
import { IssueLoadState } from './IssueLoadState';
import { useIssueListPath } from './issue-format';
import { DeleteIssueDialog, IssueStatusBadge, ResolveIssueDialog, SeverityBadge } from './issue-ui';
import { DocumentTitle } from '../../components/DocumentTitle';

export function IssueDetailPage() {
  const { id = '' } = useParams();
  const location = useLocation();
  const navigate = useNavigate();
  const scope = useEntryScope();
  const listPath = useIssueListPath();
  const [dialog, setDialog] = useState<'resolve' | 'delete' | null>(null);
  const query = useQuery({
    queryKey: issueKeys.detail(id),
    queryFn: () => getIssue(id),
    select: scope.ensureOwner,
  });
  if (!query.isSuccess) return <IssueLoadState query={query} />;
  const issue = query.data;

  return (
    <>
      <Link to={listPath} className="link mb-4 inline-flex items-center gap-1 text-sm">
        <ArrowLeft aria-hidden="true" className="size-4" />
        All issues
      </Link>
      <Card>
        <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
          <div className="min-w-0">
            <DocumentTitle title={issue.title} />
            <h1 className="text-xl font-semibold break-words text-slate-900">{issue.title}</h1>
            <p className="mt-1 text-sm text-slate-600">{formatDate(issue.date)}</p>
            <div className="mt-3 flex gap-2">
              <IssueStatusBadge status={issue.status} />
              <SeverityBadge severity={issue.severity} />
            </div>
          </div>
          {!scope.readOnly && (
            <div className="flex shrink-0 flex-wrap gap-2">
              {issue.status !== 'RESOLVED' && (
                <Button variant="secondary" onClick={() => setDialog('resolve')}>
                  <CheckCircle2 aria-hidden="true" className="size-4 text-emerald-600" />
                  Resolve
                </Button>
              )}
              <Link
                to={`/issues/${issue.id}/edit`}
                state={location.state}
                className={buttonClasses('secondary')}
              >
                <Pencil aria-hidden="true" className="size-4" />
                Edit
              </Link>
              <Button variant="secondary" onClick={() => setDialog('delete')}>
                <Trash2 aria-hidden="true" className="size-4 text-red-600" />
                Delete
              </Button>
            </div>
          )}
        </div>
        <div className="mt-6 border-t border-slate-100 pt-4">
          <h2 className="text-sm font-medium text-slate-800">Description</h2>
          <p className="mt-1 text-sm whitespace-pre-wrap text-slate-700">{issue.description}</p>
        </div>
        {issue.resolutionNotes && (
          <div className="mt-4 border-t border-slate-100 pt-4">
            <h2 className="text-sm font-medium text-slate-800">
              Resolution notes
              {issue.resolvedAt && (
                <span className="ml-2 font-normal text-slate-500">
                  Resolved {new Date(issue.resolvedAt).toLocaleDateString()}
                </span>
              )}
            </h2>
            <p className="mt-1 text-sm whitespace-pre-wrap text-slate-700">
              {issue.resolutionNotes}
            </p>
          </div>
        )}
      </Card>
      {dialog === 'resolve' && <ResolveIssueDialog issue={issue} onClose={() => setDialog(null)} />}
      {dialog === 'delete' && (
        <DeleteIssueDialog
          issue={issue}
          onClose={() => setDialog(null)}
          onDeleted={() => navigate(listPath, { replace: true })}
        />
      )}
    </>
  );
}
