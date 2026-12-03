import { useEffect, useState } from 'react';
import {
  Alert,
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  FormControl,
  InputLabel,
  MenuItem,
  Select,
  Stack,
  TextField,
  ToggleButton,
  ToggleButtonGroup,
  Typography,
} from '@mui/material';
import type { ReferenceItem } from '../api/adminApi';
import { extractErrorMessage } from '../api/client';
import type { IssueSeverity } from '../api/issuesApi';
import type { CreateTaskPayload, NewLinkedIssuePayload, TaskPriority } from '../api/tasksApi';
import { displayLabel } from '../api/types';

export interface LinkCandidate {
  id: string;
  title: string;
  status: string;
}

export type LinkSubmission =
  | { kind: 'existing'; id: string }
  | { kind: 'newIssue'; issue: NewLinkedIssuePayload }
  | { kind: 'newTask'; task: CreateTaskPayload };

interface LinkRecordDialogProps {
  open: boolean;
  /** `issue`: link an issue to a task. `task`: link a task to an issue. */
  target: 'issue' | 'task';
  candidates: LinkCandidate[];
  categories?: ReferenceItem[];
  intro?: string;
  onClose: () => void;
  onSubmit: (submission: LinkSubmission) => Promise<void>;
}

function today(): string {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
}

/** Link an existing record or create a new one and link it in one step (US-59). */
export function LinkRecordDialog({
  open,
  target,
  candidates,
  categories = [],
  intro,
  onClose,
  onSubmit,
}: LinkRecordDialogProps) {
  const noun = target === 'issue' ? 'issue' : 'task';
  const [mode, setMode] = useState<'existing' | 'new'>('existing');
  const [selectedId, setSelectedId] = useState('');
  const [entryDate, setEntryDate] = useState(today);
  const [title, setTitle] = useState('');
  const [description, setDescription] = useState('');
  const [severity, setSeverity] = useState<IssueSeverity>('MEDIUM');
  const [categoryId, setCategoryId] = useState('');
  const [priority, setPriority] = useState<TaskPriority>('MEDIUM');
  const [publish, setPublish] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (!open) return;
    setMode(candidates.length > 0 ? 'existing' : 'new');
    setSelectedId('');
    setEntryDate(today());
    setTitle('');
    setDescription('');
    setSeverity('MEDIUM');
    setCategoryId(categories[0]?.id ?? '');
    setPriority('MEDIUM');
    setPublish(true);
    setError(null);
    // Reset only when the dialog opens.
  }, [open]);

  const submit = async () => {
    let submission: LinkSubmission;
    if (mode === 'existing') {
      if (!selectedId) {
        setError(`Choose the ${noun} to link.`);
        return;
      }
      submission = { kind: 'existing', id: selectedId };
    } else {
      if (!entryDate || !title.trim() || !description.trim()) {
        setError('Date, title and description are required.');
        return;
      }
      if (target === 'issue') {
        submission = {
          kind: 'newIssue',
          issue: { entryDate, title: title.trim(), description: description.trim(), severity },
        };
      } else {
        if (!categoryId) {
          setError('Please select a task category.');
          return;
        }
        submission = {
          kind: 'newTask',
          task: {
            entryDate,
            title: title.trim(),
            description: description.trim(),
            categoryId,
            priority,
            initialStatus: publish ? 'TODO' : 'DRAFT',
          },
        };
      }
    }
    setSubmitting(true);
    setError(null);
    try {
      await onSubmit(submission);
    } catch (err) {
      setError(extractErrorMessage(err, `Failed to link ${noun}.`));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{target === 'issue' ? 'Link Issue' : 'Link Task'}</DialogTitle>
      <DialogContent>
        {intro && (
          <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
            {intro}
          </Typography>
        )}
        {error && (
          <Alert severity="error" sx={{ mb: 2 }}>
            {error}
          </Alert>
        )}
        <ToggleButtonGroup
          exclusive
          size="small"
          value={mode}
          onChange={(_, value: 'existing' | 'new' | null) => value && setMode(value)}
          sx={{ mb: 2 }}
        >
          <ToggleButton value="existing">Existing {noun}</ToggleButton>
          <ToggleButton value="new">New {noun}</ToggleButton>
        </ToggleButtonGroup>

        {mode === 'existing' ? (
          candidates.length === 0 ? (
            <Typography variant="body2" color="text.secondary">
              {target === 'issue'
                ? 'You have no unresolved issues to link. Create a new one instead.'
                : 'You have no open tasks to link. Create a new one instead.'}
            </Typography>
          ) : (
            <FormControl fullWidth>
              <InputLabel id="link-existing-label">{target === 'issue' ? 'Issue' : 'Task'}</InputLabel>
              <Select
                labelId="link-existing-label"
                label={target === 'issue' ? 'Issue' : 'Task'}
                value={selectedId}
                onChange={(e) => setSelectedId(e.target.value)}
              >
                {candidates.map((c) => (
                  <MenuItem key={c.id} value={c.id}>
                    {c.title} · {displayLabel(c.status)}
                  </MenuItem>
                ))}
              </Select>
            </FormControl>
          )
        ) : (
          <Stack spacing={2}>
            <TextField
              label="Entry Date"
              type="date"
              value={entryDate}
              onChange={(e) => setEntryDate(e.target.value)}
              slotProps={{ inputLabel: { shrink: true } }}
              required
            />
            <TextField
              label="Title"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              slotProps={{ htmlInput: { maxLength: 200 } }}
              required
            />
            {target === 'issue' ? (
              <FormControl fullWidth>
                <InputLabel id="link-new-severity-label">Severity</InputLabel>
                <Select
                  labelId="link-new-severity-label"
                  label="Severity"
                  value={severity}
                  onChange={(e) => setSeverity(e.target.value as IssueSeverity)}
                >
                  <MenuItem value="CRITICAL">Critical</MenuItem>
                  <MenuItem value="HIGH">High</MenuItem>
                  <MenuItem value="MEDIUM">Medium</MenuItem>
                  <MenuItem value="LOW">Low</MenuItem>
                </Select>
              </FormControl>
            ) : (
              <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
                <FormControl fullWidth>
                  <InputLabel id="link-new-category-label">Category</InputLabel>
                  <Select
                    labelId="link-new-category-label"
                    label="Category"
                    value={categoryId}
                    onChange={(e) => setCategoryId(e.target.value)}
                  >
                    {categories.map((c) => (
                      <MenuItem key={c.id} value={c.id}>
                        {c.name}
                      </MenuItem>
                    ))}
                  </Select>
                </FormControl>
                <FormControl fullWidth>
                  <InputLabel id="link-new-priority-label">Priority</InputLabel>
                  <Select
                    labelId="link-new-priority-label"
                    label="Priority"
                    value={priority}
                    onChange={(e) => setPriority(e.target.value as TaskPriority)}
                  >
                    <MenuItem value="HIGH">High</MenuItem>
                    <MenuItem value="MEDIUM">Medium</MenuItem>
                    <MenuItem value="LOW">Low</MenuItem>
                  </Select>
                </FormControl>
              </Stack>
            )}
            <TextField
              label="Description"
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              multiline
              minRows={3}
              slotProps={{ htmlInput: { maxLength: 4000 } }}
              required
            />
            {target === 'task' && (
              <ToggleButtonGroup
                exclusive
                size="small"
                value={publish ? 'TODO' : 'DRAFT'}
                onChange={(_, value: string | null) => value && setPublish(value === 'TODO')}
              >
                <ToggleButton value="TODO">Publish to To Do</ToggleButton>
                <ToggleButton value="DRAFT">Save as Draft</ToggleButton>
              </ToggleButtonGroup>
            )}
            {target === 'issue' && (
              <Typography variant="caption" color="text.secondary">
                The new issue is submitted as Open.
              </Typography>
            )}
          </Stack>
        )}
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={() => void submit()} disabled={submitting}>
          {mode === 'existing' ? `Link ${noun}` : `Create & link ${noun}`}
        </Button>
      </DialogActions>
    </Dialog>
  );
}
