export const SEARCH_ENTITY_TYPES = ["TASK", "ISSUE", "FEEDBACK", "NOTE"] as const;

export type SearchEntityType = (typeof SEARCH_ENTITY_TYPES)[number];

export interface HighlightSpan {
  start: number;
  end: number;
}

export interface SearchHit {
  id: number;
  type: SearchEntityType;
  title: string;
  snippet: string;
  titleHighlights: HighlightSpan[];
  snippetHighlights: HighlightSpan[];
  timestamp: string;
  targetUrl: string;
  subtitle: string | null;
}

export interface SearchGroup {
  type: SearchEntityType;
  totalCount: number;
  items: SearchHit[];
}

export interface SearchResponse {
  query: string;
  from: string | null;
  to: string | null;
  totalMatches: number;
  groups: SearchGroup[];
}

export interface SearchParams {
  q: string;
  types?: SearchEntityType[];
  from?: string;
  to?: string;
  limitPerType?: number;
}

export const SEARCH_ENTITY_LABELS: Record<SearchEntityType, string> = {
  TASK: "Tasks",
  ISSUE: "Issues",
  FEEDBACK: "Feedback",
  NOTE: "Notes",
};

export const SEARCH_ENTITY_SINGULAR: Record<SearchEntityType, string> = {
  TASK: "Task",
  ISSUE: "Issue",
  FEEDBACK: "Feedback",
  NOTE: "Note",
};
