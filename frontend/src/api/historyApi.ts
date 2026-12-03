import { apiClient } from "./client";
import type { CommentParent } from "./commentsApi";
import type { PageResponse } from "./types";

export interface HistoryEntry {
  id: string;
  actorId: string;
  actorName: string;
  actorRole: string;
  occurredAt: string;
  field: string;
  oldValue: string | null;
  newValue: string | null;
}

export async function listHistory(
  parent: CommentParent,
  parentId: string,
  page = 0,
  size = 20,
): Promise<PageResponse<HistoryEntry>> {
  const { data } = await apiClient.get<PageResponse<HistoryEntry>>(
    `/api/${parent}/${parentId}/history`,
    {
      params: { page, size },
    },
  );
  return data;
}
