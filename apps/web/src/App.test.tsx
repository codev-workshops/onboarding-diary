import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { App } from './App';

function renderAt(path: string) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <App />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

function mockFetch(response: Response) {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response));
}

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('App', () => {
  it('shows the API status when the health check succeeds', async () => {
    mockFetch(
      Response.json({
        status: 'ok',
        service: 'onboarding-diary-api',
        version: '0.0.0',
        uptimeSeconds: 3,
        timestamp: new Date().toISOString(),
      }),
    );
    renderAt('/');

    expect(screen.getByRole('heading', { name: 'Onboarding Diary' })).toBeInTheDocument();
    expect(await screen.findByText(/API ok/)).toBeInTheDocument();
    expect(fetch).toHaveBeenCalledWith('/api/v1/health');
  });

  it('shows an error when the API is unreachable', async () => {
    mockFetch(new Response(null, { status: 503 }));
    renderAt('/');

    expect(await screen.findByText('API unreachable')).toBeInTheDocument();
  });

  it('renders the not-found page for unknown routes', () => {
    mockFetch(new Response(null, { status: 404 }));
    renderAt('/does-not-exist');

    expect(screen.getByRole('heading', { name: 'Page not found' })).toBeInTheDocument();
  });
});
