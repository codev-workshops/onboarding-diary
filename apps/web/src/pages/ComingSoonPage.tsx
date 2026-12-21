import { Card } from '../components/ui/Card';
import { PageHeader } from './PageHeader';

/** Placeholder for routes that later build steps fill in, so navigation and role guards work now. */
export function ComingSoonPage({ title }: { title: string }) {
  return (
    <>
      <PageHeader title={title} />
      <Card>
        <p className="text-sm text-slate-600">This page is coming soon.</p>
      </Card>
    </>
  );
}
