import type { UseQueryResult } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Card } from '../../components/ui/Card';
import { FullPageSpinner } from '../../components/ui/Spinner';
import { ApiError } from '../../lib/api';
import { useEntryScope } from '../entries/entry-scope';
import { errorMessage } from '../tasks/task-format';

/** Loading and error states for a single-issue page. */
export function IssueLoadState({ query }: { query: UseQueryResult<unknown> }) {
  const scope = useEntryScope();
  if (query.isPending) return <FullPageSpinner />;
  const missing = query.error instanceof ApiError && query.error.code === 'NOT_FOUND';
  return (
    <Card title={missing ? 'Issue not found' : 'Could not load this issue'}>
      <p className="text-sm text-slate-600">
        {missing ? 'It may have been deleted.' : errorMessage(query.error)}
      </p>
      <Link to={scope.path('/issues')} className="link mt-4 inline-block text-sm">
        Back to issues
      </Link>
    </Card>
  );
}
