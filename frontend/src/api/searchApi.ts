import { apiClient } from './client';
import type { TagMatchMode } from './tagsApi';

export type SearchType = 'ALL' | 'TASK' | 'ISSUE' | 'FEEDBACK' | 'NOTE';

export interface SearchHit {
  id: string;
  type: Exclude<SearchType, 'ALL'>;
  title: string;
  status: string;
  entryDate: string;
  recruitId: string;
  recruitName: string;
  tags: string[];
}

export interface SearchGroup {
  items: SearchHit[];
  totalElements: number;
  totalPages: number;
  page: number;
  size: number;
}

export interface SearchCounts {
  tasks: number;
  issues: number;
  feedback: number;
  notes: number;
  total: number;
}

export interface SearchResponse {
  query: string;
  type: SearchType;
  tags: string[];
  tagMatch: TagMatchMode;
  counts: SearchCounts;
  tasks: SearchGroup;
  issues: SearchGroup;
  feedback: SearchGroup;
  notes: SearchGroup;
}

export interface SearchParams {
  q?: string;
  type?: SearchType;
  tags?: string[];
  tag_match?: TagMatchMode;
  recruit_id?: string;
  department_id?: string;
  page?: number;
  size?: number;
}

export async function searchRecords(params: SearchParams): Promise<SearchResponse> {
  const query: Record<string, string | number | undefined> = {
    q: params.q?.trim() || undefined,
    type: params.type && params.type !== 'ALL' ? params.type : undefined,
    tags: params.tags && params.tags.length > 0 ? params.tags.join(',') : undefined,
    tag_match: params.tags && params.tags.length > 1 ? (params.tag_match ?? 'ANY') : undefined,
    recruit_id: params.recruit_id || undefined,
    department_id: params.department_id || undefined,
    page: params.page ?? 0,
    size: params.size ?? 20,
  };
  const res = await apiClient.get<SearchResponse>('/api/search', { params: query });
  return res.data;
}
