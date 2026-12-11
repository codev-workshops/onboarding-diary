import type { HighlightSpan } from "./types";

export interface HighlightTextProps {
  text: string;
  highlights: HighlightSpan[];
  className?: string;
}

function normalizeSpans(textLength: number, highlights: HighlightSpan[]): HighlightSpan[] {
  if (textLength === 0 || highlights.length === 0) return [];

  const valid = highlights
    .map((span) => ({
      start: Math.max(0, Math.min(textLength, Math.floor(span.start))),
      end: Math.max(0, Math.min(textLength, Math.floor(span.end))),
    }))
    .filter((span) => span.end > span.start)
    .sort((a, b) => a.start - b.start || a.end - b.end);

  const merged: HighlightSpan[] = [];
  for (const span of valid) {
    const previous = merged[merged.length - 1];
    if (previous && span.start <= previous.end) {
      previous.end = Math.max(previous.end, span.end);
    } else {
      merged.push({ ...span });
    }
  }
  return merged;
}

/** Renders plain text with safe `<mark>` segments derived from offset spans (never uses innerHTML). */
export function HighlightText({ text, highlights, className }: HighlightTextProps) {
  const spans = normalizeSpans(text.length, highlights);
  if (spans.length === 0) {
    return <span className={className}>{text}</span>;
  }

  const segments: Array<{ key: string; value: string; highlighted: boolean }> = [];
  let cursor = 0;

  for (const span of spans) {
    if (span.start > cursor) {
      segments.push({ key: `t-${cursor}`, value: text.slice(cursor, span.start), highlighted: false });
    }
    segments.push({ key: `h-${span.start}-${span.end}`, value: text.slice(span.start, span.end), highlighted: true });
    cursor = span.end;
  }

  if (cursor < text.length) {
    segments.push({ key: `t-${cursor}`, value: text.slice(cursor), highlighted: false });
  }

  return (
    <span className={className}>
      {segments.map((segment) =>
        segment.highlighted ? (
          <mark
            key={segment.key}
            data-testid="search-highlight"
            className="bg-warning-soft text-foreground rounded px-0.5 font-medium"
          >
            {segment.value}
          </mark>
        ) : (
          <span key={segment.key}>{segment.value}</span>
        ),
      )}
    </span>
  );
}
