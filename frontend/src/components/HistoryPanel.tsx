import { useCallback, useEffect, useState } from "react";
import { Alert, Box, Button, Stack, Typography } from "@mui/material";
import { listHistory, type HistoryEntry } from "../api/historyApi";
import type { CommentParent } from "../api/commentsApi";
import { extractErrorMessage } from "../api/client";

const PAGE_SIZE = 20;

interface HistoryPanelProps {
  parent: CommentParent;
  parentId: string;
  /** Re-loads from the first page whenever this changes or the tab becomes active. */
  refreshKey?: string | number;
  active?: boolean;
}

function roleLabel(role: string): string {
  if (role === "MANAGER") return " (Manager)";
  if (role === "ADMIN") return " (Admin)";
  return "";
}

function formatWhen(iso: string): string {
  return new Date(iso).toLocaleString(undefined, {
    dateStyle: "medium",
    timeStyle: "short",
  });
}

function describe(entry: HistoryEntry): string {
  if (entry.field === "Created") return "Created";
  if (entry.oldValue === null) return `${entry.field} added`;
  if (entry.newValue === null) return `${entry.field} removed`;
  return `${entry.field} changed`;
}

function Value({ value, struck }: { value: string | null; struck?: boolean }) {
  if (value === null) return null;
  return (
    <Typography
      variant="body2"
      component="span"
      sx={{
        whiteSpace: "pre-wrap",
        wordBreak: "break-word",
        color: struck ? "text.secondary" : "text.primary",
        textDecoration: struck ? "line-through" : "none",
      }}
    >
      {value}
    </Typography>
  );
}

/** Append-only field-level change history of a diary record, newest first (US-62). */
export function HistoryPanel({
  parent,
  parentId,
  refreshKey,
  active = true,
}: HistoryPanelProps) {
  const [entries, setEntries] = useState<HistoryEntry[]>([]);
  const [page, setPage] = useState(0);
  const [last, setLast] = useState(true);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(
    async (target: number) => {
      setLoading(true);
      try {
        const data = await listHistory(parent, parentId, target, PAGE_SIZE);
        setEntries((prev) =>
          target === 0 ? data.content : [...prev, ...data.content],
        );
        setPage(target);
        setLast(data.last);
        setError(null);
      } catch (err) {
        setError(extractErrorMessage(err, "Failed to load history."));
      } finally {
        setLoading(false);
      }
    },
    [parent, parentId],
  );

  useEffect(() => {
    if (active) void load(0);
  }, [load, refreshKey, active]);

  return (
    <Stack spacing={2}>
      {error && <Alert severity="error">{error}</Alert>}
      {!loading && !error && entries.length === 0 && (
        <Typography color="text.secondary">No history yet.</Typography>
      )}
      <Stack
        component="ol"
        spacing={1.5}
        sx={{ listStyle: "none", p: 0, m: 0 }}
        aria-label="History"
      >
        {entries.map((entry) => (
          <Box
            component="li"
            key={entry.id}
            sx={{ borderLeft: 2, borderColor: "divider", pl: 2 }}
          >
            <Typography variant="body2" color="text.secondary">
              {formatWhen(entry.occurredAt)} · {entry.actorName}
              {roleLabel(entry.actorRole)}
            </Typography>
            <Typography variant="body2" sx={{ fontWeight: 600 }}>
              {describe(entry)}
            </Typography>
            {entry.field === "Created" ? (
              <Value value={entry.newValue} />
            ) : (
              <Stack
                direction="row"
                spacing={1}
                alignItems="baseline"
                flexWrap="wrap"
                useFlexGap
              >
                <Value value={entry.oldValue} struck />
                {entry.oldValue !== null && entry.newValue !== null && (
                  <Typography variant="body2" component="span" aria-hidden>
                    →
                  </Typography>
                )}
                <Value value={entry.newValue} />
              </Stack>
            )}
          </Box>
        ))}
      </Stack>
      {!last && (
        <Box>
          <Button
            size="small"
            onClick={() => void load(page + 1)}
            disabled={loading}
          >
            Load more
          </Button>
        </Box>
      )}
    </Stack>
  );
}
