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
  createDepartment,
  deleteDepartment,
  listAdminDepartments,
  setDepartmentActive,
  updateDepartment,
  type AdminDepartment,
} from '../../api/adminApi';
import { extractErrorMessage } from '../../api/client';
import type { PageResponse } from '../../api/types';
import { ConfirmDialog } from '../../components/ConfirmDialog';
import { TablePaginationBar } from '../../components/TablePaginationBar';
import { ActiveFilterPills, ActiveStatusChip, CODE_PATTERN, activeParam, type ActiveFilter } from './referenceDataShared';

type FormState = { mode: 'create' } | { mode: 'edit'; department: AdminDepartment };

export function DepartmentsPage() {
  const [query, setQuery] = useState('');
  const [status, setStatus] = useState<ActiveFilter>('ALL');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [data, setData] = useState<PageResponse<AdminDepartment> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [form, setForm] = useState<FormState | null>(null);
  const [toDelete, setToDelete] = useState<AdminDepartment | null>(null);
  const [busy, setBusy] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      setData(await listAdminDepartments({ q: query || undefined, active: activeParam(status), page, size }));
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to load departments.'));
    } finally {
      setLoading(false);
    }
  }, [query, status, page, size]);

  useEffect(() => {
    void load();
  }, [load]);

  const toggleActive = async (d: AdminDepartment) => {
    setError(null);
    try {
      await setDepartmentActive(d.id, !d.active);
      await load();
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to update the department.'));
    }
  };

  const confirmDelete = async () => {
    if (!toDelete) return;
    setBusy(true);
    setError(null);
    try {
      await deleteDepartment(toDelete.id);
      setToDelete(null);
      await load();
    } catch (err) {
      setToDelete(null);
      setError(extractErrorMessage(err, 'Failed to delete the department.'));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Stack spacing={2.5}>
      <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 2, flexWrap: 'wrap' }}>
        <Box>
          <Typography variant="h4">Departments</Typography>
          <Typography variant="body2" color="text.secondary">
            Departments in use can't be deleted; deactivate them instead.
          </Typography>
        </Box>
        <Button variant="contained" onClick={() => setForm({ mode: 'create' })}>
          Create Department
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
            aria-label="Search departments"
          />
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
          <Table size="small" aria-label="Departments">
            <TableHead>
              <TableRow>
                <TableCell>Name</TableCell>
                <TableCell>Code</TableCell>
                <TableCell>Status</TableCell>
                <TableCell align="right">Users</TableCell>
                <TableCell align="right">Actions</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {loading ? (
                <TableRow>
                  <TableCell colSpan={5} align="center" sx={{ py: 4 }}>
                    <CircularProgress size={24} />
                  </TableCell>
                </TableRow>
              ) : !data || data.content.length === 0 ? (
                <TableRow>
                  <TableCell colSpan={5} align="center" sx={{ py: 4 }}>
                    <Typography variant="body2" color="text.secondary">
                      No departments match your current filters.
                    </Typography>
                  </TableCell>
                </TableRow>
              ) : (
                data.content.map((d) => (
                  <TableRow key={d.id} hover>
                    <TableCell sx={{ fontWeight: 500 }}>{d.name}</TableCell>
                    <TableCell sx={{ fontFamily: 'monospace' }}>{d.code}</TableCell>
                    <TableCell>
                      <ActiveStatusChip active={d.active} />
                    </TableCell>
                    <TableCell align="right">{d.userCount}</TableCell>
                    <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                      <Button size="small" onClick={() => setForm({ mode: 'edit', department: d })}>
                        Edit
                      </Button>
                      <Button size="small" onClick={() => void toggleActive(d)}>
                        {d.active ? 'Deactivate' : 'Reactivate'}
                      </Button>
                      <Tooltip title={d.inUse ? 'In use by users, records or categories — deactivate instead.' : ''}>
                        <span>
                          <Button size="small" color="error" disabled={d.inUse} onClick={() => setToDelete(d)}>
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
        <DepartmentFormDialog
          form={form}
          onClose={() => setForm(null)}
          onSaved={() => {
            setForm(null);
            void load();
          }}
        />
      )}

      <ConfirmDialog
        open={toDelete !== null}
        title="Delete department?"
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

function DepartmentFormDialog({ form, onClose, onSaved }: { form: FormState; onClose: () => void; onSaved: () => void }) {
  const editing = form.mode === 'edit' ? form.department : null;
  const [code, setCode] = useState(editing?.code ?? '');
  const [name, setName] = useState(editing?.name ?? '');
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const codeInvalid = !editing && code.length > 0 && !CODE_PATTERN.test(code);
  const canSave = name.trim().length > 0 && (editing !== null || (code.length > 0 && !codeInvalid));

  const save = async () => {
    setSaving(true);
    setError(null);
    try {
      if (editing) {
        await updateDepartment(editing.id, { name: name.trim(), version: editing.version });
      } else {
        await createDepartment({ code, name: name.trim() });
      }
      onSaved();
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to save the department.'));
    } finally {
      setSaving(false);
    }
  };

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>{editing ? 'Edit Department' : 'Create Department'}</DialogTitle>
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
