import { useEffect, useState } from 'react';
import { useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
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
  FormControlLabel,
  IconButton,
  InputLabel,
  MenuItem,
  Paper,
  Select,
  Stack,
  Switch,
  Tab,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  Tabs,
  TextField,
  Tooltip,
  Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import ArrowBackIcon from '@mui/icons-material/ArrowBack';
import ArrowDownwardIcon from '@mui/icons-material/ArrowDownward';
import ArrowUpwardIcon from '@mui/icons-material/ArrowUpward';
import DeleteIcon from '@mui/icons-material/Delete';
import PlayArrowIcon from '@mui/icons-material/PlayArrow';
import { useAuth } from '../../auth/AuthContext';
import { listDepartments, listTaskCategories } from '../../api/adminApi';
import {
  createChecklist,
  getChecklist,
  listChecklistRuns,
  listEligibleChecklistRecruits,
  runChecklistManually,
  updateChecklist,
  type ChecklistCreationMode,
  type ChecklistItemPayload,
} from '../../api/checklistsApi';
import { extractErrorMessage } from '../../api/client';
import type { TaskPriority } from '../../api/tasksApi';

interface EditableRow {
  title: string;
  description: string;
  categoryId: string;
  priority: TaskPriority;
  dueInDays: string;
  estimateHours: string;
}

const EMPTY_ROW: EditableRow = {
  title: '',
  description: '',
  categoryId: '',
  priority: 'MEDIUM',
  dueInDays: '',
  estimateHours: '',
};

export function ChecklistDetailPage() {
  const { id } = useParams<{ id: string }>();
  const isNew = !id || id === 'new';
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();
  const { user } = useAuth();
  const queryClient = useQueryClient();
  const isAdmin = user?.role === 'ADMIN';

  const [tab, setTab] = useState<number>(searchParams.get('tab') === 'runs' ? 1 : 0);
  const [departmentId, setDepartmentId] = useState<string>(user?.departmentId ?? '');
  const [name, setName] = useState<string>('');
  const [description, setDescription] = useState<string>('');
  const [creationMode, setCreationMode] = useState<ChecklistCreationMode>('AUTO');
  const [enabled, setEnabled] = useState<boolean>(false);
  const [version, setVersion] = useState<number>(0);
  const [runCount, setRunCount] = useState<number>(0);
  const [rows, setRows] = useState<EditableRow[]>([{ ...EMPTY_ROW }]);
  const [feedback, setFeedback] = useState<{ type: 'success' | 'error'; text: string } | null>(null);

  const [generateOpen, setGenerateOpen] = useState<boolean>(searchParams.get('generate') === '1');
  const [selectedRecruitId, setSelectedRecruitId] = useState<string>('');

  const detailQuery = useQuery({
    queryKey: ['checklist', id],
    queryFn: () => getChecklist(id!),
    enabled: !isNew,
  });

  const runsQuery = useQuery({
    queryKey: ['checklist-runs', id],
    queryFn: () => listChecklistRuns(id!),
    enabled: !isNew,
  });

  const departmentsQuery = useQuery({
    queryKey: ['departments', 'active'],
    queryFn: () => listDepartments(false),
    enabled: isAdmin,
  });

  const categoriesQuery = useQuery({
    queryKey: ['task-categories', 'active', departmentId],
    queryFn: () => listTaskCategories(false, departmentId || undefined),
    enabled: Boolean(departmentId),
  });

  const recruitsQuery = useQuery({
    queryKey: ['checklist-eligible-recruits', id],
    queryFn: () => listEligibleChecklistRecruits(id!),
    enabled: !isNew && generateOpen && Boolean(id),
  });

  useEffect(() => {
    if (detailQuery.data) {
      const d = detailQuery.data;
      setDepartmentId(d.departmentId);
      setName(d.name ?? '');
      setDescription(d.description ?? '');
      setCreationMode(d.creationMode);
      setEnabled(d.enabled);
      setVersion(d.version);
      setRunCount(d.runCount);
      setRows(
        d.items.length > 0
          ? d.items.map((item) => ({
              title: item.title ?? '',
              description: item.description ?? '',
              categoryId: item.categoryId ?? '',
              priority: item.priority,
              dueInDays: item.dueInDays !== null ? String(item.dueInDays) : '',
              estimateHours: item.estimateHours !== null ? String(item.estimateHours) : '',
            }))
          : [{ ...EMPTY_ROW }],
      );
    }
  }, [detailQuery.data]);

  const toItemPayloads = (): ChecklistItemPayload[] =>
    rows
      .filter(
        (r) =>
          (r.title ?? '').trim().length > 0 ||
          (r.description ?? '').trim().length > 0 ||
          r.categoryId,
      )
      .map((r, index) => ({
        sortOrder: index,
        title: (r.title ?? '').trim(),
        description: (r.description ?? '').trim(),
        categoryId: r.categoryId || null,
        priority: r.priority,
        dueInDays: (r.dueInDays ?? '').trim() === '' ? null : Number(r.dueInDays),
        estimateHours: (r.estimateHours ?? '').trim() === '' ? null : Number(r.estimateHours),
      }));

  const saveMutation = useMutation({
    mutationFn: () => {
      const items = toItemPayloads();
      if (isNew) {
        return createChecklist({
          departmentId,
          name: name.trim(),
          description: description.trim(),
          creationMode,
          enabled,
          items,
        });
      }
      return updateChecklist(id!, {
        departmentId,
        name: name.trim(),
        description: description.trim(),
        creationMode,
        enabled,
        version,
        items,
      });
    },
    onSuccess: (saved) => {
      setFeedback({ type: 'success', text: 'Checklist saved.' });
      queryClient.invalidateQueries({ queryKey: ['checklists'] });
      queryClient.invalidateQueries({ queryKey: ['checklist', saved.id] });
      if (isNew) {
        navigate(`/checklists/${saved.id}`, { replace: true });
      } else {
        setVersion(saved.version);
      }
    },
    onError: (err) => setFeedback({ type: 'error', text: extractErrorMessage(err) }),
  });

  const isDirty = Boolean(
    detailQuery.data &&
      (departmentId !== detailQuery.data.departmentId ||
        name !== (detailQuery.data.name ?? '') ||
        description !== (detailQuery.data.description ?? '') ||
        creationMode !== detailQuery.data.creationMode ||
        enabled !== detailQuery.data.enabled ||
        JSON.stringify(
          rows.map((r) => ({
            title: r.title,
            description: r.description,
            categoryId: r.categoryId,
            priority: r.priority,
            dueInDays: r.dueInDays,
            estimateHours: r.estimateHours,
          })),
        ) !==
          JSON.stringify(
            (detailQuery.data.items.length > 0
              ? detailQuery.data.items.map((item) => ({
                  title: item.title ?? '',
                  description: item.description ?? '',
                  categoryId: item.categoryId ?? '',
                  priority: item.priority,
                  dueInDays: item.dueInDays !== null ? String(item.dueInDays) : '',
                  estimateHours: item.estimateHours !== null ? String(item.estimateHours) : '',
                }))
              : [{ ...EMPTY_ROW }]),
          )),
  );

  const generateMutation = useMutation({
    mutationFn: () => runChecklistManually(id!, selectedRecruitId),
    onSuccess: (run) => {
      setGenerateOpen(false);
      setSelectedRecruitId('');
      setFeedback({
        type: 'success',
        text: `Generated ${run.totalTasks} tasks for ${run.recruitName}.`,
      });
      queryClient.invalidateQueries({ queryKey: ['checklist', id] });
      queryClient.invalidateQueries({ queryKey: ['checklist-runs', id] });
      queryClient.invalidateQueries({ queryKey: ['checklists'] });
      setTab(1);
      setSearchParams({ tab: 'runs' });
    },
    onError: (err) => setFeedback({ type: 'error', text: extractErrorMessage(err) }),
  });

  const eligibleRecruits = recruitsQuery.data ?? [];

  const updateRow = (index: number, patch: Partial<EditableRow>) => {
    setRows((prev) => prev.map((r, i) => (i === index ? { ...r, ...patch } : r)));
  };

  const moveRow = (index: number, delta: -1 | 1) => {
    const next = index + delta;
    if (next < 0 || next >= rows.length) return;
    setRows((prev) => {
      const copy = [...prev];
      const [moved] = copy.splice(index, 1);
      copy.splice(next, 0, moved);
      return copy;
    });
  };

  return (
    <Box>
      <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 2 }}>
        <Stack direction="row" spacing={1} alignItems="center">
          <IconButton onClick={() => navigate('/checklists')} aria-label="Back to checklists">
            <ArrowBackIcon />
          </IconButton>
          <Typography variant="h5" fontWeight={600}>
            {isNew ? 'New Checklist' : name || 'Checklist'}
          </Typography>
        </Stack>
        {!isNew && enabled && creationMode === 'MANUAL' && (
          <Tooltip title={isDirty ? 'Save your changes before generating tasks' : ''}>
            <span>
              <Button
                variant="contained"
                startIcon={<PlayArrowIcon />}
                disabled={isDirty}
                onClick={() => setGenerateOpen(true)}
              >
                Generate for Recruit
              </Button>
            </span>
          </Tooltip>
        )}
      </Stack>

      {feedback && (
        <Alert severity={feedback.type} sx={{ mb: 2 }} onClose={() => setFeedback(null)}>
          {feedback.text}
        </Alert>
      )}

      {!isNew && (
        <Tabs
          value={tab}
          onChange={(_, v) => {
            setTab(v);
            setSearchParams(v === 1 ? { tab: 'runs' } : {});
          }}
          sx={{ mb: 2 }}
        >
          <Tab label="Template" />
          <Tab label={`Runs (${runsQuery.data?.length ?? runCount})`} />
        </Tabs>
      )}

      {tab === 0 && (
        <Stack spacing={2}>
          <Paper variant="outlined" sx={{ p: 2 }}>
            <Stack spacing={2}>
              <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
                <TextField
                  label="Checklist Name"
                  size="small"
                  required
                  fullWidth
                  value={name}
                  onChange={(e) => setName(e.target.value)}
                />
                {isAdmin && (
                  <FormControl size="small" sx={{ minWidth: 220 }} disabled={runCount > 0}>
                    <InputLabel id="cl-dept-label">Department</InputLabel>
                    <Select
                      labelId="cl-dept-label"
                      label="Department"
                      value={departmentId}
                      onChange={(e) => setDepartmentId(e.target.value)}
                    >
                      {(departmentsQuery.data ?? []).map((d) => (
                        <MenuItem key={d.id} value={d.id}>
                          {d.name}
                        </MenuItem>
                      ))}
                    </Select>
                  </FormControl>
                )}
                <FormControl size="small" sx={{ minWidth: 160 }}>
                  <InputLabel id="cl-mode-label">Creation Mode</InputLabel>
                  <Select
                    labelId="cl-mode-label"
                    label="Creation Mode"
                    value={creationMode}
                    onChange={(e) => setCreationMode(e.target.value as ChecklistCreationMode)}
                  >
                    <MenuItem value="AUTO">Auto</MenuItem>
                    <MenuItem value="MANUAL">Manual</MenuItem>
                  </Select>
                </FormControl>
              </Stack>

              <TextField
                label="Description"
                size="small"
                multiline
                minRows={2}
                fullWidth
                value={description}
                onChange={(e) => setDescription(e.target.value)}
              />

              <FormControlLabel
                control={<Switch checked={enabled} onChange={(e) => setEnabled(e.target.checked)} />}
                label="Enabled (must have at least one valid task row)"
              />
            </Stack>
          </Paper>

          <Paper variant="outlined" sx={{ p: 2 }}>
            <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 1.5 }}>
              <Typography variant="subtitle1" fontWeight={600}>
                Task Templates ({rows.length})
              </Typography>
              <Button
                size="small"
                startIcon={<AddIcon />}
                onClick={() => setRows((prev) => [...prev, { ...EMPTY_ROW }])}
              >
                Add Row
              </Button>
            </Stack>

            <Stack spacing={1.5}>
              {rows.map((row, idx) => (
                <Paper key={idx} variant="outlined" sx={{ p: 1.5, bgcolor: 'grey.50' }}>
                  <Stack spacing={1.5}>
                    <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1.5} alignItems="center">
                      <TextField
                        label="Task Title"
                        size="small"
                        fullWidth
                        value={row.title}
                        onChange={(e) => updateRow(idx, { title: e.target.value })}
                      />
                      <FormControl size="small" sx={{ minWidth: 200 }}>
                        <InputLabel>Category</InputLabel>
                        <Select
                          label="Category"
                          value={row.categoryId}
                          onChange={(e) => updateRow(idx, { categoryId: e.target.value })}
                        >
                          <MenuItem value="">
                            <em>Select category</em>
                          </MenuItem>
                          {(categoriesQuery.data ?? []).map((c) => (
                            <MenuItem key={c.id} value={c.id}>
                              {c.name}
                            </MenuItem>
                          ))}
                        </Select>
                      </FormControl>
                      <FormControl size="small" sx={{ minWidth: 120 }}>
                        <InputLabel>Priority</InputLabel>
                        <Select
                          label="Priority"
                          value={row.priority}
                          onChange={(e) => updateRow(idx, { priority: e.target.value as TaskPriority })}
                        >
                          <MenuItem value="LOW">Low</MenuItem>
                          <MenuItem value="MEDIUM">Medium</MenuItem>
                          <MenuItem value="HIGH">High</MenuItem>
                        </Select>
                      </FormControl>
                      <TextField
                        label="Due (days)"
                        size="small"
                        type="number"
                        sx={{ width: 110 }}
                        value={row.dueInDays}
                        onChange={(e) => updateRow(idx, { dueInDays: e.target.value })}
                      />
                      <TextField
                        label="Est (h)"
                        size="small"
                        type="number"
                        sx={{ width: 100 }}
                        value={row.estimateHours}
                        onChange={(e) => updateRow(idx, { estimateHours: e.target.value })}
                      />
                      <Stack direction="row">
                        <IconButton size="small" onClick={() => moveRow(idx, -1)} disabled={idx === 0}>
                          <ArrowUpwardIcon fontSize="small" />
                        </IconButton>
                        <IconButton
                          size="small"
                          onClick={() => moveRow(idx, 1)}
                          disabled={idx === rows.length - 1}
                        >
                          <ArrowDownwardIcon fontSize="small" />
                        </IconButton>
                        <IconButton
                          size="small"
                          color="error"
                          onClick={() => setRows((prev) => prev.filter((_, i) => i !== idx))}
                          disabled={rows.length === 1}
                        >
                          <DeleteIcon fontSize="small" />
                        </IconButton>
                      </Stack>
                    </Stack>
                    <TextField
                      label="Description"
                      size="small"
                      fullWidth
                      value={row.description}
                      onChange={(e) => updateRow(idx, { description: e.target.value })}
                    />
                  </Stack>
                </Paper>
              ))}
            </Stack>

            <Stack direction="row" justifyContent="flex-end" spacing={1.5} sx={{ mt: 2 }}>
              <Button variant="outlined" onClick={() => navigate('/checklists')}>
                Cancel
              </Button>
              <Button
                variant="contained"
                disabled={!name.trim() || !departmentId || saveMutation.isPending}
                onClick={() => saveMutation.mutate()}
              >
                Save Checklist
              </Button>
            </Stack>
          </Paper>
        </Stack>
      )}

      {!isNew && tab === 1 && (
        <TableContainer component={Paper} variant="outlined">
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Recruit</TableCell>
                <TableCell>Mode</TableCell>
                <TableCell>Generated By</TableCell>
                <TableCell align="right">Tasks</TableCell>
                <TableCell align="right">Est. Hours</TableCell>
                <TableCell align="right">Logged</TableCell>
                <TableCell align="right">Overdue</TableCell>
                <TableCell align="right">Tasks</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {(runsQuery.data ?? []).map((run) => (
                <TableRow key={run.runId} hover>
                  <TableCell>{run.recruitName}</TableCell>
                  <TableCell>
                    <Chip size="small" label={run.mode} variant="outlined" />
                  </TableCell>
                  <TableCell>{run.generatedByName}</TableCell>
                  <TableCell align="right">
                    {run.completedTasks}/{run.totalTasks}
                  </TableCell>
                  <TableCell align="right">
                    {run.completedEstimateHours.toFixed(1)}/{run.totalEstimateHours.toFixed(1)}h
                  </TableCell>
                  <TableCell align="right">{run.loggedHours.toFixed(1)}h</TableCell>
                  <TableCell align="right">
                    {run.overdueTasks > 0 ? (
                      <Chip size="small" color="error" label={run.overdueTasks} />
                    ) : (
                      0
                    )}
                  </TableCell>
                  <TableCell align="right">
                    <Button
                      size="small"
                      onClick={() =>
                        navigate(`/tasks?checklist_id=${run.checklistId}&assignee_id=${run.recruitId}`)
                      }
                    >
                      View Tasks
                    </Button>
                  </TableCell>
                </TableRow>
              ))}
              {(runsQuery.data ?? []).length === 0 && (
                <TableRow>
                  <TableCell colSpan={8} align="center" sx={{ py: 4, color: 'text.secondary' }}>
                    This checklist has not been run yet.
                  </TableCell>
                </TableRow>
              )}
            </TableBody>
          </Table>
        </TableContainer>
      )}

      <Dialog open={generateOpen} onClose={() => setGenerateOpen(false)} maxWidth="xs" fullWidth>
        <DialogTitle>Generate Checklist Tasks</DialogTitle>
        <DialogContent>
          <FormControl fullWidth size="small" sx={{ mt: 1 }}>
            <InputLabel id="gen-recruit-label">Recruit</InputLabel>
            <Select
              labelId="gen-recruit-label"
              label="Recruit"
              value={selectedRecruitId}
              onChange={(e) => setSelectedRecruitId(e.target.value)}
            >
              {eligibleRecruits.map((r) => (
                <MenuItem key={r.id} value={r.id}>
                  {r.name} ({r.email})
                </MenuItem>
              ))}
            </Select>
          </FormControl>
          {eligibleRecruits.length === 0 && !recruitsQuery.isLoading && (
            <Typography variant="caption" color="text.secondary" sx={{ mt: 1, display: 'block' }}>
              All eligible recruits in this department have already received this checklist.
            </Typography>
          )}
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setGenerateOpen(false)}>Cancel</Button>
          <Button
            variant="contained"
            disabled={!selectedRecruitId || generateMutation.isPending}
            onClick={() => generateMutation.mutate()}
          >
            Generate
          </Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
