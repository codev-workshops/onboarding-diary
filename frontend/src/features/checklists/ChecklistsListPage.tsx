import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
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
  Checkbox,
  IconButton,
  InputLabel,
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
  Tooltip,
  Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import ContentCopyIcon from '@mui/icons-material/ContentCopy';
import DeleteIcon from '@mui/icons-material/Delete';
import PlayArrowIcon from '@mui/icons-material/PlayArrow';
import { useAuth } from '../../auth/AuthContext';
import { listDepartments } from '../../api/adminApi';
import {
  deleteChecklist,
  duplicateChecklist,
  listChecklists,
  setChecklistEnabled,
  type ChecklistCreationMode,
  type ChecklistSummaryResponse,
} from '../../api/checklistsApi';
import { extractErrorMessage } from '../../api/client';

export function ChecklistsListPage() {
  const { user } = useAuth();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const isAdmin = user?.role === 'ADMIN';

  const [departmentId, setDepartmentId] = useState<string>('');
  const [mode, setMode] = useState<'' | ChecklistCreationMode>('');
  const [status, setStatus] = useState<'' | 'enabled' | 'disabled'>('');
  const [feedback, setFeedback] = useState<{ type: 'success' | 'error'; text: string } | null>(null);

  const [dupTarget, setDupTarget] = useState<ChecklistSummaryResponse | null>(null);
  const [dupDeptId, setDupDeptId] = useState<string>('');
  const [dupName, setDupName] = useState<string>('');
  const [dupCreateMissing, setDupCreateMissing] = useState<boolean>(false);

  const departmentsQuery = useQuery({
    queryKey: ['departments', 'active'],
    queryFn: () => listDepartments(false),
    enabled: isAdmin,
  });

  const checklistsQuery = useQuery({
    queryKey: ['checklists', user?.id, departmentId, mode, status],
    queryFn: () =>
      listChecklists({
        department_id: departmentId || undefined,
        mode: mode || undefined,
        enabled: status === '' ? undefined : status === 'enabled',
      }),
  });

  const toggleMutation = useMutation({
    mutationFn: (cl: ChecklistSummaryResponse) => setChecklistEnabled(cl.id, !cl.enabled, cl.version),
    onSuccess: (updated) => {
      setFeedback({
        type: 'success',
        text: `"${updated.name}" ${updated.enabled ? 'enabled' : 'disabled'}.`,
      });
      queryClient.invalidateQueries({ queryKey: ['checklists'] });
    },
    onError: (err) => setFeedback({ type: 'error', text: extractErrorMessage(err) }),
  });

  const deleteMutation = useMutation({
    mutationFn: (id: string) => deleteChecklist(id),
    onSuccess: () => {
      setFeedback({ type: 'success', text: 'Checklist deleted.' });
      queryClient.invalidateQueries({ queryKey: ['checklists'] });
    },
    onError: (err) => setFeedback({ type: 'error', text: extractErrorMessage(err) }),
  });

  const duplicateMutation = useMutation({
    mutationFn: () =>
      duplicateChecklist(dupTarget!.id, {
        departmentId: dupDeptId,
        name: dupName.trim() || undefined,
        createMissingCategories: dupCreateMissing,
      }),
    onSuccess: (copy) => {
      setDupTarget(null);
      setFeedback({ type: 'success', text: `Created disabled copy "${copy.name}".` });
      queryClient.invalidateQueries({ queryKey: ['checklists'] });
      navigate(`/checklists/${copy.id}`);
    },
    onError: (err) => setFeedback({ type: 'error', text: extractErrorMessage(err) }),
  });

  const openDuplicate = (cl: ChecklistSummaryResponse) => {
    setDupTarget(cl);
    setDupDeptId(cl.departmentId);
    setDupName(`${cl.name} (Copy)`);
    setDupCreateMissing(false);
    setFeedback(null);
  };

  return (
    <Box>
      <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 2 }}>
        <Typography variant="h5" fontWeight={600}>
          Onboarding Checklists
        </Typography>
        <Button
          variant="contained"
          startIcon={<AddIcon />}
          onClick={() => navigate('/checklists/new')}
        >
          New Checklist
        </Button>
      </Stack>

      {feedback && (
        <Alert severity={feedback.type} sx={{ mb: 2 }} onClose={() => setFeedback(null)}>
          {feedback.text}
        </Alert>
      )}

      <Paper variant="outlined" sx={{ p: 2, mb: 2 }}>
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
          {isAdmin && (
            <FormControl size="small" sx={{ minWidth: 200 }}>
              <InputLabel id="cl-dept-filter-label">Department</InputLabel>
              <Select
                labelId="cl-dept-filter-label"
                label="Department"
                value={departmentId}
                onChange={(e) => setDepartmentId(e.target.value)}
              >
                <MenuItem value="">All departments</MenuItem>
                {(departmentsQuery.data ?? []).map((d) => (
                  <MenuItem key={d.id} value={d.id}>
                    {d.name}
                  </MenuItem>
                ))}
              </Select>
            </FormControl>
          )}

          <FormControl size="small" sx={{ minWidth: 150 }}>
            <InputLabel id="cl-mode-filter-label">Mode</InputLabel>
            <Select
              labelId="cl-mode-filter-label"
              label="Mode"
              value={mode}
              onChange={(e) => setMode(e.target.value as '' | ChecklistCreationMode)}
            >
              <MenuItem value="">All modes</MenuItem>
              <MenuItem value="AUTO">Auto</MenuItem>
              <MenuItem value="MANUAL">Manual</MenuItem>
            </Select>
          </FormControl>

          <FormControl size="small" sx={{ minWidth: 150 }}>
            <InputLabel id="cl-status-filter-label">Status</InputLabel>
            <Select
              labelId="cl-status-filter-label"
              label="Status"
              value={status}
              onChange={(e) => setStatus(e.target.value as '' | 'enabled' | 'disabled')}
            >
              <MenuItem value="">All statuses</MenuItem>
              <MenuItem value="enabled">Enabled</MenuItem>
              <MenuItem value="disabled">Disabled</MenuItem>
            </Select>
          </FormControl>
        </Stack>
      </Paper>

      {checklistsQuery.isError && (
        <Alert severity="error" sx={{ mb: 2 }}>
          {extractErrorMessage(checklistsQuery.error)}
        </Alert>
      )}

      <TableContainer component={Paper} variant="outlined">
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>Name</TableCell>
              <TableCell>Department</TableCell>
              <TableCell>Mode</TableCell>
              <TableCell>Status</TableCell>
              <TableCell align="right">Items</TableCell>
              <TableCell align="right">Runs</TableCell>
              <TableCell align="right">Actions</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {(checklistsQuery.data ?? []).map((cl) => (
              <TableRow key={cl.id} hover>
                <TableCell>
                  <Button
                    variant="text"
                    size="small"
                    sx={{ textTransform: 'none', fontWeight: 600, p: 0 }}
                    onClick={() => navigate(`/checklists/${cl.id}`)}
                  >
                    {cl.name}
                  </Button>
                </TableCell>
                <TableCell>{cl.departmentName}</TableCell>
                <TableCell>
                  <Chip
                    size="small"
                    label={cl.creationMode}
                    color={cl.creationMode === 'AUTO' ? 'info' : 'default'}
                    variant="outlined"
                  />
                </TableCell>
                <TableCell>
                  <Chip
                    size="small"
                    label={cl.enabled ? 'Enabled' : 'Disabled'}
                    color={cl.enabled ? 'success' : 'default'}
                  />
                </TableCell>
                <TableCell align="right">{cl.itemCount}</TableCell>
                <TableCell align="right">{cl.runCount}</TableCell>
                <TableCell align="right">
                  <Stack direction="row" spacing={0.5} justifyContent="flex-end">
                    <Button
                      size="small"
                      variant="outlined"
                      onClick={() => toggleMutation.mutate(cl)}
                      disabled={toggleMutation.isPending}
                    >
                      {cl.enabled ? 'Disable' : 'Enable'}
                    </Button>
                    {cl.enabled && cl.creationMode === 'MANUAL' && (
                      <Tooltip title="Generate for Recruit">
                        <IconButton
                          size="small"
                          color="primary"
                          onClick={() => navigate(`/checklists/${cl.id}?tab=runs&generate=1`)}
                        >
                          <PlayArrowIcon fontSize="small" />
                        </IconButton>
                      </Tooltip>
                    )}
                    {isAdmin && (
                      <Tooltip title="Duplicate to department">
                        <IconButton size="small" onClick={() => openDuplicate(cl)}>
                          <ContentCopyIcon fontSize="small" />
                        </IconButton>
                      </Tooltip>
                    )}
                    {cl.runCount === 0 && (
                      <Tooltip title="Delete checklist">
                        <IconButton
                          size="small"
                          color="error"
                          onClick={() => {
                            if (window.confirm(`Delete checklist "${cl.name}"?`)) {
                              deleteMutation.mutate(cl.id);
                            }
                          }}
                        >
                          <DeleteIcon fontSize="small" />
                        </IconButton>
                      </Tooltip>
                    )}
                  </Stack>
                </TableCell>
              </TableRow>
            ))}
            {!checklistsQuery.isLoading && (checklistsQuery.data ?? []).length === 0 && (
              <TableRow>
                <TableCell colSpan={7} align="center" sx={{ py: 4, color: 'text.secondary' }}>
                  No checklists found.
                </TableCell>
              </TableRow>
            )}
          </TableBody>
        </Table>
      </TableContainer>

      <Dialog open={Boolean(dupTarget)} onClose={() => setDupTarget(null)} maxWidth="sm" fullWidth>
        <DialogTitle>Duplicate Checklist</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            <FormControl fullWidth size="small">
              <InputLabel id="dup-dept-label">Target Department</InputLabel>
              <Select
                labelId="dup-dept-label"
                label="Target Department"
                value={dupDeptId}
                onChange={(e) => setDupDeptId(e.target.value)}
              >
                {(departmentsQuery.data ?? []).map((d) => (
                  <MenuItem key={d.id} value={d.id}>
                    {d.name}
                  </MenuItem>
                ))}
              </Select>
            </FormControl>
            <TextField
              label="New Checklist Name"
              size="small"
              fullWidth
              value={dupName}
              onChange={(e) => setDupName(e.target.value)}
            />
            <FormControlLabel
              control={
                <Checkbox
                  checked={dupCreateMissing}
                  onChange={(e) => setDupCreateMissing(e.target.checked)}
                />
              }
              label="Create missing department categories in the target department"
            />
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setDupTarget(null)}>Cancel</Button>
          <Button
            variant="contained"
            disabled={!dupDeptId || duplicateMutation.isPending}
            onClick={() => duplicateMutation.mutate()}
          >
            Duplicate
          </Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
