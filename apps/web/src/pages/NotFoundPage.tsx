import { Link } from 'react-router-dom';
import { DocumentTitle } from '../components/DocumentTitle';

export function NotFoundPage() {
  return (
    <main className="flex min-h-dvh flex-col items-center justify-center gap-4 p-4">
      <DocumentTitle title="Page not found" />
      <h1 className="text-xl font-semibold text-slate-900">Page not found</h1>
      <Link to="/" className="link">
        Go home
      </Link>
    </main>
  );
}
