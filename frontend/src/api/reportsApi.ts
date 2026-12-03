import axios from 'axios';
import { apiClient } from './client';

export type ReportType = 'TASKS' | 'ISSUES' | 'FEEDBACK' | 'COMBINED';

export interface ReportParams {
  type: ReportType;
  date_from?: string;
  date_to?: string;
  recruit_id?: string;
  include_notes?: boolean;
  include_drafts?: boolean;
}

function filenameFromDisposition(disposition: string | undefined, fallback: string): string {
  const match = disposition?.match(/filename="?([^";]+)"?/i);
  return match?.[1] ?? fallback;
}

export async function downloadReportCsv(params: ReportParams): Promise<void> {
  let response;
  try {
    response = await apiClient.get<Blob>('/api/reports/export', {
      params: { ...params, format: 'CSV' },
      responseType: 'blob',
    });
  } catch (err) {
    // Error bodies arrive as Blob because of responseType; decode them so the UI can show the server message.
    if (axios.isAxiosError(err) && err.response?.data instanceof Blob) {
      try {
        err.response.data = JSON.parse(await err.response.data.text());
      } catch {
        // keep original error payload
      }
    }
    throw err;
  }
  const blobUrl = window.URL.createObjectURL(new Blob([response.data], { type: 'text/csv;charset=utf-8;' }));
  const link = document.createElement('a');
  link.href = blobUrl;
  link.setAttribute(
    'download',
    filenameFromDisposition(response.headers?.['content-disposition'], `onboarding-${params.type.toLowerCase()}.csv`)
  );
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.URL.revokeObjectURL(blobUrl);
}
