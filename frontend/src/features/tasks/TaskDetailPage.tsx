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
import { listIssues } from '../../api/issuesApi';
import { fetchAllPages } from '../../api/pagination';
import { LinkedRecordsList } from '../../components/LinkedRecordsList';
import { DetailTabs } from '../../components/DetailTabs';
import { CommentsPanel } from '../../components/CommentsPanel';
import { HistoryPanel } from '../../components/HistoryPanel';
import { TagEditor } from '../../components/TagEditor';
import { TimeEntriesPanel } from '../../components/TimeEntriesPanel';
import { formatMinutes } from '../../api/timeEntriesApi';
import { LinkRecordDialog, type LinkCandidate, type LinkSubmission } from '../../components/LinkRecordDialog';
import {
  deleteTask,
  getTask,
  linkIssueToTask,
  listTaskIssues,
  unlinkIssueFromTask,
  updateTask,
  type LinkedRecord,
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
    case 'BLOCKED':
    case 'COMPLETED':
      return null;
  }
}

export function TaskDetailPage() {
  const { id } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const { user } = useAuth();

  const [task, setTask] = useState<TaskItem | null>(null);
  const [commentCount, setCommentCount] = useState(0);
  const [sawComment, setSawComment] = useState(false);
  useEffect(() => setSawComment(false), [id]);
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
  const [dueDate, setDueDate] = useState('');
  const [estimate, setEstimate] = useState('');
  const [tags, setTags] = useState<string[]>([]);
  const [tagsError, setTagsError] = useState<string | null>(null);
  const [spentMinutes, setSpentMinutes] = useState(0);

  const [linkedIssues, setLinkedIssues] = useState<LinkedRecord[]>([]);
  const [linkOpen, setLinkOpen] = useState(false);
  const [linkIntro, setLinkIntro] = useState<string | undefined>(undefined);
  const [issueCandidates, setIssueCandidates] = useState<LinkCandidate[]>([]);
  const [unlinkTarget, setUnlinkTarget] = useState<LinkedRecord | null>(null);

  const applyTask = (data: TaskItem) => {
    setTask(data);
    setEntryDate(data.entryDate);
    setTitle(data.title);
    setDescription(data.description);
    setCategoryId(data.categoryId);
    setPriority(data.priority);
    setDueDate(data.dueDate ?? '');
    setEstimate(data.estimateHours == null ? '' : String(data.estimateHours));
    setTags(data.tags ?? []);
    setTagsError(null);
    setSpentMinutes(data.timeSpentMinutes ?? 0);
  };

  const loadTask = useCallback(async () => {
    if (!id) return;
    setLoading(true);
    setError(null);
    setSuccess(null);
    setConflict(false);
    setConfirmAction(null);
    try {
      const data = await getTask(id);
      applyTask(data);
      setLinkedIssues(await listTaskIssues(id).catch(() => []));
      if (user?.role === 'MANAGER') {
        // Managers edit with the assignee's department categories (US-58).
        listTaskCategories(false, data.departmentId)
          .then(setCategories)
          .catch(() => {});
      }
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to load task details.'));
    } finally {
      setLoading(false);
    }
  }, [id, user?.role]);

  useEffect(() => {
    void loadTask();
    if (user?.role === 'RECRUIT') {
      listTaskCategories()
        .then(setCategories)
        .catch(() => {});
    }
    listTaskCategories(true)
      .then(setAllCategories)
      .catch(() => {});
  }, [loadTask, user?.role]);

  const currentCategoryActive = task ? allCategories.find((c) => c.id === task.categoryId)?.active : undefined;

  const canAdvance = Boolean(
    task && user?.role === 'RECRUIT' && task.assigneeId === user.id && task.status !== 'COMPLETED',
  );
  const managerAssigned = Boolean(task && task.creatorId !== task.assigneeId);
  const canEdit = Boolean(
    task &&
      task.status !== 'COMPLETED' &&
      (managerAssigned
        ? user?.role === 'MANAGER' && task.managerId === user.id
        : canAdvance && task.creatorId === user?.id),
  );
  const canDelete = Boolean(
    task &&
      canEdit &&
      (managerAssigned
        ? task.status === 'TODO' &&
          linkedIssues.length === 0 &&
          commentCount === 0 &&
          !sawComment &&
          !task.everCommented &&
          spentMinutes === 0
        : task.status === 'DRAFT'),
  );
  const canLink = canAdvance;

  const openLinkDialog = async (intro?: string) => {
    if (!task) return;
    setLinkIntro(intro);
    try {
      const issues = await fetchAllPages((page, size) =>
        listIssues({ status: ['OPEN', 'IN_PROGRESS'], page, size }),
      );
      const linkedIds = new Set(linkedIssues.map((l) => l.id));
      setIssueCandidates(
        issues.filter((i) => !linkedIds.has(i.id)).map((i) => ({ id: i.id, title: i.title, status: i.status })),
      );
    } catch {
      setIssueCandidates([]);
    }
    setLinkOpen(true);
  };

  const handleLink = async (submission: LinkSubmission) => {
    if (!task) return;
    const updated = await linkIssueToTask(task.id, {
      ...(submission.kind === 'existing' ? { issueId: submission.id } : {}),
      ...(submission.kind === 'newIssue' ? { newIssue: submission.issue } : {}),
      version: task.version,
    });
    // Linking only changes status/version, so unsaved detail edits stay in the form.
    setTask(updated);
    setLinkedIssues(await listTaskIssues(task.id));
    setLinkOpen(false);
    setError(null);
    setSuccess(updated.status === 'BLOCKED' ? 'Issue linked. The task is now Blocked.' : 'Issue linked.');
  };

  const handleUnlink = async (record: LinkedRecord) => {
    if (!task) return;
    setSaving(true);
    setError(null);
    setSuccess(null);
    try {
      const updated = await unlinkIssueFromTask(task.id, record.id, task.version);
      setTask(updated);
      setLinkedIssues(await listTaskIssues(task.id));
      setSuccess(
        task.status === 'BLOCKED' && updated.status !== 'BLOCKED'
          ? `Issue unlinked. The task moved to ${formatTaskStatus(updated.status)}.`
          : 'Issue unlinked.',
      );
    } catch (err) {
      if (axios.isAxiosError<ApiErrorEnvelope>(err) && err.response?.data?.error?.code === 'OPTIMISTIC_LOCK_CONFLICT') {
        setConflict(true);
      }
      setError(extractErrorMessage(err, 'Failed to unlink issue.'));
    } finally {
      setSaving(false);
    }
  };

  const handleSave = async (nextStatus?: TaskStatus) => {
    if (!task) return;
    if (canEdit) {
      if (!title.trim()) {
        setError('Task title cannot be blank.');
        return;
      }
      if (!description.trim()) {
        setError('Task description cannot be blank.');
        return;
      }
    }
    const estimateHours = estimate.trim() === '' ? null : Number(estimate);
    if (canEdit && estimateHours !== null && !(estimateHours >= 0.25 && estimateHours <= 9999.99)) {
      setError('Estimate must be between 0.25 and 9999.99 hours.');
      return;
    }
    if (canEdit && tagsError) {
      setError(tagsError);
      return;
    }
    setSaving(true);
    setError(null);
    setSuccess(null);
    setConflict(false);
    try {
      const updated = await updateTask(task.id, {
        ...(canEdit
          ? {
              entryDate,
              title: title.trim(),
              description: description.trim(),
              categoryId,
              priority,
              ...(dueDate ? { dueDate } : { clearDueDate: true }),
              ...(estimateHours !== null ? { estimateHours } : { clearEstimate: true }),
              tags,
            }
          : {}),
        status: nextStatus,
        version: task.version,
      });
      applyTask(updated);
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
      setError(extractErrorMessage(err, 'Failed to delete task.'));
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
              {task.checklist && (
                <Chip
                  size="small"
                  color="info"
                  variant="outlined"
                  label={`From checklist: ${task.checklist.name}`}
                  clickable
                  onClick={() => navigate(`/tasks?checklist_id=${task.checklist!.id}`)}
                />
              )}
            </Stack>
          </Box>

          {(canAdvance || canDelete) && (
            <Stack direction="row" spacing={1}>
              {canDelete && (
                <Button
                  color="error"
                  variant="outlined"
                  onClick={() => setConfirmAction({ kind: 'DELETE' })}
                  disabled={saving}
                >
                  {task.status === 'DRAFT' ? 'Delete Draft' : 'Delete Task'}
                </Button>
              )}
              {canAdvance && (task.status === 'TODO' || task.status === 'IN_PROGRESS') && (
                <Button
                  variant="outlined"
                  color="error"
                  onClick={() =>
                    void openLinkDialog('A task is blocked by an open issue. Link an existing issue or report a new one.')
                  }
                  disabled={saving}
                >
                  Mark Blocked
                </Button>
              )}
              {canAdvance && transition && (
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
        {task.status === 'BLOCKED' && (
          <Alert severity="warning" sx={{ mb: 2 }}>
            This task is blocked by an open linked issue. It moves back to In Progress automatically once every
            linked issue is resolved or unlinked.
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
          <Grid size={{ xs: 12, sm: 6, md: 3 }}>
            <Stack spacing={0.5}>
              <Typography variant="caption" color="text.secondary">
                Due
              </Typography>
              <Typography
                variant="body2"
                fontWeight={600}
                color={task.overdue ? 'error' : undefined}
                data-testid="task-due"
              >
                {task.dueDate ? `${task.dueDate}${task.overdue ? ' (Overdue)' : ''}` : '—'}
              </Typography>
            </Stack>
          </Grid>
          <Grid size={{ xs: 12, sm: 6, md: 3 }}>
            <Stack spacing={0.5}>
              <Typography variant="caption" color="text.secondary">
                Estimate / spent
              </Typography>
              <Typography variant="body2" fontWeight={600}>
                {task.estimateHours == null ? '—' : `${task.estimateHours} h`} / {formatMinutes(spentMinutes)}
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
            <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
              <TextField
                label="Due Date"
                type="date"
                value={dueDate}
                onChange={(e) => setDueDate(e.target.value)}
                slotProps={{ inputLabel: { shrink: true } }}
                helperText="Optional"
                fullWidth
              />
              <TextField
                label="Estimate (hours)"
                value={estimate}
                onChange={(e) => setEstimate(e.target.value)}
                slotProps={{ htmlInput: { inputMode: 'decimal' } }}
                helperText="Optional"
                fullWidth
              />
            </Stack>
            <TagEditor value={tags} onChange={setTags} onErrorChange={setTagsError} />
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
            {task.tags && task.tags.length > 0 && (
              <Stack spacing={0.5}>
                <Typography variant="caption" color="text.secondary">
                  Tags
                </Typography>
                <Stack direction="row" spacing={0.5} flexWrap="wrap" useFlexGap>
                  {task.tags.map((t) => (
                    <Chip key={t} label={t} size="small" variant="outlined" />
                  ))}
                </Stack>
              </Stack>
            )}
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

      <DetailTabs
        ariaLabel="Task sections"
        tabs={[
          {
            value: 'links',
            label: `Linked issues (${linkedIssues.length})`,
            content: (
              <LinkedRecordsList
                embedded
                title="Linked issues"
                records={linkedIssues}
                basePath="/issues"
                emptyText="No issues are linked to this task."
                busy={saving}
                actions={
                  canLink && task.status !== 'COMPLETED' ? (
                    <Button size="small" variant="outlined" onClick={() => void openLinkDialog()}>
                      Link issue
                    </Button>
                  ) : undefined
                }
                canUnlink={(record) => canLink && task.status !== 'COMPLETED' && record.status !== 'RESOLVED'}
                onUnlink={(record) => setUnlinkTarget(record)}
              />
            ),
          },
          ...(task.status !== 'DRAFT'
            ? [
                {
                  value: 'comments',
                  label: `Comments (${commentCount})`,
                  content: (
                    <CommentsPanel
                      parent="tasks"
                      parentId={task.id}
                      refreshKey={task.version}
                      canComment={user?.role !== 'ADMIN' && task.status !== 'COMPLETED'}
                      closedText={task.status === 'COMPLETED' ? 'Completed tasks accept no new comments.' : undefined}
                      onCountChange={(count) => {
                        setCommentCount(count);
                        if (count > 0) setSawComment(true);
                      }}
                    />
                  ),
                },
              ]
            : []),
          {
            value: 'time',
            label: `Time (${formatMinutes(spentMinutes)})`,
            content: (
              <TimeEntriesPanel
                taskId={task.id}
                canLog={canAdvance}
                refreshKey={task.version}
                onTotalChange={setSpentMinutes}
              />
            ),
          },
          {
            value: 'history',
            label: 'History',
            content: (active: boolean) => (
              <HistoryPanel parent="tasks" parentId={task.id} refreshKey={task.version} active={active} />
            ),
          },
        ]}
      />

      <LinkRecordDialog
        open={linkOpen}
        target="issue"
        candidates={issueCandidates}
        intro={linkIntro}
        onClose={() => setLinkOpen(false)}
        onSubmit={handleLink}
      />

      <Dialog open={Boolean(unlinkTarget)} onClose={() => setUnlinkTarget(null)} maxWidth="xs" fullWidth>
        <DialogTitle>Unlink Issue</DialogTitle>
        <DialogContent>
          <Typography variant="body2">
            Remove the link to &ldquo;{unlinkTarget?.title}&rdquo;? If no other open issue is linked, a Blocked task
            moves back to In Progress.
          </Typography>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setUnlinkTarget(null)}>Cancel</Button>
          <Button
            variant="contained"
            color="error"
            onClick={() => {
              const record = unlinkTarget;
              setUnlinkTarget(null);
              if (record) void handleUnlink(record);
            }}
          >
            Unlink
          </Button>
        </DialogActions>
      </Dialog>

      <Dialog open={Boolean(confirmAction)} onClose={() => setConfirmAction(null)} maxWidth="xs" fullWidth>
        <DialogTitle>
          {confirmAction?.kind === 'DELETE' ? 'Delete Task' : confirmAction?.label}
        </DialogTitle>
        <DialogContent>
          <Typography variant="body2">
            {confirmAction?.kind === 'DELETE'
              ? 'Are you sure you want to permanently delete this task?'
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
