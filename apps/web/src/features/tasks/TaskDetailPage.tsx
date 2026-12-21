import { TASK_CATEGORY_LABELS } from '@onboarding-diary/shared';
import { useQuery } from '@tanstack/react-query';
import { ArrowLeft, Pencil, Trash2 } from 'lucide-react';
import { useState } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import { Button } from '../../components/ui/Button';
import { buttonClasses } from '../../components/ui/button-classes';
import { Card } from '../../components/ui/Card';
import { getTask, taskKeys } from '../../lib/tasks-api';
import { TaskLoadState } from './TaskLoadState';
import { useEntryScope } from '../entries/entry-scope';
import { formatDate, useListPath } from './task-format';
import { DeleteTaskDialog, PriorityBadge, StatusBadge } from './task-ui';
import { DocumentTitle } from '../../components/DocumentTitle';

export function TaskDetailPage() {
  const { id = '' } = useParams();
  const location = useLocation();
  const navigate = useNavigate();
  const scope = useEntryScope();
  const listPath = useListPath();
  const [deleting, setDeleting] = useState(false);
  const query = useQuery({
    queryKey: taskKeys.detail(id),
    queryFn: () => getTask(id),
    select: scope.ensureOwner,
  });
  if (!query.isSuccess) return <TaskLoadState query={query} />;
  const task = query.data;

  return (
    <>
      <Link to={listPath} className="link mb-4 inline-flex items-center gap-1 text-sm">
        <ArrowLeft aria-hidden="true" className="size-4" />
        All tasks
      </Link>
      <Card>
        <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
          <div className="min-w-0">
            <DocumentTitle title={task.title} />
            <h1 className="text-xl font-semibold break-words text-slate-900">{task.title}</h1>
            <p className="mt-1 text-sm text-slate-600">
              {formatDate(task.date)} · {TASK_CATEGORY_LABELS[task.category]}
            </p>
            <div className="mt-3 flex gap-2">
              <StatusBadge status={task.status} />
              <PriorityBadge priority={task.priority} />
            </div>
          </div>
          {!scope.readOnly && (
            <div className="flex shrink-0 gap-2">
              <Link
                to={`/tasks/${task.id}/edit`}
                state={location.state}
                className={buttonClasses('secondary')}
              >
                <Pencil aria-hidden="true" className="size-4" />
                Edit
              </Link>
              <Button variant="secondary" onClick={() => setDeleting(true)}>
                <Trash2 aria-hidden="true" className="size-4 text-red-600" />
                Delete
              </Button>
            </div>
          )}
        </div>
        <div className="mt-6 border-t border-slate-100 pt-4">
          <h2 className="text-sm font-medium text-slate-800">Description</h2>
          <p className="mt-1 text-sm whitespace-pre-wrap text-slate-700">
            {task.description ?? <span className="text-slate-500">No description.</span>}
          </p>
        </div>
      </Card>
      {deleting && (
        <DeleteTaskDialog
          task={task}
          onClose={() => setDeleting(false)}
          onDeleted={() => navigate(listPath, { replace: true })}
        />
      )}
    </>
  );
}
