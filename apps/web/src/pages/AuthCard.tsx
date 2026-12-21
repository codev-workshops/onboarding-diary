import { BookOpen } from 'lucide-react';
import type { ReactNode } from 'react';
import { DocumentTitle } from '../components/DocumentTitle';

/** Centered card used by the login and sign-up pages. */
export function AuthCard({ title, children }: { title: string; children: ReactNode }) {
  return (
    <main className="flex min-h-dvh items-start justify-center bg-slate-50 px-4 py-10 sm:items-center">
      <div className="w-full max-w-md">
        <p className="mb-6 flex items-center justify-center gap-2 text-lg font-semibold text-slate-900">
          <BookOpen aria-hidden="true" className="size-6 text-indigo-600" />
          Onboarding Diary
        </p>
        <section className="rounded-xl bg-white p-6 shadow-sm ring-1 ring-slate-200 sm:p-8">
          <DocumentTitle title={title} />
          <h1 className="text-xl font-semibold text-slate-900">{title}</h1>
          <div className="mt-6">{children}</div>
        </section>
      </div>
    </main>
  );
}
