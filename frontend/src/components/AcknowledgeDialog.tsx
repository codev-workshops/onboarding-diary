import { useEffect, useState } from 'react';
import {
  Alert,
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  TextField,
  Typography,
} from '@mui/material';
import { extractErrorMessage } from '../api/client';

interface AcknowledgeDialogProps {
  open: boolean;
  recordLabel: 'feedback' | 'note';
  onClose: () => void;
  onSubmit: (comment: string | undefined) => Promise<void>;
}

/** Manager "Acknowledge & close" with an optional comment (US-61). */
export function AcknowledgeDialog({ open, recordLabel, onClose, onSubmit }: AcknowledgeDialogProps) {
  const [comment, setComment] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (open) {
      setComment('');
      setError(null);
    }
  }, [open]);

  const submit = async () => {
    setBusy(true);
    setError(null);
    try {
      await onSubmit(comment.trim() || undefined);
    } catch (err) {
      setError(extractErrorMessage(err, `Failed to close the ${recordLabel}.`));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Dialog open={open} onClose={() => !busy && onClose()} maxWidth="xs" fullWidth>
      <DialogTitle>Acknowledge &amp; close</DialogTitle>
      <DialogContent>
        {error && (
          <Alert severity="error" sx={{ mb: 2 }}>
            {error}
          </Alert>
        )}
        <TextField
          label="Comment (optional)"
          value={comment}
          onChange={(e) => setComment(e.target.value)}
          multiline
          minRows={2}
          fullWidth
          sx={{ mt: 1 }}
          slotProps={{ htmlInput: { maxLength: 2000 } }}
        />
        <Typography variant="caption" color="text.secondary" display="block" sx={{ mt: 1 }}>
          The {recordLabel} becomes read-only for everyone; no new comments.
        </Typography>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose} disabled={busy}>
          Cancel
        </Button>
        <Button variant="contained" onClick={() => void submit()} disabled={busy}>
          Close {recordLabel}
        </Button>
      </DialogActions>
    </Dialog>
  );
}
