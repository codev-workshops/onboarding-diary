import { useCurrentUser } from '../auth/auth-context';
import { Card } from '../components/ui/Card';
import { PageHeader } from './PageHeader';

export function DashboardPage() {
  const user = useCurrentUser();
  const firstName = user.name.split(' ')[0];

  return (
    <>
      <PageHeader title={`Welcome, ${firstName}`} />
      <Card
        title="Dashboard"
        description="Counts, task progress and recent entries will appear here."
      >
        <p className="text-sm text-slate-600">This page is coming soon.</p>
      </Card>
    </>
  );
}
