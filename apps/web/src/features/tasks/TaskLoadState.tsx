import type { UseQueryResult } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Card } from '../../components/ui/Card';
import { FullPageSpinner } from '../../components/ui/Spinner';
import { ApiError } from '../../lib/api';
import { errorMessage } from './task-format';

/** Loading and error states for a single-task page. */
export function TaskLoadState({ query }: { query: UseQueryResult<unknown> }) {
  if (query.isPending) return <FullPageSpinner />;
  const missing = query.error instanceof ApiError && query.error.code === 'NOT_FOUND';
  return (
    <Card title={missing ? 'Task not found' : 'Could not load this task'}>
      <p className="text-sm text-slate-600">
        {missing ? 'It may have been deleted.' : errorMessage(query.error)}
      </p>
      <Link to="/tasks" className="link mt-4 inline-block text-sm">
        Back to tasks
      </Link>
    </Card>
  );
}
