import { Link } from 'react-router-dom';
import { Card } from '../components/ui/Card';
import { PageHeader } from './PageHeader';

export function ForbiddenPage() {
  return (
    <>
      <PageHeader title="Access denied" />
      <Card>
        <p className="text-sm text-slate-600">Your role doesn&apos;t have access to that page.</p>
        <Link to="/dashboard" className="link mt-4 inline-block text-sm">
          Go to your dashboard
        </Link>
      </Card>
    </>
  );
}
