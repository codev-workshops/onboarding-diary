import { useCallback, useEffect, useRef, useState } from 'react';
import {
  Alert,
  Button,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableRow,
  TextField,
  Typography,
} from '@mui/material';
import { extractErrorMessage } from '../api/client';
import {
  addTimeEntry,
  deleteTimeEntry,
  formatMinutes,
  listTimeEntries,
  updateTimeEntry,
  type TimeEntry,
} from '../api/timeEntriesApi';

interface TimeEntriesPanelProps {
  taskId: string;
  /** The assignee of an open task logs time. */
  canLog: boolean;
  refreshKey?: string | number;
  /** Total minutes after every load, so the page header stays in step. */
  onTotalChange?: (minutes: number) => void;
}

interface FormState {
  entryDate: string;
  hours: string;
  note: string;
}

function today(): string {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
}

function emptyForm(): FormState {
  return { entryDate: today(), hours: '', note: '' };
}

/** Hours as typed (e.g. "1.5") to whole minutes; null unless 1 to 1440 minutes. */
export function toMinutes(hours: string): number | null {
  const value = Number(hours);
  if (!hours.trim() || !Number.isFinite(value)) return null;
  const minutes = Math.round(value * 60);
  return minutes >= 1 && minutes <= 1440 ? minutes : null;
}

function formatDate(date: string): string {
  return new Date(`${date}T00:00:00`).toLocaleDateString(undefined, { dateStyle: 'medium' });
}

export function TimeEntriesPanel({ taskId, canLog, refreshKey, onTotalChange }: TimeEntriesPanelProps) {
  const [entries, setEntries] = useState<TimeEntry[]>([]);
  const [form, setForm] = useState<FormState | null>(null);
  const [editing, setEditing] = useState<TimeEntry | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const onTotalChangeRef = useRef(onTotalChange);
  onTotalChangeRef.current = onTotalChange;

  const load = useCallback(async () => {
    try {
      const data = await listTimeEntries(taskId);
      setEntries(data);
      onTotalChangeRef.current?.(data.reduce((sum, e) => sum + e.minutes, 0));
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to load time entries.'));
    }
  }, [taskId]);

  useEffect(() => {
    setForm(null);
    setEditing(null);
    void load();
  }, [load, refreshKey]);

  const minutes = form ? toMinutes(form.hours) : null;
  const total = entries.reduce((sum, e) => sum + e.minutes, 0);

  const save = async () => {
    if (!form || minutes === null || !form.entryDate) return;
    setBusy(true);
    setError(null);
    const payload = { entryDate: form.entryDate, minutes, note: form.note.trim() || undefined };
    try {
      if (editing) {
        await updateTimeEntry(editing.id, { ...payload, version: editing.version });
      } else {
        await addTimeEntry(taskId, payload);
      }
      setForm(null);
      setEditing(null);
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to save time entry.'));
    } finally {
      await load();
      setBusy(false);
    }
  };

  const remove = async (entry: TimeEntry) => {
    setBusy(true);
    setError(null);
    try {
      await deleteTimeEntry(entry.id, entry.version);
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to delete time entry.'));
    } finally {
      await load();
      setBusy(false);
    }
  };

  return (
    <Stack spacing={1.5}>
      {error && (
        <Alert severity="error" onClose={() => setError(null)}>
          {error}
        </Alert>
      )}
      <Typography variant="body2">
        Total time: <strong>{formatMinutes(total)}</strong>
      </Typography>
      {entries.length === 0 ? (
        <Typography variant="body2" color="text.secondary">
          No time logged yet.
        </Typography>
      ) : (
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>Date</TableCell>
              <TableCell>Time</TableCell>
              <TableCell>Note</TableCell>
              <TableCell>Logged by</TableCell>
              <TableCell />
            </TableRow>
          </TableHead>
          <TableBody>
            {entries.map((e) => (
              <TableRow key={e.id} data-testid="time-entry">
                <TableCell>{formatDate(e.entryDate)}</TableCell>
                <TableCell>{formatMinutes(e.minutes)}</TableCell>
                <TableCell>{e.note ?? ''}</TableCell>
                <TableCell>{e.authorName}</TableCell>
                <TableCell align="right">
                  {e.canModify && (
                    <>
                      <Button
                        size="small"
                        disabled={busy}
                        onClick={() => {
                          setEditing(e);
                          setForm({ entryDate: e.entryDate, hours: String(e.minutes / 60), note: e.note ?? '' });
                        }}
                      >
                        Edit
                      </Button>
                      <Button size="small" color="error" disabled={busy} onClick={() => void remove(e)}>
                        Delete
                      </Button>
                    </>
                  )}
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      )}
      {form ? (
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} alignItems={{ sm: 'flex-start' }}>
          <TextField
            label="Date"
            type="date"
            size="small"
            value={form.entryDate}
            onChange={(e) => setForm({ ...form, entryDate: e.target.value })}
            slotProps={{ inputLabel: { shrink: true } }}
          />
          <TextField
            label="Hours"
            size="small"
            value={form.hours}
            onChange={(e) => setForm({ ...form, hours: e.target.value })}
            error={form.hours !== '' && minutes === null}
            helperText={form.hours !== '' && minutes === null ? 'Between 1 minute and 24 hours' : 'e.g. 1.5'}
            slotProps={{ htmlInput: { inputMode: 'decimal' } }}
            sx={{ width: { sm: 140 } }}
          />
          <TextField
            label="Note (optional)"
            size="small"
            value={form.note}
            onChange={(e) => setForm({ ...form, note: e.target.value })}
            slotProps={{ htmlInput: { maxLength: 500 } }}
            sx={{ flex: 1 }}
          />
          <Button variant="contained" disabled={busy || minutes === null || !form.entryDate} onClick={() => void save()}>
            {editing ? 'Save' : 'Add'}
          </Button>
          <Button
            disabled={busy}
            onClick={() => {
              setForm(null);
              setEditing(null);
            }}
          >
            Cancel
          </Button>
        </Stack>
      ) : (
        canLog && (
          <div>
            <Button size="small" variant="outlined" onClick={() => setForm(emptyForm())}>
              Log time
            </Button>
          </div>
        )
      )}
    </Stack>
  );
}
