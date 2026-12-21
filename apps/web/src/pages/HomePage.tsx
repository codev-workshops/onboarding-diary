import { useQuery } from '@tanstack/react-query';
import { fetchHealth } from '../lib/api';

function ApiStatus() {
  const { data, isPending, isError } = useQuery({
    queryKey: ['health'],
    queryFn: fetchHealth,
    retry: false,
  });

  if (isPending) {
    return <span className="text-slate-500">Checking API…</span>;
  }
  if (isError) {
    return <span className="font-medium text-red-600">API unreachable</span>;
  }
  return (
    <span className="font-medium text-emerald-600">
      API {data.status} · v{data.version}
    </span>
  );
}

export function HomePage() {
  return (
    <main className="flex min-h-screen items-center justify-center bg-slate-50 p-4">
      <section className="w-full max-w-md rounded-xl bg-white p-6 shadow-sm ring-1 ring-slate-200 sm:p-8">
        <h1 className="text-2xl font-semibold text-slate-900">Onboarding Diary</h1>
        <p className="mt-2 text-slate-600">
          Document your onboarding journey: tasks, issues, feedback and notes.
        </p>
        <p className="mt-6 text-sm" role="status">
          <ApiStatus />
        </p>
      </section>
    </main>
  );
}
