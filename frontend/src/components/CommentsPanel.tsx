import { useCallback, useEffect, useRef, useState } from 'react';
import { Alert, Box, Button, Stack, TextField, Typography } from '@mui/material';
import {
  addComment,
  deleteComment,
  listComments,
  updateComment,
  type CommentItem,
  type CommentParent,
} from '../api/commentsApi';
import { extractErrorMessage } from '../api/client';

const MAX_LENGTH = 2000;

interface CommentsPanelProps {
  parent: CommentParent;
  parentId: string;
  /** Record version/status changes (e.g. closing) re-load the list so edit rights stay current. */
  refreshKey?: string | number;
  canComment: boolean;
  closedText?: string;
  onCountChange?: (count: number) => void;
}

function roleLabel(role: string): string {
  if (role === 'MANAGER') return ' (Manager)';
  if (role === 'ADMIN') return ' (Admin)';
  return '';
}

function formatWhen(iso: string): string {
  return new Date(iso).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' });
}

export function CommentsPanel({ parent, parentId, refreshKey, canComment, closedText, onCountChange }: CommentsPanelProps) {
  const [comments, setComments] = useState<CommentItem[]>([]);
  const [draft, setDraft] = useState('');
  const [editing, setEditing] = useState<CommentItem | null>(null);
  const [editBody, setEditBody] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const onCountChangeRef = useRef(onCountChange);
  onCountChangeRef.current = onCountChange;

  const load = useCallback(async () => {
    try {
      const data = await listComments(parent, parentId);
      setComments(data);
      onCountChangeRef.current?.(data.length);
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to load comments.'));
    }
  }, [parent, parentId]);

  useEffect(() => {
    void load();
  }, [load, refreshKey]);

  const run = async (action: () => Promise<void>, fallback: string) => {
    setBusy(true);
    setError(null);
    try {
      await action();
      await load();
    } catch (err) {
      setError(extractErrorMessage(err, fallback));
      await load();
    } finally {
      setBusy(false);
    }
  };

  const post = () =>
    run(async () => {
      await addComment(parent, parentId, draft.trim());
      setDraft('');
    }, 'Failed to post comment.');

  const saveEdit = () =>
    run(async () => {
      if (!editing) return;
      await updateComment(editing.id, editBody.trim(), editing.version);
      setEditing(null);
    }, 'Failed to update comment.');

  const remove = (comment: CommentItem) =>
    run(() => deleteComment(comment.id, comment.version), 'Failed to delete comment.');

  return (
    <Stack spacing={1.5}>
      {error && (
        <Alert severity="error" onClose={() => setError(null)}>
          {error}
        </Alert>
      )}
      {comments.length === 0 && (
        <Typography variant="body2" color="text.secondary">
          No comments yet.
        </Typography>
      )}
      {comments.map((c) => (
        <Box key={c.id} sx={{ border: 1, borderColor: 'divider', borderRadius: 1, p: 1.5 }} data-testid="comment">
          <Typography variant="caption" color="text.secondary">
            {c.authorName}
            {roleLabel(c.authorRole)} · {formatWhen(c.createdAt)}
            {c.edited ? ' · edited' : ''}
          </Typography>
          {editing?.id === c.id ? (
            <Stack spacing={1} sx={{ mt: 1 }}>
              <TextField
                label="Edit comment"
                value={editBody}
                onChange={(e) => setEditBody(e.target.value)}
                multiline
                minRows={2}
                fullWidth
                slotProps={{ htmlInput: { maxLength: MAX_LENGTH } }}
              />
              <Stack direction="row" spacing={1}>
                <Button size="small" variant="contained" disabled={busy || !editBody.trim()} onClick={() => void saveEdit()}>
                  Save
                </Button>
                <Button size="small" onClick={() => setEditing(null)} disabled={busy}>
                  Cancel
                </Button>
              </Stack>
            </Stack>
          ) : (
            <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap', mt: 0.5 }}>
              {c.body}
            </Typography>
          )}
          {c.canModify && editing?.id !== c.id && (
            <Stack direction="row" spacing={1} sx={{ mt: 0.5 }}>
              <Button
                size="small"
                onClick={() => {
                  setEditing(c);
                  setEditBody(c.body);
                }}
                disabled={busy}
              >
                Edit
              </Button>
              <Button size="small" color="error" onClick={() => void remove(c)} disabled={busy}>
                Delete
              </Button>
            </Stack>
          )}
        </Box>
      ))}
      {canComment ? (
        <Stack spacing={1}>
          <TextField
            label="Comment"
            placeholder="Write a comment (max 2,000 characters)"
            value={draft}
            onChange={(e) => setDraft(e.target.value)}
            multiline
            minRows={2}
            fullWidth
            helperText={`You can edit or delete your comment for 15 minutes. ${draft.length}/${MAX_LENGTH}`}
            slotProps={{ htmlInput: { maxLength: MAX_LENGTH } }}
          />
          <Box>
            <Button variant="contained" size="small" disabled={busy || !draft.trim()} onClick={() => void post()}>
              Post comment
            </Button>
          </Box>
        </Stack>
      ) : (
        closedText && (
          <Typography variant="body2" color="text.secondary">
            {closedText}
          </Typography>
        )
      )}
    </Stack>
  );
}
