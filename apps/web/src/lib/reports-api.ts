import { type ReportPreview, ReportPreviewResponse } from '@onboarding-diary/shared';
import { apiDownload, apiRequest } from './api';

export const reportKeys = {
  all: ['reports'] as const,
  preview: (query: string) => ['reports', 'preview', query] as const,
};

/** `query` is everything but `format`. */
export async function previewReport(query: string): Promise<ReportPreview> {
  return (await apiRequest(`/reports?${query}&format=json`, { schema: ReportPreviewResponse }))
    .data;
}

/** Fetches the file and hands it to the browser as a download. */
export async function downloadReport(query: string, format: 'pdf' | 'csv'): Promise<void> {
  const { blob, filename } = await apiDownload(`/reports?${query}&format=${format}`);
  const url = URL.createObjectURL(blob);
  try {
    const link = document.createElement('a');
    link.href = url;
    link.download = filename ?? `onboarding-report.${format}`;
    document.body.append(link);
    link.click();
    link.remove();
  } finally {
    // Revoked after the click has started the download.
    setTimeout(() => URL.revokeObjectURL(url), 0);
  }
}
