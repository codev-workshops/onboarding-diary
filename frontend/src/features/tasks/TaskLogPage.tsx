import { useCallback, useEffect, useState } from 'react';
import { Link as RouterLink, useLocation, useNavigate } from 'react-router-dom';
import {
  Alert,
  Box,
  Button,
  Chip,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  FormControl,
  InputLabel,
  Link,
  MenuItem,
  Paper,
  Select,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  TextField,
  ToggleButton,
  ToggleButtonGroup,
  Tooltip,
  Typography,
} from '@mui/material';
import DownloadIcon from '@mui/icons-material/Download';
import AddIcon from '@mui/icons-material/Add';
import ViewListIcon from '@mui/icons-material/ViewList';
import ViewKanbanIcon from '@mui/icons-material/ViewKanban';
import { useAuth } from '../../auth/AuthContext';
import {
  listDepartments,
  listRecruits,
  listTaskCategories,
  type RecruitOption,
  type ReferenceItem,
} from '../../api/adminApi';
import { ReferenceOption } from '../../components/ReferenceOption';
import {
  createTask,
  downloadTasksCsv,
  listTaskChecklists,
  listTasks,
  type TaskItem,
  type TaskPriority,
  type TaskStatus,
} from '../../api/tasksApi';
import type { ChecklistRef } from '../../api/checklistsApi';
import { extractErrorMessage } from '../../api/client';
import { MultiToggleFilter } from '../../components/MultiToggleFilter';
import { formatMinutes } from '../../api/timeEntriesApi';
import { TablePaginationBar } from '../../components/TablePaginationBar';
import { RecruitAutocomplete } from '../../components/RecruitAutocomplete';
import { TagEditor } from '../../components/TagEditor';
import { TagFilter } from '../../components/TagFilter';
import type { TagMatchMode } from '../../api/tagsApi';
import { TaskBoardPage } from './board/TaskBoardPage';

const ALL_STATUS_OPTIONS: { value: TaskStatus; label: string }[] = [
  { value: 'DRAFT', label: 'Draft' },
  { value: 'TODO', label: 'To Do' },
  { value: 'IN_PROGRESS', label: 'In Progress' },
  { value: 'BLOCKED', label: 'Blocked' },
  { value: 'COMPLETED', label: 'Completed' },
];

const PRIORITY_OPTIONS: { value: TaskPriority; label: string }[] = [
  { value: 'HIGH', label: 'High' },
  { value: 'MEDIUM', label: 'Medium' },
  { value: 'LOW', label: 'Low' },
];

const DUE_OPTIONS: { value: 'OVERDUE'; label: string }[] = [{ value: 'OVERDUE', label: 'Overdue' }];

export function formatTaskStatus(status: TaskStatus): string {
  switch (status) {
    case 'DRAFT':
      return 'Draft';
    case 'TODO':
      return 'To Do';
    case 'IN_PROGRESS':
      return 'In Progress';
    case 'BLOCKED':
      return 'Blocked';
    case 'COMPLETED':
      return 'Completed';
  }
}

export function taskStatusColor(status: TaskStatus): 'default' | 'info' | 'warning' | 'success' | 'error' {
  switch (status) {
    case 'DRAFT':
      return 'default';
    case 'TODO':
      return 'info';
    case 'IN_PROGRESS':
      return 'warning';
    case 'BLOCKED':
      return 'error';
    case 'COMPLETED':
      return 'success';
  }
}

export function formatTaskPriority(priority: TaskPriority): string {
  switch (priority) {
    case 'HIGH':
      return 'High';
    case 'MEDIUM':
      return 'Medium';
    case 'LOW':
      return 'Low';
  }
}

export function taskPriorityColor(priority: TaskPriority): 'error' | 'warning' | 'default' {
  switch (priority) {
    case 'HIGH':
      return 'error';
    case 'MEDIUM':
      return 'warning';
    case 'LOW':
      return 'default';
  }
}

function getLocalDateString(): string {
  const now = new Date();
  const year = now.getFullYear();
  const month = String(now.getMonth() + 1).padStart(2, '0');
  const day = String(now.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

export function TaskLogPage() {
  const { user } = useAuth();
  const isRecruit = user?.role === 'RECRUIT';
  const isManager = user?.role === 'MANAGER';
  const isAdmin = user?.role === 'ADMIN';
  const showRecruitColumn = !isRecruit;
  const location = useLocation();
  const navigate = useNavigate();
  const isBoard = location.pathname.replace(/\/+$/, '').endsWith('/tasks/board');
  const [boardRefresh, setBoardRefresh] = useState(0);

  const statusOptions = isRecruit
    ? ALL_STATUS_OPTIONS
    : ALL_STATUS_OPTIONS.filter((o) => o.value !== 'DRAFT');

  const [categories, setCategories] = useState<ReferenceItem[]>([]);
  const [filterCategories, setFilterCategories] = useState<ReferenceItem[]>([]);
  const [tasks, setTasks] = useState<TaskItem[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [loading, setLoading] = useState(false);
  const [pageError, setPageError] = useState<string | null>(null);
  const [exporting, setExporting] = useState(false);

  // Filters
  const [query, setQuery] = useState('');
  const [statuses, setStatuses] = useState<TaskStatus[]>([]);
  const [priorities, setPriorities] = useState<TaskPriority[]>([]);
  const [categoryId, setCategoryId] = useState('');
  const [checklistId, setChecklistId] = useState(
    () => new URLSearchParams(location.search).get('checklist_id') ?? '',
  );
  const [checklistOptions, setChecklistOptions] = useState<ChecklistRef[]>([]);
  const [fromDate, setFromDate] = useState('');
  const [toDate, setToDate] = useState('');
  const [urlAssigneeId, setUrlAssigneeId] = useState(
    () => new URLSearchParams(location.search).get('assignee_id') ?? '',
  );
  const [selectedRecruit, setSelectedRecruit] = useState<RecruitOption | null>(null);
  const [departmentId, setDepartmentId] = useState('');
  const [departments, setDepartments] = useState<ReferenceItem[]>([]);
  const [due, setDue] = useState<'OVERDUE'[]>([]);
  const [filterTags, setFilterTags] = useState<string[]>([]);
  const [tagMatch, setTagMatch] = useState<TagMatchMode>('ANY');

  // Create modal
  const [createOpen, setCreateOpen] = useState(false);
  const [newDate, setNewDate] = useState(getLocalDateString);
  const [newTitle, setNewTitle] = useState('');
  const [newDescription, setNewDescription] = useState('');
  const [newCategoryId, setNewCategoryId] = useState('');
  const [newPriority, setNewPriority] = useState<TaskPriority>('MEDIUM');
  const [newDueDate, setNewDueDate] = useState('');
  const [newEstimate, setNewEstimate] = useState('');
  const [newTags, setNewTags] = useState<string[]>([]);
  const [newTagsError, setNewTagsError] = useState<string | null>(null);
  const [newAssignee, setNewAssignee] = useState<RecruitOption | null>(null);
  const [assigneeCategories, setAssigneeCategories] = useState<ReferenceItem[]>([]);
  const [createError, setCreateError] = useState<string | null>(null);
  const [creating, setCreating] = useState(false);

  useEffect(() => {
    listTaskCategories()
      .then((cats) => {
        setCategories(cats);
        if (cats.length > 0 && !newCategoryId) {
          setNewCategoryId(cats[0].id);
        }
      })
      .catch(() => {
        // Surfaced if needed
      });
    listTaskCategories(true)
      .then(setFilterCategories)
      .catch(() => setFilterCategories([]));
    listTaskChecklists()
      .then(setChecklistOptions)
      .catch(() => setChecklistOptions([]));
  }, []);

  useEffect(() => {
    if (isAdmin) listDepartments(true).then(setDepartments).catch(() => setDepartments([]));
  }, [isAdmin]);

  useEffect(() => {
    if (!showRecruitColumn || !urlAssigneeId) return;
    listRecruits()
      .then((opts) => {
        const match = opts.find((o) => o.id === urlAssigneeId);
        if (match) setSelectedRecruit(match);
      })
      .catch(() => {
        // Keep urlAssigneeId fallback
      });
  }, [showRecruitColumn, urlAssigneeId]);

  const effectiveAssigneeId =
    selectedRecruit?.id ?? (showRecruitColumn && urlAssigneeId ? urlAssigneeId : undefined);

  const loadTasks = useCallback(async () => {
    setLoading(true);
    setPageError(null);
    try {
      const res = await listTasks({
        q: query,
        status: statuses,
        priority: priorities,
        category_id: categoryId || undefined,
        checklist_id: checklistId || undefined,
        from: fromDate || undefined,
        to: toDate || undefined,
        assignee_id: effectiveAssigneeId,
        department_id: departmentId || undefined,
        overdue: due.length > 0 || undefined,
        tags: filterTags.length > 0 ? filterTags : undefined,
        tag_match: filterTags.length > 1 ? tagMatch : undefined,
        page,
        size,
      });
      setTasks(res.content);
      setTotalElements(res.totalElements);
      setTotalPages(res.totalPages);
    } catch (err) {
      setPageError(extractErrorMessage(err, 'Failed to load onboarding tasks.'));
    } finally {
      setLoading(false);
    }
  }, [query, statuses, priorities, categoryId, checklistId, fromDate, toDate, effectiveAssigneeId, departmentId, due, filterTags, tagMatch, page, size]);

  useEffect(() => {
    if (!isBoard) void loadTasks();
  }, [loadTasks, isBoard]);

  const filters = {
    q: query,
    status: statuses,
    priority: priorities,
    category_id: categoryId || undefined,
    checklist_id: checklistId || undefined,
    from: fromDate || undefined,
    to: toDate || undefined,
    assignee_id: effectiveAssigneeId,
    department_id: departmentId || undefined,
    overdue: due.length > 0 || undefined,
    tags: filterTags.length > 0 ? filterTags : undefined,
    tag_match: filterTags.length > 1 ? tagMatch : undefined,
  };

  const handleExportCsv = async () => {
    setExporting(true);
    setPageError(null);
    try {
      await downloadTasksCsv({
        q: query,
        status: statuses,
        priority: priorities,
        category_id: categoryId || undefined,
        checklist_id: checklistId || undefined,
        from: fromDate || undefined,
        to: toDate || undefined,
        assignee_id: effectiveAssigneeId,
        department_id: departmentId || undefined,
        overdue: due.length > 0 || undefined,
        tags: filterTags.length > 0 ? filterTags : undefined,
        tag_match: filterTags.length > 1 ? tagMatch : undefined,
      });
    } catch (err) {
      setPageError(extractErrorMessage(err, 'Failed to export tasks CSV.'));
    } finally {
      setExporting(false);
    }
  };

  const createCategories = isManager ? assigneeCategories : categories;

  const changeAssignee = (assignee: RecruitOption | null) => {
    setNewAssignee(assignee);
    setNewCategoryId('');
    setAssigneeCategories([]);
    if (!assignee) return;
    listTaskCategories(false, assignee.departmentId)
      .then((cats) => {
        setAssigneeCategories(cats);
        setNewCategoryId(cats[0]?.id ?? '');
      })
      .catch(() => setAssigneeCategories([]));
  };

  const openCreateModal = () => {
    setNewAssignee(null);
    setAssigneeCategories([]);
    setNewDate(getLocalDateString());
    setNewTitle('');
    setNewDescription('');
    setNewCategoryId(isManager ? '' : (categories[0]?.id ?? ''));
    setNewPriority('MEDIUM');
    setNewDueDate('');
    setNewEstimate('');
    setNewTags([]);
    setNewTagsError(null);
    setCreateError(null);
    setCreateOpen(true);
  };

  const handleCreate = async (initialStatus: 'DRAFT' | 'TODO') => {
    if (isManager && !newAssignee) {
      setCreateError('Please choose the recruit this task is assigned to.');
      return;
    }
    if (!newDate) {
      setCreateError('Entry date is required.');
      return;
    }
    if (!newTitle.trim()) {
      setCreateError('Task title is required.');
      return;
    }
    if (!newDescription.trim()) {
      setCreateError('Task description is required.');
      return;
    }
    if (!newCategoryId) {
      setCreateError('Please select a task category.');
      return;
    }
    const estimateHours = newEstimate.trim() === '' ? undefined : Number(newEstimate);
    if (estimateHours !== undefined && !(estimateHours >= 0.25 && estimateHours <= 9999.99)) {
      setCreateError('Estimate must be between 0.25 and 9999.99 hours.');
      return;
    }
    if (newTagsError) {
      setCreateError(newTagsError);
      return;
    }
    setCreating(true);
    setCreateError(null);
    try {
      await createTask({
        entryDate: newDate,
        title: newTitle.trim(),
        description: newDescription.trim(),
        categoryId: newCategoryId,
        priority: newPriority,
        initialStatus,
        ...(isManager && newAssignee ? { assigneeId: newAssignee.id } : {}),
        ...(newDueDate ? { dueDate: newDueDate } : {}),
        ...(estimateHours !== undefined ? { estimateHours } : {}),
        ...(newTags.length > 0 ? { tags: newTags } : {}),
      });
      setCreateOpen(false);
      setPage(0);
      if (isBoard) {
        setBoardRefresh((n) => n + 1);
      } else {
        await loadTasks();
      }
    } catch (err) {
      setCreateError(extractErrorMessage(err, 'Failed to create task.'));
    } finally {
      setCreating(false);
    }
  };

  return (
    <Box>
      <Stack
        direction={{ xs: 'column', sm: 'row' }}
        justifyContent="space-between"
        alignItems={{ xs: 'flex-start', sm: 'center' }}
        spacing={1.5}
        sx={{ mb: 2 }}
      >
        <Box>
          <Typography variant="h5" fontWeight={700}>
            {isBoard ? 'Task Board' : 'Task Log'}
          </Typography>
          <Typography variant="body2" color="text.secondary">
            {isRecruit
              ? 'Track your onboarding tasks from draft to completion.'
              : 'Review published onboarding tasks across your assigned recruits.'}
          </Typography>
        </Box>
        <Stack direction="row" spacing={1}>
          <ToggleButtonGroup
            size="small"
            exclusive
            value={isBoard ? 'board' : 'list'}
            onChange={(_, next: 'list' | 'board' | null) => {
              if (next) navigate(next === 'board' ? '/tasks/board' : '/tasks');
            }}
            aria-label="Task view"
          >
            <ToggleButton value="list" aria-label="List view">
              <ViewListIcon fontSize="small" />
            </ToggleButton>
            <ToggleButton value="board" aria-label="Board view">
              <ViewKanbanIcon fontSize="small" />
            </ToggleButton>
          </ToggleButtonGroup>
          <Button
            variant="outlined"
            startIcon={<DownloadIcon />}
            onClick={handleExportCsv}
            disabled={exporting}
          >
            {exporting ? 'Exporting...' : 'Export CSV'}
          </Button>
          {(isRecruit || isManager) && (
            <Button variant="contained" startIcon={<AddIcon />} onClick={openCreateModal}>
              New Task
            </Button>
          )}
        </Stack>
      </Stack>

      <Paper sx={{ p: 2, mb: 2 }}>
        <Stack direction="row" spacing={1} useFlexGap flexWrap="wrap" alignItems="center">
          <TextField
            size="small"
            label="Search"
            placeholder={showRecruitColumn ? 'Title, description, recruit...' : 'Title or description'}
            value={query}
            onChange={(e) => {
              setQuery(e.target.value);
              setPage(0);
            }}
            sx={{ width: 220 }}
          />
          {showRecruitColumn && (
            <RecruitAutocomplete
              value={selectedRecruit}
              departmentId={departmentId || undefined}
              onChange={(val) => {
                setSelectedRecruit(val);
                setUrlAssigneeId('');
                setPage(0);
              }}
            />
          )}
          {isAdmin && (
            <TextField
              select
              size="small"
              label="Department"
              value={departmentId}
              onChange={(e) => {
                setDepartmentId(e.target.value);
                setSelectedRecruit(null);
                setUrlAssigneeId('');
                setPage(0);
              }}
              sx={{ width: 190 }}
            >
              <MenuItem value="">All Departments</MenuItem>
              {departments.map((d) => (
                <MenuItem key={d.id} value={d.id}>
                  <ReferenceOption name={d.name} active={d.active} />
                </MenuItem>
              ))}
            </TextField>
          )}
          <FormControl size="small" sx={{ minWidth: 165 }}>
            <InputLabel id="task-category-filter-label">Category</InputLabel>
            <Select
              labelId="task-category-filter-label"
              label="Category"
              value={categoryId}
              onChange={(e) => {
                setCategoryId(e.target.value);
                setPage(0);
              }}
            >
              <MenuItem value="">All Categories</MenuItem>
              {filterCategories.map((c) => (
                <MenuItem key={c.id} value={c.id}>
                  <ReferenceOption name={c.name} active={c.active} />
                </MenuItem>
              ))}
            </Select>
          </FormControl>
          {checklistOptions.length > 0 && (
            <FormControl size="small" sx={{ minWidth: 180 }}>
              <InputLabel id="task-checklist-filter-label">Checklist</InputLabel>
              <Select
                labelId="task-checklist-filter-label"
                label="Checklist"
                value={checklistId}
                onChange={(e) => {
                  setChecklistId(e.target.value);
                  setPage(0);
                }}
              >
                <MenuItem value="">All Checklists</MenuItem>
                {checklistOptions.map((cl) => (
                  <MenuItem key={cl.id} value={cl.id}>
                    {cl.name}
                  </MenuItem>
                ))}
              </Select>
            </FormControl>
          )}
          <TextField
            size="small"
            type="date"
            label="From"
            value={fromDate}
            onChange={(e) => {
              setFromDate(e.target.value);
              setPage(0);
            }}
            slotProps={{ inputLabel: { shrink: true } }}
            sx={{ width: 150 }}
          />
          <TextField
            size="small"
            type="date"
            label="To"
            value={toDate}
            onChange={(e) => {
              setToDate(e.target.value);
              setPage(0);
            }}
            slotProps={{ inputLabel: { shrink: true } }}
            sx={{ width: 150 }}
          />
          <MultiToggleFilter
            label="Status"
            options={statusOptions}
            selected={statuses}
            onChange={(next) => {
              setStatuses(next);
              setPage(0);
            }}
          />
          <MultiToggleFilter
            label="Priority"
            options={PRIORITY_OPTIONS}
            selected={priorities}
            onChange={(next) => {
              setPriorities(next);
              setPage(0);
            }}
          />
          <MultiToggleFilter
            label="Due"
            options={DUE_OPTIONS}
            selected={due}
            onChange={(next) => {
              setDue(next);
              setPage(0);
            }}
          />
          <TagFilter
            tags={filterTags}
            matchMode={tagMatch}
            onTagsChange={(next) => {
              setFilterTags(next);
              setPage(0);
            }}
            onMatchModeChange={(next) => {
              setTagMatch(next);
              setPage(0);
            }}
          />
        </Stack>
      </Paper>

      {pageError && (
        <Alert severity="error" sx={{ mb: 2 }}>
          {pageError}
        </Alert>
      )}

      {isBoard ? (
        <TaskBoardPage
          key={boardRefresh}
          filters={filters}
          canDrag={isRecruit}
          showAssignee={showRecruitColumn}
        />
      ) : (
        <Paper>
          <TableContainer>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Date</TableCell>
                  {showRecruitColumn && <TableCell>Recruit</TableCell>}
                  <TableCell>Created by</TableCell>
                  <TableCell>Title</TableCell>
                  <TableCell>Category</TableCell>
                  <TableCell>Priority</TableCell>
                  <TableCell>Status</TableCell>
                  <TableCell>Due</TableCell>
                  <TableCell>Time</TableCell>
                  <TableCell>Description</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {loading && tasks.length === 0 ? (
                  <TableRow>
                    <TableCell colSpan={showRecruitColumn ? 10 : 9} align="center" sx={{ py: 4 }}>
                      Loading tasks...
                    </TableCell>
                  </TableRow>
                ) : tasks.length === 0 ? (
                  <TableRow>
                    <TableCell colSpan={showRecruitColumn ? 10 : 9} align="center" sx={{ py: 4 }}>
                      No tasks match the selected filters.
                    </TableCell>
                  </TableRow>
                ) : (
                  tasks.map((task) => (
                    <TableRow key={task.id} hover>
                      <TableCell sx={{ whiteSpace: 'nowrap' }}>{task.entryDate}</TableCell>
                      {showRecruitColumn && (
                        <TableCell sx={{ whiteSpace: 'nowrap' }}>{task.assigneeName}</TableCell>
                      )}
                      <TableCell sx={{ whiteSpace: 'nowrap' }}>
                        {task.creatorId !== task.assigneeId ? task.creatorName : ''}
                      </TableCell>
                      <TableCell>
                        <Link
                          component={RouterLink}
                          to={`/tasks/${task.id}`}
                          underline="hover"
                          fontWeight={600}
                        >
                          {task.title}
                        </Link>
                        {task.tags && task.tags.length > 0 && (
                          <Stack direction="row" spacing={0.5} flexWrap="wrap" useFlexGap sx={{ mt: 0.5 }}>
                            {task.tags.map((t) => (
                              <Chip key={t} label={t} size="small" variant="outlined" />
                            ))}
                          </Stack>
                        )}
                      </TableCell>
                      <TableCell sx={{ whiteSpace: 'nowrap' }}>{task.categoryName}</TableCell>
                      <TableCell>
                        <Chip
                          size="small"
                          label={formatTaskPriority(task.priority)}
                          color={taskPriorityColor(task.priority)}
                        />
                      </TableCell>
                      <TableCell>
                        <Chip
                          size="small"
                          label={formatTaskStatus(task.status)}
                          color={taskStatusColor(task.status)}
                        />
                      </TableCell>
                      <TableCell
                        sx={{ whiteSpace: 'nowrap', color: task.overdue ? 'error.main' : undefined }}
                        title={task.overdue ? 'Overdue' : undefined}
                      >
                        {task.dueDate ?? ''}
                      </TableCell>
                      <TableCell sx={{ whiteSpace: 'nowrap' }}>
                        {task.timeSpentMinutes > 0 ? formatMinutes(task.timeSpentMinutes) : ''}
                      </TableCell>
                      <TableCell sx={{ maxWidth: 280 }}>
                        <Tooltip title={task.description} arrow placement="top-start">
                          <Typography variant="body2" noWrap>
                            {task.description}
                          </Typography>
                        </Tooltip>
                      </TableCell>
                    </TableRow>
                  ))
                )}
              </TableBody>
            </Table>
          </TableContainer>
          <TablePaginationBar
            page={page}
            size={size}
            totalElements={totalElements}
            totalPages={totalPages}
            onPageChange={setPage}
            onSizeChange={(nextSize) => {
              setSize(nextSize);
              setPage(0);
            }}
          />
        </Paper>
      )}

      <Dialog open={createOpen} onClose={() => setCreateOpen(false)} fullWidth maxWidth="sm">
        <DialogTitle>New Onboarding Task</DialogTitle>
        <DialogContent>
          {createError && (
            <Alert severity="error" sx={{ mb: 2 }}>
              {createError}
            </Alert>
          )}
          <Stack spacing={2} sx={{ mt: 1 }}>
            {isManager && (
              <RecruitAutocomplete
                value={newAssignee}
                onChange={changeAssignee}
                label="Assignee"
                size="medium"
                assignableOnly
              />
            )}
            <TextField
              label="Entry Date"
              type="date"
              value={newDate}
              onChange={(e) => setNewDate(e.target.value)}
              slotProps={{ inputLabel: { shrink: true } }}
              fullWidth
              required
            />
            <TextField
              label="Title"
              value={newTitle}
              onChange={(e) => setNewTitle(e.target.value)}
              slotProps={{ htmlInput: { maxLength: 200 } }}
              fullWidth
              required
            />
            <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
              <FormControl fullWidth required>
                <InputLabel id="new-task-category-label">Category</InputLabel>
                <Select
                  labelId="new-task-category-label"
                  label="Category"
                  value={newCategoryId}
                  onChange={(e) => setNewCategoryId(e.target.value)}
                >
                  {createCategories.map((c) => (
                    <MenuItem key={c.id} value={c.id}>
                      {c.name}
                    </MenuItem>
                  ))}
                </Select>
              </FormControl>
              <FormControl fullWidth required>
                <InputLabel id="new-task-priority-label">Priority</InputLabel>
                <Select
                  labelId="new-task-priority-label"
                  label="Priority"
                  value={newPriority}
                  onChange={(e) => setNewPriority(e.target.value as TaskPriority)}
                >
                  {PRIORITY_OPTIONS.map((p) => (
                    <MenuItem key={p.value} value={p.value}>
                      {p.label}
                    </MenuItem>
                  ))}
                </Select>
              </FormControl>
            </Stack>
            <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
              <TextField
                label="Due Date"
                type="date"
                value={newDueDate}
                onChange={(e) => setNewDueDate(e.target.value)}
                slotProps={{ inputLabel: { shrink: true } }}
                helperText="Optional"
                fullWidth
              />
              <TextField
                label="Estimate (hours)"
                value={newEstimate}
                onChange={(e) => setNewEstimate(e.target.value)}
                slotProps={{ htmlInput: { inputMode: 'decimal' } }}
                helperText="Optional"
                fullWidth
              />
            </Stack>
            <TagEditor value={newTags} onChange={setNewTags} onErrorChange={setNewTagsError} />
            <TextField
              label="Description"
              value={newDescription}
              onChange={(e) => setNewDescription(e.target.value)}
              multiline
              minRows={4}
              slotProps={{ htmlInput: { maxLength: 4000 } }}
              fullWidth
              required
            />
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setCreateOpen(false)}>Cancel</Button>
          {!isManager && (
            <Button
              variant="outlined"
              onClick={() => void handleCreate('DRAFT')}
              disabled={creating}
            >
              Save as Draft
            </Button>
          )}
          <Button
            variant="contained"
            onClick={() => void handleCreate('TODO')}
            disabled={creating}
          >
            {isManager ? 'Assign Task' : 'Publish to To Do'}
          </Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
