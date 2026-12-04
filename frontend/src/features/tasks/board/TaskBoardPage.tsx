import { useCallback, useEffect, useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Alert,
  Box,
  Button,
  Chip,
  CircularProgress,
  Link,
  Paper,
  Stack,
  Typography,
} from '@mui/material';
import {
  DndContext,
  KeyboardSensor,
  MouseSensor,
  TouchSensor,
  useDraggable,
  useDroppable,
  useSensor,
  useSensors,
  type DragEndEvent,
} from '@dnd-kit/core';
import {
  getTaskBoard,
  linkIssueToTask,
  listTaskIssues,
  updateTask,
  type TaskBoardColumn,
  type TaskItem,
  type TaskListParams,
  type TaskStatus,
} from '../../../api/tasksApi';
import { listIssues } from '../../../api/issuesApi';
import { fetchAllPages } from '../../../api/pagination';
import { extractErrorMessage } from '../../../api/client';
import { LinkRecordDialog, type LinkCandidate, type LinkSubmission } from '../../../components/LinkRecordDialog';
import { formatTaskPriority, formatTaskStatus, taskPriorityColor } from '../TaskLogPage';

export const BOARD_PAGE_SIZE = 50;

export type DropAction =
  | { kind: 'none' }
  | { kind: 'move' }
  | { kind: 'link' }
  | { kind: 'invalid'; message: string };

/** What dropping a card into a column means, following the task state machine (Section 11.20.7). */
export function dropAction(from: TaskStatus, to: TaskStatus): DropAction {
  if (from === to) return { kind: 'none' };
  if (to === 'BLOCKED' && (from === 'TODO' || from === 'IN_PROGRESS')) return { kind: 'link' };
  const allowed =
    (from === 'DRAFT' && to === 'TODO') ||
    (from === 'TODO' && to === 'IN_PROGRESS') ||
    (from === 'IN_PROGRESS' && to === 'COMPLETED');
  if (allowed) return { kind: 'move' };
  if (from === 'BLOCKED') {
    return { kind: 'invalid', message: 'A Blocked task moves on by itself once its linked issues are resolved or unlinked.' };
  }
  if (from === 'COMPLETED') return { kind: 'invalid', message: 'Completed tasks cannot be moved.' };
  return {
    kind: 'invalid',
    message: `A ${formatTaskStatus(from)} task cannot move to ${formatTaskStatus(to)}.`,
  };
}

interface TaskBoardPageProps {
  filters: Omit<TaskListParams, 'page' | 'size'>;
  canDrag: boolean;
  showAssignee: boolean;
}

/** Task Board (US-64): Task Log filters grouped by status; Recruits drag, Managers and Admins read only. */
export function TaskBoardPage({ filters, canDrag, showAssignee }: TaskBoardPageProps) {
  const [columns, setColumns] = useState<TaskBoardColumn[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [linkTask, setLinkTask] = useState<TaskItem | null>(null);
  const [candidates, setCandidates] = useState<LinkCandidate[]>([]);

  const sensors = useSensors(
    useSensor(MouseSensor, { activationConstraint: { distance: 5 } }),
    useSensor(TouchSensor, { activationConstraint: { delay: 200, tolerance: 5 } }),
    useSensor(KeyboardSensor),
  );

  const filterKey = JSON.stringify(filters);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      setColumns(await getTaskBoard({ ...filters, limit: BOARD_PAGE_SIZE }));
      setError(null);
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to load the task board.'));
    } finally {
      setLoading(false);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [filterKey]);

  useEffect(() => {
    void load();
  }, [load]);

  const loadMore = async (column: TaskBoardColumn) => {
    try {
      const [next] = await getTaskBoard({
        ...filters,
        status: [column.status],
        limit: BOARD_PAGE_SIZE,
        page: Math.floor(column.tasks.length / BOARD_PAGE_SIZE),
      });
      if (next) {
        setColumns((current) =>
          current.map((c) => {
            if (c.status !== column.status) return c;
            const seen = new Set(c.tasks.map((t) => t.id));
            return { ...c, total: next.total, tasks: [...c.tasks, ...next.tasks.filter((t) => !seen.has(t.id))] };
          }),
        );
      }
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to load more tasks.'));
    }
  };

  const moveCard = (task: TaskItem, to: TaskStatus) => {
    setColumns((current) =>
      current.map((c) => {
        if (c.status === task.status) {
          return { ...c, total: c.total - 1, tasks: c.tasks.filter((t) => t.id !== task.id) };
        }
        if (c.status === to) {
          return { ...c, total: c.total + 1, tasks: [{ ...task, status: to }, ...c.tasks] };
        }
        return c;
      }),
    );
  };

  const openLinkDialog = async (task: TaskItem) => {
    try {
      const [issues, linked] = await Promise.all([
        fetchAllPages((page, size) => listIssues({ status: ['OPEN', 'IN_PROGRESS'], page, size })),
        listTaskIssues(task.id),
      ]);
      const linkedIds = new Set(linked.map((l) => l.id));
      setCandidates(
        issues.filter((i) => !linkedIds.has(i.id)).map((i) => ({ id: i.id, title: i.title, status: i.status })),
      );
    } catch {
      setCandidates([]);
    }
    setLinkTask(task);
  };

  const handleDragEnd = async ({ active, over }: DragEndEvent) => {
    if (!over) return;
    const task = active.data.current?.task as TaskItem | undefined;
    const to = over.id as TaskStatus;
    if (!task) return;
    const action = dropAction(task.status, to);
    setNotice(null);
    setError(null);
    if (action.kind === 'invalid') {
      setNotice(action.message);
      return;
    }
    if (action.kind === 'link') {
      await openLinkDialog(task);
      return;
    }
    if (action.kind !== 'move') return;
    moveCard(task, to);
    try {
      const updated = await updateTask(task.id, { status: to, version: task.version });
      if (updated.status !== to) {
        setNotice(`"${task.title}" moved to ${formatTaskStatus(updated.status)}: it has an open linked issue.`);
      }
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to move the task.'));
    }
    await load();
  };

  const handleLink = async (submission: LinkSubmission) => {
    if (!linkTask) return;
    const updated = await linkIssueToTask(linkTask.id, {
      ...(submission.kind === 'existing' ? { issueId: submission.id } : {}),
      ...(submission.kind === 'newIssue' ? { newIssue: submission.issue } : {}),
      version: linkTask.version,
    });
    setLinkTask(null);
    setNotice(updated.status === 'BLOCKED' ? `"${updated.title}" is now Blocked.` : 'Issue linked.');
    await load();
  };

  const board = (
    <Box sx={{ display: 'flex', gap: 2, overflowX: 'auto', pb: 1, alignItems: 'flex-start' }}>
      {columns.map((column) => (
        <BoardColumn
          key={column.status}
          column={column}
          canDrag={canDrag}
          showAssignee={showAssignee}
          onLoadMore={() => void loadMore(column)}
        />
      ))}
    </Box>
  );

  return (
    <Box>
      {error && (
        <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>
          {error}
        </Alert>
      )}
      {notice && (
        <Alert severity="info" sx={{ mb: 2 }} onClose={() => setNotice(null)}>
          {notice}
        </Alert>
      )}
      {loading && columns.length === 0 ? (
        <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
          <CircularProgress aria-label="Loading board" />
        </Box>
      ) : canDrag ? (
        <DndContext sensors={sensors} onDragEnd={(event) => void handleDragEnd(event)}>
          {board}
        </DndContext>
      ) : (
        board
      )}
      <LinkRecordDialog
        open={Boolean(linkTask)}
        target="issue"
        candidates={candidates}
        intro={linkTask ? `Link an open issue to block "${linkTask.title}".` : undefined}
        onClose={() => setLinkTask(null)}
        onSubmit={handleLink}
      />
    </Box>
  );
}

interface BoardColumnProps {
  column: TaskBoardColumn;
  canDrag: boolean;
  showAssignee: boolean;
  onLoadMore: () => void;
}

function BoardColumn({ column, canDrag, showAssignee, onLoadMore }: BoardColumnProps) {
  const label = column.status === 'DRAFT' ? 'Drafts' : formatTaskStatus(column.status);
  const content = (
    <>
      <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 1.5 }}>
        <Typography variant="subtitle2" fontWeight={700}>
          {label}
        </Typography>
        <Chip size="small" label={column.total} />
      </Stack>
      <Stack spacing={1}>
        {column.tasks.length === 0 && (
          <Typography variant="body2" color="text.secondary" sx={{ py: 2, textAlign: 'center' }}>
            No tasks
          </Typography>
        )}
        {column.tasks.map((task) => (
          <BoardCard key={task.id} task={task} canDrag={canDrag} showAssignee={showAssignee} />
        ))}
        {column.tasks.length < column.total && (
          <Button size="small" onClick={onLoadMore}>
            Load more ({column.total - column.tasks.length})
          </Button>
        )}
      </Stack>
    </>
  );
  return canDrag ? (
    <DroppableColumn status={column.status} label={label}>
      {content}
    </DroppableColumn>
  ) : (
    <Paper component="section" aria-label={label} sx={columnSx}>
      {content}
    </Paper>
  );
}

const columnSx = { p: 1.5, minWidth: 260, width: 260, flexShrink: 0, bgcolor: 'grey.50' } as const;

function DroppableColumn({ status, label, children }: { status: TaskStatus; label: string; children: React.ReactNode }) {
  const { setNodeRef, isOver } = useDroppable({ id: status });
  return (
    <Paper
      ref={setNodeRef}
      component="section"
      aria-label={label}
      sx={{ ...columnSx, outline: isOver ? 2 : 0, outlineColor: 'primary.main', outlineStyle: 'solid' }}
    >
      {children}
    </Paper>
  );
}

function BoardCard({ task, canDrag, showAssignee }: { task: TaskItem; canDrag: boolean; showAssignee: boolean }) {
  const body = (
    <>
      <Link component={RouterLink} to={`/tasks/${task.id}`} underline="hover" fontWeight={600} variant="body2">
        {task.title}
      </Link>
      {showAssignee && (
        <Typography variant="caption" color="text.secondary" display="block">
          {task.assigneeName}
        </Typography>
      )}
      <Stack direction="row" spacing={0.5} useFlexGap flexWrap="wrap" alignItems="center" sx={{ mt: 1 }}>
        <Chip size="small" label={formatTaskPriority(task.priority)} color={taskPriorityColor(task.priority)} />
        {task.overdue && <Chip size="small" label="Overdue" color="error" variant="outlined" />}
        {task.dueDate && (
          <Typography variant="caption" color={task.overdue ? 'error.main' : 'text.secondary'}>
            Due {task.dueDate}
          </Typography>
        )}
      </Stack>
      {task.tags && task.tags.length > 0 && (
        <Stack direction="row" spacing={0.5} useFlexGap flexWrap="wrap" sx={{ mt: 0.75 }}>
          {task.tags.map((t) => (
            <Chip key={t} size="small" label={t} variant="outlined" />
          ))}
        </Stack>
      )}
    </>
  );
  if (!canDrag) {
    return (
      <Paper variant="outlined" sx={{ p: 1.25 }}>
        {body}
      </Paper>
    );
  }
  return <DraggableCard task={task}>{body}</DraggableCard>;
}

function DraggableCard({ task, children }: { task: TaskItem; children: React.ReactNode }) {
  const { attributes, listeners, setNodeRef, transform, isDragging } = useDraggable({
    id: task.id,
    data: { task },
  });
  return (
    <Paper
      ref={setNodeRef}
      variant="outlined"
      {...attributes}
      {...listeners}
      aria-roledescription="Draggable task"
      aria-label={`${task.title}, ${formatTaskStatus(task.status)}`}
      sx={{
        p: 1.25,
        cursor: 'grab',
        touchAction: 'none',
        opacity: isDragging ? 0.6 : 1,
        position: 'relative',
        zIndex: isDragging ? 1 : 'auto',
        transform: transform ? `translate3d(${transform.x}px, ${transform.y}px, 0)` : undefined,
      }}
    >
      {children}
    </Paper>
  );
}
