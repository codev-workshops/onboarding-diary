import { useQuery } from '@tanstack/react-query';
import { ArrowLeft, Pencil, Trash2 } from 'lucide-react';
import { useState } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import { Button } from '../../components/ui/Button';
import { buttonClasses } from '../../components/ui/button-classes';
import { Card } from '../../components/ui/Card';
import { feedbackKeys, getFeedback } from '../../lib/feedback-api';
import { EntryLoadState } from '../entries/EntryList';
import { useEntryListPath } from '../entries/entry-list';
import { useEntryScope } from '../entries/entry-scope';
import { formatDate } from '../tasks/task-format';
import { DeleteFeedbackDialog, FeedbackTypeBadge } from './feedback-ui';
import { DocumentTitle } from '../../components/DocumentTitle';

export function FeedbackDetailPage() {
  const { id = '' } = useParams();
  const location = useLocation();
  const navigate = useNavigate();
  const scope = useEntryScope();
  const listPath = useEntryListPath(scope.path('/feedback'));
  const [deleting, setDeleting] = useState(false);
  const query = useQuery({
    queryKey: feedbackKeys.detail(id),
    queryFn: () => getFeedback(id),
    select: scope.ensureOwner,
  });
  if (!query.isSuccess) {
    return (
      <EntryLoadState
        query={query}
        noun="Feedback"
        listPath={scope.path('/feedback')}
        listLabel="Back to feedback"
      />
    );
  }
  const feedback = query.data;

  return (
    <>
      <Link to={listPath} className="link mb-4 inline-flex items-center gap-1 text-sm">
        <ArrowLeft aria-hidden="true" className="size-4" />
        All feedback
      </Link>
      <Card>
        <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
          <div className="min-w-0">
            <DocumentTitle title={feedback.subject} />
            <h1 className="text-xl font-semibold break-words text-slate-900">{feedback.subject}</h1>
            <p className="mt-1 text-sm text-slate-600">{formatDate(feedback.date)}</p>
            <div className="mt-3 flex gap-2">
              <FeedbackTypeBadge type={feedback.type} />
            </div>
          </div>
          {!scope.readOnly && (
            <div className="flex shrink-0 gap-2">
              <Link
                to={`/feedback/${feedback.id}/edit`}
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
          <h2 className="text-sm font-medium text-slate-800">Details</h2>
          <p className="mt-1 text-sm break-words whitespace-pre-wrap text-slate-700">
            {feedback.details}
          </p>
        </div>
      </Card>
      {deleting && (
        <DeleteFeedbackDialog
          feedback={feedback}
          onClose={() => setDeleting(false)}
          onDeleted={() => navigate(listPath, { replace: true })}
        />
      )}
    </>
  );
}
