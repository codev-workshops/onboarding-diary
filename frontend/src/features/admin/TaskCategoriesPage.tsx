import { useCallback, useEffect, useState } from 'react';
import {
  Alert,
  Box,
  Button,
  CircularProgress,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  FormControl,
  InputLabel,
  MenuItem,
  Select,
  Paper,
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
import {
  createTaskCategory,
  deleteTaskCategory,
  listAdminTaskCategories,
  listDepartments,
  setTaskCategoryActive,
  updateTaskCategory,
  type AdminTaskCategory,
  type ReferenceItem,
} from '../../api/adminApi';
import { ReferenceOption } from '../../components/ReferenceOption';
import { extractErrorMessage } from '../../api/client';
import type { PageResponse } from '../../api/types';
import { ConfirmDialog } from '../../components/ConfirmDialog';
import { TablePaginationBar } from '../../components/TablePaginationBar';
import { ActiveFilterPills, ActiveStatusChip, CODE_PATTERN, activeParam, type ActiveFilter } from './referenceDataShared';

type FormState = { mode: 'create' } | { mode: 'edit'; category: AdminTaskCategory };

const GLOBAL = '__global__';

export function TaskCategoriesPage() {
  const [query, setQuery] = useState('');
  const [status, setStatus] = useState<ActiveFilter>('ALL');
  const [scope, setScope] = useState('');
  const [departments, setDepartments] = useState<ReferenceItem[]>([]);
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [data, setData] = useState<PageResponse<AdminTaskCategory> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [form, setForm] = useState<FormState | null>(null);
  const [toDelete, setToDelete] = useState<AdminTaskCategory | null>(null);
  const [busy, setBusy] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      setData(
        await listAdminTaskCategories({
          q: query || undefined,
          active: activeParam(status),
          global: scope === GLOBAL ? true : undefined,
          department_id: scope && scope !== GLOBAL ? scope : undefined,
          page,
          size,
        }),
      );
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to load task categories.'));
    } finally {
      setLoading(false);
    }
  }, [query, status, scope, page, size]);

  useEffect(() => {
    void load();
  }, [load]);

  useEffect(() => {
    listDepartments(true).then(setDepartments).catch(() => setDepartments([]));
  }, []);

  const toggleActive = async (c: AdminTaskCategory) => {
    setError(null);
    try {
      await setTaskCategoryActive(c.id, !c.active);
      await load();
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to update the task category.'));
    }
  };

  const confirmDelete = async () => {
    if (!toDelete) return;
    setBusy(true);
    setError(null);
    try {
      await deleteTaskCategory(toDelete.id);
      setToDelete(null);
      await load();
    } catch (err) {
      setToDelete(null);
      setError(extractErrorMessage(err, 'Failed to delete the task category.'));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Stack spacing={2.5}>
      <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 2, flexWrap: 'wrap' }}>
        <Box>
          <Typography variant="h4">Task Categories</Typography>
          <Typography variant="body2" color="text.secondary">
            Global categories are offered to every recruit; department categories only to that department.
          </Typography>
        </Box>
        <Button variant="contained" onClick={() => setForm({ mode: 'create' })}>
          Create Category
        </Button>
      </Box>

      {error && (
        <Alert severity="error" onClose={() => setError(null)}>
          {error}
        </Alert>
      )}

      <Paper sx={{ p: 2 }}>
        <Box sx={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: 1.25 }}>
          <TextField
            size="small"
            placeholder="Search name or code..."
            value={query}
            onChange={(e) => {
              setQuery(e.target.value);
              setPage(0);
            }}
            sx={{ minWidth: 220 }}
            aria-label="Search task categories"
          />
          <FormControl size="small" sx={{ minWidth: 180 }}>
            <InputLabel id="scope-filter-label">Scope</InputLabel>
            <Select
              labelId="scope-filter-label"
              label="Scope"
              value={scope}
              onChange={(e) => {
                setScope(e.target.value);
                setPage(0);
              }}
            >
              <MenuItem value="">All Scopes</MenuItem>
              <MenuItem value={GLOBAL}>Global</MenuItem>
              {departments.map((d) => (
                <MenuItem key={d.id} value={d.id}>
                  <ReferenceOption name={d.name} active={d.active} />
                </MenuItem>
              ))}
            </Select>
          </FormControl>
          <ActiveFilterPills
            value={status}
            onChange={(next) => {
              setStatus(next);
              setPage(0);
            }}
          />
        </Box>
      </Paper>

      <Paper>
        <TableContainer>
          <Table size="small" aria-label="Task categories">
            <TableHead>
              <TableRow>
                <TableCell>Name</TableCell>
                <TableCell>Code</TableCell>
                <TableCell>Scope</TableCell>
                <TableCell>Status</TableCell>
                <TableCell align="right">Tasks</TableCell>
                <TableCell align="right">Actions</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {loading ? (
                <TableRow>
                  <TableCell colSpan={6} align="center" sx={{ py: 4 }}>
                    <CircularProgress size={24} />
                  </TableCell>
                </TableRow>
              ) : !data || data.content.length === 0 ? (
                <TableRow>
                  <TableCell colSpan={6} align="center" sx={{ py: 4 }}>
                    <Typography variant="body2" color="text.secondary">
                      No task categories match your current filters.
                    </Typography>
                  </TableCell>
                </TableRow>
              ) : (
                data.content.map((c) => (
                  <TableRow key={c.id} hover>
                    <TableCell sx={{ fontWeight: 500 }}>{c.name}</TableCell>
                    <TableCell sx={{ fontFamily: 'monospace' }}>{c.code}</TableCell>
                    <TableCell>
                      {c.departmentName ? (
                        <ReferenceOption name={c.departmentName} active={c.departmentActive} />
                      ) : (
                        'Global'
                      )}
                    </TableCell>
                    <TableCell>
                      <ActiveStatusChip active={c.active} />
                    </TableCell>
                    <TableCell align="right">{c.taskCount}</TableCell>
                    <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                      <Button size="small" onClick={() => setForm({ mode: 'edit', category: c })}>
                        Edit
                      </Button>
                      <Button size="small" onClick={() => void toggleActive(c)}>
                        {c.active ? 'Deactivate' : 'Reactivate'}
                      </Button>
                      <Tooltip title={c.taskCount > 0 ? 'Used by tasks — deactivate instead.' : ''}>
                        <span>
                          <Button size="small" color="error" disabled={c.taskCount > 0} onClick={() => setToDelete(c)}>
                            Delete
                          </Button>
                        </span>
                      </Tooltip>
                    </TableCell>
                  </TableRow>
                ))
              )}
            </TableBody>
          </Table>
        </TableContainer>
        {data && (
          <TablePaginationBar
            page={data.page}
            size={data.size}
            totalElements={data.totalElements}
            totalPages={data.totalPages}
            onPageChange={setPage}
            onSizeChange={(next) => {
              setSize(next);
              setPage(0);
            }}
          />
        )}
      </Paper>

      {form && (
        <TaskCategoryFormDialog
          form={form}
          departments={departments}
          onClose={() => setForm(null)}
          onSaved={() => {
            setForm(null);
            void load();
          }}
        />
      )}

      <ConfirmDialog
        open={toDelete !== null}
        title="Delete task category?"
        message={`"${toDelete?.name ?? ''}" will be permanently deleted.`}
        confirmLabel="Delete"
        confirmColor="error"
        isSubmitting={busy}
        onCancel={() => setToDelete(null)}
        onConfirm={() => void confirmDelete()}
      />
    </Stack>
  );
}

function TaskCategoryFormDialog({
  form,
  departments,
  onClose,
  onSaved,
}: {
  form: FormState;
  departments: ReferenceItem[];
  onClose: () => void;
  onSaved: () => void;
}) {
  const editing = form.mode === 'edit' ? form.category : null;
  const [code, setCode] = useState(editing?.code ?? '');
  const [name, setName] = useState(editing?.name ?? '');
  const [scope, setScope] = useState(editing?.departmentId ?? GLOBAL);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const scopeLocked = (editing?.taskCount ?? 0) > 0;
  const codeInvalid = !editing && code.length > 0 && !CODE_PATTERN.test(code);
  const canSave = name.trim().length > 0 && (editing !== null || (code.length > 0 && !codeInvalid));
  const departmentId = scope === GLOBAL ? null : scope;

  const save = async () => {
    setSaving(true);
    setError(null);
    try {
      if (editing) {
        await updateTaskCategory(editing.id, { name: name.trim(), departmentId, version: editing.version });
      } else {
        await createTaskCategory({ code, name: name.trim(), departmentId });
      }
      onSaved();
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to save the task category.'));
    } finally {
      setSaving(false);
    }
  };

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>{editing ? 'Edit Task Category' : 'Create Task Category'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField
            label="Code"
            value={code}
            onChange={(e) => setCode(e.target.value.toUpperCase())}
            disabled={editing !== null}
            required
            error={codeInvalid}
            helperText={editing ? 'Code cannot change after creation.' : 'Uppercase letters, digits and _'}
            slotProps={{ htmlInput: { maxLength: 64 } }}
          />
          <TextField
            label="Name"
            value={name}
            onChange={(e) => setName(e.target.value)}
            required
            slotProps={{ htmlInput: { maxLength: 120 } }}
          />
          <FormControl fullWidth disabled={scopeLocked}>
            <InputLabel id="category-scope-label">Scope</InputLabel>
            <Select
              labelId="category-scope-label"
              label="Scope"
              value={scope}
              onChange={(e) => setScope(e.target.value)}
            >
              <MenuItem value={GLOBAL}>Global</MenuItem>
              {departments
                .filter((d) => d.active !== false || d.id === editing?.departmentId)
                .map((d) => (
                  <MenuItem key={d.id} value={d.id}>
                    <ReferenceOption name={d.name} active={d.active} />
                  </MenuItem>
                ))}
            </Select>
          </FormControl>
          {scopeLocked && (
            <Typography variant="caption" color="text.secondary">
              Scope can't change while tasks use this category.
            </Typography>
          )}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" disabled={!canSave || saving} onClick={() => void save()}>
          Save
        </Button>
      </DialogActions>
    </Dialog>
  );
}
