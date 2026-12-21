import {
  type CreateFeedbackRequest,
  type Feedback,
  FeedbackListResponse,
  FeedbackResponse,
  type UpdateFeedbackRequest,
} from '@onboarding-diary/shared';
import { apiRequest } from './api';

export const feedbackKeys = {
  all: ['feedback'] as const,
  list: (query: string) => ['feedback', 'list', query] as const,
  detail: (id: string) => ['feedback', 'detail', id] as const,
};

export function listFeedback(query: string): Promise<FeedbackListResponse> {
  return apiRequest(`/feedback${query ? `?${query}` : ''}`, { schema: FeedbackListResponse });
}

export async function getFeedback(id: string): Promise<Feedback> {
  return (await apiRequest(`/feedback/${encodeURIComponent(id)}`, { schema: FeedbackResponse }))
    .data;
}

export async function createFeedback(body: CreateFeedbackRequest): Promise<Feedback> {
  return (await apiRequest('/feedback', { method: 'POST', body, schema: FeedbackResponse })).data;
}

export async function updateFeedback(id: string, body: UpdateFeedbackRequest): Promise<Feedback> {
  return (await apiRequest(`/feedback/${id}`, { method: 'PATCH', body, schema: FeedbackResponse }))
    .data;
}

export function deleteFeedback(id: string): Promise<void> {
  return apiRequest(`/feedback/${id}`, { method: 'DELETE' });
}
