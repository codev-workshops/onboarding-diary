import { useCallback, useEffect, useState } from 'react';
import { Link as RouterLink, useNavigate, useParams } from 'react-router-dom';
import axios from 'axios';
import {
  Alert,
  Box,
  Breadcrumbs,
  Button,
  Chip,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  Divider,
  FormControl,
  Grid2 as Grid,
  InputLabel,
  Link,
  MenuItem,
  Paper,
  Select,
  Stack,
  TextField,
  Typography,
} from '@mui/material';
import { useAuth } from '../../auth/AuthContext';
import { listTaskCategories, type ReferenceItem } from '../../api/adminApi';
import { ReferenceOption } from '../../components/ReferenceOption';
import {
  deleteTask,
  getTask,
  updateTask,
  type TaskItem,
  type TaskPriority,
  type TaskStatus,
} from '../../api/tasksApi';
import { extractErrorMessage } from '../../api/client';
import type { ApiErrorEnvelope } from '../../api/types';
import {
  formatTaskPriority,
  formatTaskStatus,
  taskPriorityColor,
  taskStatusColor,
} from './TaskLogPage';

function nextStatusAction(status: TaskStatus): { target: TaskStatus; label: string } | null {
  switch (status) {
    case 'DRAFT':
      return { target: 'TODO', label: 'Publish to To Do' };
    case 'TODO':
      return { target: 'IN_PROGRESS', label: 'Start In Progress' };
    case 'IN_PROGRESS':
      return { target: 'COMPLETED', label: 'Mark Completed' };
    case 'COMPLETED':
      return null;
  }
}

export function TaskDetailPage() {
  const { id } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const { user } = useAuth();

  const [task, setTask] = useState<TaskItem | null>(null);
  const [categories, setCategories] = useState<ReferenceItem[]>([]);
  const [allCategories, setAllCategories] = useState<ReferenceItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);
  const [conflict, setConflict] = useState(false);
  const [saving, setSaving] = useState(false);
  const [confirmAction, setConfirmAction] = useState<
    | null
    | { kind: 'DELETE' }
    | { kind: 'TRANSITION'; target: TaskStatus; label: string; message: string }
  >(null);

  // Editable form state
  const [entryDate, setEntryDate] = useState('');
  const [title, setTitle] = useState('');
  const [description, setDescription] = useState('');
  const [categoryId, setCategoryId] = useState('');
  const [priority, setPriority] = useState<TaskPriority>('MEDIUM');

  const loadTask = useCallback(async () => {
    if (!id) return;
    setLoading(true);
    setError(null);
    setSuccess(null);
    setConflict(false);
    setConfirmAction(null);
    try {
      const data = await getTask(id);
      setTask(data);
      setEntryDate(data.entryDate);
      setTitle(data.title);
      setDescription(data.description);
      setCategoryId(data.categoryId);
      setPriority(data.priority);
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to load task details.'));
    } finally {
      setLoading(false);
    }
  }, [id]);

  useEffect(() => {
    void loadTask();
    listTaskCategories()
      .then(setCategories)
      .catch(() => {});
    listTaskCategories(true)
      .then(setAllCategories)
      .catch(() => {});
  }, [loadTask]);

  const currentCategoryActive = task ? allCategories.find((c) => c.id === task.categoryId)?.active : undefined;

  const canAdvance = Boolean(
    task && user?.role === 'RECRUIT' && task.assigneeId === user.id && task.status !== 'COMPLETED',
  );
  const canEdit = canAdvance && task?.creatorId === user?.id;

  const handleSave = async (nextStatus?: TaskStatus) => {
    if (!task) return;
    if (!title.trim()) {
      setError('Task title cannot be blank.');
      return;
    }
    if (!description.trim()) {
      setError('Task description cannot be blank.');
      return;
    }
    setSaving(true);
    setError(null);
    setSuccess(null);
    setConflict(false);
    try {
      const updated = await updateTask(task.id, {
        entryDate,
        title: title.trim(),
        description: description.trim(),
        categoryId,
        priority,
        status: nextStatus,
        version: task.version,
      });
      setTask(updated);
      setEntryDate(updated.entryDate);
      setTitle(updated.title);
      setDescription(updated.description);
      setCategoryId(updated.categoryId);
      setPriority(updated.priority);
      setSuccess(
        nextStatus ? `Task moved to ${formatTaskStatus(updated.status)}.` : 'Task changes saved.',
      );
    } catch (err) {
      if (
        axios.isAxiosError<ApiErrorEnvelope>(err) &&
        err.response?.data?.error?.code === 'OPTIMISTIC_LOCK_CONFLICT'
      ) {
        setConflict(true);
      }
      setError(extractErrorMessage(err, 'Failed to update task.'));
    } finally {
      setSaving(false);
    }
  };

  const handleDelete = async () => {
    if (!task) return;
    setSaving(true);
    setError(null);
    try {
      await deleteTask(task.id);
      navigate('/tasks', { replace: true });
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to delete draft task.'));
      setSaving(false);
    }
  };

  if (loading) {
    return (
      <Paper sx={{ p: 3 }}>
        <Typography>Loading task...</Typography>
      </Paper>
    );
  }

  if (!task) {
    return (
      <Box>
        <Breadcrumbs sx={{ mb: 2 }}>
          <Link component={RouterLink} to="/tasks" underline="hover">
            Task Log
          </Link>
          <Typography color="text.primary">Not Found</Typography>
        </Breadcrumbs>
        <Alert severity="error">{error ?? 'Task not found.'}</Alert>
      </Box>
    );
  }

  const transition = nextStatusAction(task.status);

  return (
    <Box>
      <Breadcrumbs sx={{ mb: 2 }}>
        <Link component={RouterLink} to="/tasks" underline="hover">
          Task Log
        </Link>
        <Typography color="text.primary">{task.title}</Typography>
      </Breadcrumbs>

      <Paper sx={{ p: 3 }}>
        <Stack
          direction={{ xs: 'column', sm: 'row' }}
          justifyContent="space-between"
          alignItems={{ xs: 'flex-start', sm: 'center' }}
          spacing={1.5}
          sx={{ mb: 2 }}
        >
          <Box>
            <Typography variant="h5" fontWeight={700}>
              {task.title}
            </Typography>
            <Stack direction="row" spacing={1} sx={{ mt: 1 }}>
              <Chip
                size="small"
                label={formatTaskStatus(task.status)}
                color={taskStatusColor(task.status)}
              />
              <Chip
                size="small"
                label={formatTaskPriority(task.priority)}
                color={taskPriorityColor(task.priority)}
              />
              <Chip size="small" variant="outlined" label={`v${task.version}`} />
            </Stack>
          </Box>

          {canAdvance && (
            <Stack direction="row" spacing={1}>
              {canEdit && task.status === 'DRAFT' && (
                <Button
                  color="error"
                  variant="outlined"
                  onClick={() => setConfirmAction({ kind: 'DELETE' })}
                  disabled={saving}
                >
                  Delete Draft
                </Button>
              )}
              {transition && (
                <Button
                  variant="contained"
                  onClick={() => {
                    if (transition.target === 'TODO') {
                      setConfirmAction({
                        kind: 'TRANSITION',
                        target: 'TODO',
                        label: transition.label,
                        message:
                          'Publishing this task makes it visible to your Manager and Admin and it can no longer be deleted. Continue?',
                      });
                    } else if (transition.target === 'COMPLETED') {
                      setConfirmAction({
                        kind: 'TRANSITION',
                        target: 'COMPLETED',
                        label: transition.label,
                        message:
                          'Completed tasks are locked and cannot be edited afterward. Mark this task as Completed?',
                      });
                    } else {
                      void handleSave(transition.target);
                    }
                  }}
                  disabled={saving}
                >
                  {transition.label}
                </Button>
              )}
            </Stack>
          )}
        </Stack>

        {error && (
          <Alert
            severity="error"
            sx={{ mb: 2 }}
            action={
              conflict ? (
                <Button color="inherit" size="small" onClick={() => void loadTask()}>
                  Reload Latest
                </Button>
              ) : undefined
            }
          >
            {error}
          </Alert>
        )}
        {success && (
          <Alert severity="success" sx={{ mb: 2 }}>
            {success}
          </Alert>
        )}

        <Grid container spacing={2.5} sx={{ mb: 3 }}>
          <Grid size={{ xs: 12, sm: 6, md: 3 }}>
            <Stack spacing={0.5}>
              <Typography variant="caption" color="text.secondary">
                Assignee (Recruit)
              </Typography>
              <Typography variant="body2" fontWeight={600}>
                {task.assigneeName}
              </Typography>
            </Stack>
          </Grid>
          <Grid size={{ xs: 12, sm: 6, md: 3 }}>
            <Stack spacing={0.5}>
              <Typography variant="caption" color="text.secondary">
                Created by
              </Typography>
              <Typography variant="body2" fontWeight={600}>
                {task.creatorName}
              </Typography>
            </Stack>
          </Grid>
          <Grid size={{ xs: 12, sm: 6, md: 3 }}>
            <Stack spacing={0.5}>
              <Typography variant="caption" color="text.secondary">
                Stamped Department
              </Typography>
              <Typography variant="body2" fontWeight={600}>
                {task.departmentName ?? 'Stamped on publish'}
              </Typography>
            </Stack>
          </Grid>
          <Grid size={{ xs: 12, sm: 6, md: 3 }}>
            <Stack spacing={0.5}>
              <Typography variant="caption" color="text.secondary">
                Stamped Manager
              </Typography>
              <Typography variant="body2" fontWeight={600}>
                {task.managerName ?? 'Unassigned'}
              </Typography>
            </Stack>
          </Grid>
          <Grid size={{ xs: 12, sm: 6, md: 3 }}>
            <Stack spacing={0.5}>
              <Typography variant="caption" color="text.secondary">
                Entry Date
              </Typography>
              <Typography variant="body2" fontWeight={600}>
                {task.entryDate}
              </Typography>
            </Stack>
          </Grid>
        </Grid>

        <Divider sx={{ mb: 3 }} />

        {canEdit ? (
          <Stack spacing={2.5}>
            <TextField
              label="Title"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              slotProps={{ htmlInput: { maxLength: 200 } }}
              fullWidth
            />
            <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
              <TextField
                label="Entry Date"
                type="date"
                value={entryDate}
                onChange={(e) => setEntryDate(e.target.value)}
                slotProps={{ inputLabel: { shrink: true } }}
                fullWidth
              />
              <FormControl fullWidth>
                <InputLabel id="detail-category-label">Category</InputLabel>
                <Select
                  labelId="detail-category-label"
                  label="Category"
                  value={categoryId}
                  onChange={(e) => setCategoryId(e.target.value)}
                >
                  {task.categoryId && !categories.some((c) => c.id === task.categoryId) && (
                    // The current category is no longer selectable; keep it until the recruit picks another (US-56).
                    <MenuItem value={task.categoryId} disabled>
                      <ReferenceOption name={task.categoryName} active={false} />
                    </MenuItem>
                  )}
                  {categories.map((c) => (
                    <MenuItem key={c.id} value={c.id}>
                      {c.name}
                    </MenuItem>
                  ))}
                </Select>
              </FormControl>
              <FormControl fullWidth>
                <InputLabel id="detail-priority-label">Priority</InputLabel>
                <Select
                  labelId="detail-priority-label"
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
            <TextField
              label="Description"
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              multiline
              minRows={5}
              slotProps={{ htmlInput: { maxLength: 4000 } }}
              fullWidth
            />
            <Stack direction="row" justifyContent="flex-end">
              <Button variant="contained" onClick={() => void handleSave()} disabled={saving}>
                {saving ? 'Saving...' : 'Save Changes'}
              </Button>
            </Stack>
          </Stack>
        ) : (
          <Stack spacing={2.5}>
            <Stack spacing={0.5}>
              <Typography variant="caption" color="text.secondary">
                Category
              </Typography>
              <Typography variant="body1" component="div">
                <ReferenceOption name={task.categoryName} active={currentCategoryActive} />
              </Typography>
            </Stack>
            <Stack spacing={0.5}>
              <Typography variant="caption" color="text.secondary">
                Description
              </Typography>
              <Typography variant="body1" sx={{ whiteSpace: 'pre-wrap' }}>
                {task.description}
              </Typography>
            </Stack>
          </Stack>
        )}
      </Paper>

      <Dialog open={Boolean(confirmAction)} onClose={() => setConfirmAction(null)} maxWidth="xs" fullWidth>
        <DialogTitle>
          {confirmAction?.kind === 'DELETE' ? 'Delete Draft Task' : confirmAction?.label}
        </DialogTitle>
        <DialogContent>
          <Typography variant="body2">
            {confirmAction?.kind === 'DELETE'
              ? 'Are you sure you want to permanently delete this draft task?'
              : confirmAction?.message}
          </Typography>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setConfirmAction(null)}>Cancel</Button>
          <Button
            variant="contained"
            color={confirmAction?.kind === 'DELETE' ? 'error' : 'primary'}
            disabled={saving}
            onClick={() => {
              const action = confirmAction;
              setConfirmAction(null);
              if (!action) return;
              if (action.kind === 'DELETE') {
                void handleDelete();
              } else {
                void handleSave(action.target);
              }
            }}
          >
            Confirm
          </Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
