import { useCallback, useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import axios from 'axios';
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
  Typography,
} from '@mui/material';
import {
  disableAdminUser,
  enableAdminUser,
  listAdminUsers,
  listDepartments,
  updateAdminUser,
  type AdminUserItem,
  type ReferenceItem,
} from '../../api/adminApi';
import { extractErrorMessage } from '../../api/client';
import type { AccountStatus, ApiErrorEnvelope, PageResponse, UserRole } from '../../api/types';
import { MultiToggleFilter } from '../../components/MultiToggleFilter';
import { StatusChip } from '../../components/StatusChip';
import { TablePaginationBar } from '../../components/TablePaginationBar';
import { useAuth } from '../../auth/AuthContext';
import { ResetTwoFactorDialog } from './ResetTwoFactorDialog';

const ROLE_OPTIONS: { value: UserRole; label: string }[] = [
  { value: 'PENDING', label: 'Pending' },
  { value: 'RECRUIT', label: 'Recruit' },
  { value: 'MANAGER', label: 'Manager' },
  { value: 'ADMIN', label: 'Admin' },
];

const STATUS_OPTIONS: { value: AccountStatus; label: string }[] = [
  { value: 'ACTIVE', label: 'Active' },
  { value: 'DISABLED', label: 'Disabled' },
];

export function ManageUsersPage() {
  const [searchParams] = useSearchParams();
  const initialRoleParam = searchParams.get('role');
  const initialRoles: UserRole[] =
    initialRoleParam && ['PENDING', 'RECRUIT', 'MANAGER', 'ADMIN'].includes(initialRoleParam)
      ? [initialRoleParam as UserRole]
      : [];

  const [query, setQuery] = useState('');
  const [roles, setRoles] = useState<UserRole[]>(initialRoles);
  const [statuses, setStatuses] = useState<AccountStatus[]>([]);
  const [departmentId, setDepartmentId] = useState('');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);

  const [departments, setDepartments] = useState<ReferenceItem[]>([]);
  const [activeManagers, setActiveManagers] = useState<AdminUserItem[]>([]);
  const [data, setData] = useState<PageResponse<AdminUserItem> | null>(null);
  const [loading, setLoading] = useState(true);
  const [pageError, setPageError] = useState<string | null>(null);

  // Edit User Modal state
  const [editingUser, setEditingUser] = useState<AdminUserItem | null>(null);
  const [editRole, setEditRole] = useState<UserRole>('PENDING');
  const [editDepartmentId, setEditDepartmentId] = useState('');
  const [editManagerId, setEditManagerId] = useState('');
  const [editError, setEditError] = useState<string | null>(null);
  const [editConflict, setEditConflict] = useState(false);
  const [savingEdit, setSavingEdit] = useState(false);

  const { user: currentUser } = useAuth();
  const [resetTarget, setResetTarget] = useState<AdminUserItem | null>(null);
  const [resetNotice, setResetNotice] = useState<string | null>(null);

  // Disable User / Handover Modal state
  const [disablingUser, setDisablingUser] = useState<AdminUserItem | null>(null);
  const [replacementManagerId, setReplacementManagerId] = useState('');
  const [disableError, setDisableError] = useState<string | null>(null);
  const [submittingDisable, setSubmittingDisable] = useState(false);

  const loadDepartments = useCallback(async () => {
    try {
      const depts = await listDepartments();
      setDepartments(depts);
    } catch {
      // Errors surfaced on main table load
    }
  }, []);

  const loadManagersForDepartment = useCallback(async (deptId: string | null | undefined) => {
    if (!deptId) {
      setActiveManagers([]);
      return;
    }
    try {
      const collected: AdminUserItem[] = [];
      let nextPage = 0;
      let isLast = false;
      while (!isLast) {
        const res = await listAdminUsers({
          role: ['MANAGER'],
          status: ['ACTIVE'],
          department_id: deptId,
          page: nextPage,
          size: 100,
        });
        collected.push(...res.content);
        isLast = res.last;
        nextPage += 1;
      }
      setActiveManagers(collected);
    } catch {
      setActiveManagers([]);
    }
  }, []);

  const loadUsers = useCallback(async () => {
    setLoading(true);
    setPageError(null);
    try {
      const res = await listAdminUsers({
        q: query,
        role: roles,
        status: statuses,
        department_id: departmentId || undefined,
        page,
        size,
      });
      setData(res);
    } catch (err) {
      setPageError(extractErrorMessage(err, 'Failed to load users.'));
    } finally {
      setLoading(false);
    }
  }, [query, roles, statuses, departmentId, page, size]);

  useEffect(() => {
    void loadDepartments();
  }, [loadDepartments]);

  useEffect(() => {
    void loadUsers();
  }, [loadUsers]);

  const openEdit = (user: AdminUserItem) => {
    setEditingUser(user);
    setEditRole(user.role);
    setEditDepartmentId(user.departmentId ?? '');
    setEditManagerId(user.managerId ?? '');
    setEditError(null);
    setEditConflict(false);
    void loadManagersForDepartment(user.departmentId);
  };

  const eligibleManagersForEdit = activeManagers.filter(
    (m) => m.departmentId === editDepartmentId && m.id !== editingUser?.id,
  );

  const handleSaveEdit = async () => {
    if (!editingUser) return;
    if ((editRole === 'RECRUIT' || editRole === 'MANAGER') && !editDepartmentId) {
      setEditError('A department is required for Recruit and Manager accounts.');
      return;
    }
    setSavingEdit(true);
    setEditError(null);
    setEditConflict(false);
    try {
      await updateAdminUser(editingUser.id, {
        role: editRole,
        departmentId: editDepartmentId || null,
        managerId: editRole === 'RECRUIT' && editManagerId ? editManagerId : null,
        version: editingUser.version,
      });
      setEditingUser(null);
      await loadUsers();
    } catch (err) {
      if (
        axios.isAxiosError<ApiErrorEnvelope>(err) &&
        err.response?.data?.error?.code === 'OPTIMISTIC_LOCK_CONFLICT'
      ) {
        setEditConflict(true);
      }
      setEditError(extractErrorMessage(err, 'Failed to update user.'));
    } finally {
      setSavingEdit(false);
    }
  };

  const openDisable = (user: AdminUserItem) => {
    setDisablingUser(user);
    setReplacementManagerId('');
    setDisableError(null);
    if (user.role === 'MANAGER' && user.activeReportCount > 0) {
      void loadManagersForDepartment(user.departmentId);
    }
  };

  const eligibleReplacements = activeManagers.filter(
    (m) => m.departmentId === disablingUser?.departmentId && m.id !== disablingUser?.id,
  );

  const handleConfirmDisable = async () => {
    if (!disablingUser) return;
    if (
      disablingUser.role === 'MANAGER' &&
      disablingUser.activeReportCount > 0 &&
      !replacementManagerId
    ) {
      setDisableError('Please select a replacement manager from the same department.');
      return;
    }
    setSubmittingDisable(true);
    setDisableError(null);
    try {
      await disableAdminUser(disablingUser.id, {
        version: disablingUser.version,
        replacementManagerId: replacementManagerId || null,
      });
      setDisablingUser(null);
      await loadUsers();
    } catch (err) {
      setDisableError(extractErrorMessage(err, 'Failed to disable user.'));
    } finally {
      setSubmittingDisable(false);
    }
  };

  const handleEnable = async (user: AdminUserItem) => {
    setPageError(null);
    try {
      await enableAdminUser(user.id, { version: user.version });
      await loadUsers();
    } catch (err) {
      setPageError(extractErrorMessage(err, 'Failed to enable user.'));
    }
  };

  return (
    <Stack spacing={2.5}>
      <Box>
        <Typography variant="h4">Manage Users</Typography>
        <Typography variant="body2" color="text.secondary">
          Assign roles, departments, and managers, and manage active or disabled accounts.
        </Typography>
      </Box>

      {pageError && <Alert severity="error">{pageError}</Alert>}
      {resetNotice && (
        <Alert severity="success" onClose={() => setResetNotice(null)}>
          {resetNotice}
        </Alert>
      )}

      <Paper sx={{ p: 2 }}>
        <Box sx={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: 1.25 }}>
          <TextField
            size="small"
            placeholder="Search name or email..."
            value={query}
            onChange={(e) => {
              setQuery(e.target.value);
              setPage(0);
            }}
            sx={{ minWidth: 220 }}
            aria-label="Search users"
          />

          <MultiToggleFilter
            label="Role"
            options={ROLE_OPTIONS}
            selected={roles}
            onChange={(next) => {
              setRoles(next);
              setPage(0);
            }}
          />

          <MultiToggleFilter
            label="Status"
            options={STATUS_OPTIONS}
            selected={statuses}
            onChange={(next) => {
              setStatuses(next);
              setPage(0);
            }}
          />

          <FormControl size="small" sx={{ minWidth: 160 }}>
            <InputLabel id="dept-filter-label">Department</InputLabel>
            <Select
              labelId="dept-filter-label"
              label="Department"
              value={departmentId}
              onChange={(e) => {
                setDepartmentId(e.target.value);
                setPage(0);
              }}
            >
              <MenuItem value="">All Departments</MenuItem>
              {departments.map((d) => (
                <MenuItem key={d.id} value={d.id}>
                  {d.name}
                </MenuItem>
              ))}
            </Select>
          </FormControl>
        </Box>
      </Paper>

      <Paper>
        <TableContainer>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Name</TableCell>
                <TableCell>Email</TableCell>
                <TableCell>Role</TableCell>
                <TableCell>Status</TableCell>
                <TableCell>Department</TableCell>
                <TableCell>Manager</TableCell>
                <TableCell>2FA</TableCell>
                <TableCell align="right">Actions</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {loading ? (
                <TableRow>
                  <TableCell colSpan={8} align="center" sx={{ py: 4 }}>
                    <CircularProgress size={24} />
                  </TableCell>
                </TableRow>
              ) : !data || data.content.length === 0 ? (
                <TableRow>
                  <TableCell colSpan={8} align="center" sx={{ py: 4 }}>
                    <Typography variant="body2" color="text.secondary">
                      No users match your current filters.
                    </Typography>
                  </TableCell>
                </TableRow>
              ) : (
                data.content.map((u) => (
                  <TableRow key={u.id} hover>
                    <TableCell sx={{ fontWeight: 500 }}>{u.name}</TableCell>
                    <TableCell>{u.email}</TableCell>
                    <TableCell>
                      <StatusChip code={u.role} />
                    </TableCell>
                    <TableCell>
                      <StatusChip code={u.accountStatus} />
                    </TableCell>
                    <TableCell>{u.departmentName ?? '—'}</TableCell>
                    <TableCell>{u.managerName ?? '—'}</TableCell>
                    <TableCell>
                      <Typography variant="body2" color={u.twoFactorEnrolled ? 'success.main' : 'text.secondary'}>
                        {u.twoFactorEnrolled ? 'Enrolled' : 'Not enrolled'}
                      </Typography>
                    </TableCell>
                    <TableCell align="right">
                      <Stack direction="row" spacing={1} justifyContent="flex-end">
                        <Button size="small" variant="outlined" onClick={() => openEdit(u)}>
                          Edit
                        </Button>
                        {u.twoFactorEnrolled && u.id !== currentUser?.id && (
                          <Button size="small" variant="outlined" color="warning" onClick={() => setResetTarget(u)}>
                            Reset 2FA
                          </Button>
                        )}
                        {u.accountStatus === 'ACTIVE' ? (
                          <Button
                            size="small"
                            variant="outlined"
                            color="error"
                            onClick={() => openDisable(u)}
                          >
                            Disable
                          </Button>
                        ) : (
                          <Button
                            size="small"
                            variant="outlined"
                            color="success"
                            onClick={() => void handleEnable(u)}
                          >
                            Enable
                          </Button>
                        )}
                      </Stack>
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
            onSizeChange={(nextSize) => {
              setSize(nextSize);
              setPage(0);
            }}
          />
        )}
      </Paper>

      {/* Edit User Modal */}
      <Dialog open={Boolean(editingUser)} onClose={() => setEditingUser(null)} maxWidth="xs" fullWidth>
        <DialogTitle>Edit User — {editingUser?.name}</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            {editError && (
              <Alert
                severity={editConflict ? 'warning' : 'error'}
                action={
                  editConflict ? (
                    <Button
                      color="inherit"
                      size="small"
                      onClick={() => {
                        setEditingUser(null);
                        void loadUsers();
                      }}
                    >
                      Reload Latest
                    </Button>
                  ) : undefined
                }
              >
                {editError}
              </Alert>
            )}

            <FormControl fullWidth size="small">
              <InputLabel id="edit-role-label">Role</InputLabel>
              <Select
                labelId="edit-role-label"
                label="Role"
                value={editRole}
                onChange={(e) => {
                  const next = e.target.value as UserRole;
                  setEditRole(next);
                  if (next !== 'RECRUIT') setEditManagerId('');
                }}
              >
                {ROLE_OPTIONS.map((opt) => (
                  <MenuItem key={opt.value} value={opt.value}>
                    {opt.label}
                  </MenuItem>
                ))}
              </Select>
            </FormControl>

            <FormControl fullWidth size="small">
              <InputLabel id="edit-dept-label">Department</InputLabel>
              <Select
                labelId="edit-dept-label"
                label="Department"
                value={editDepartmentId}
                onChange={(e) => {
                  const nextDept = e.target.value;
                  setEditDepartmentId(nextDept);
                  setEditManagerId('');
                  void loadManagersForDepartment(nextDept);
                }}
              >
                <MenuItem value="">None</MenuItem>
                {departments.map((d) => (
                  <MenuItem key={d.id} value={d.id}>
                    {d.name}
                  </MenuItem>
                ))}
              </Select>
            </FormControl>

            {editRole === 'RECRUIT' && (
              <FormControl fullWidth size="small">
                <InputLabel id="edit-mgr-label">Manager</InputLabel>
                <Select
                  labelId="edit-mgr-label"
                  label="Manager"
                  value={editManagerId}
                  onChange={(e) => setEditManagerId(e.target.value)}
                >
                  <MenuItem value="">Auto-assign (least reports)</MenuItem>
                  {eligibleManagersForEdit.map((m) => (
                    <MenuItem key={m.id} value={m.id}>
                      {m.name} ({m.activeReportCount} reports)
                    </MenuItem>
                  ))}
                </Select>
              </FormControl>
            )}
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setEditingUser(null)} disabled={savingEdit}>
            Cancel
          </Button>
          <Button variant="contained" onClick={() => void handleSaveEdit()} disabled={savingEdit}>
            {savingEdit ? 'Saving...' : 'Save Changes'}
          </Button>
        </DialogActions>
      </Dialog>

      {/* Disable User / Manager Handover Modal */}
      <Dialog open={Boolean(disablingUser)} onClose={() => setDisablingUser(null)} maxWidth="xs" fullWidth>
        <DialogTitle>Disable Account — {disablingUser?.name}</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            {disableError && <Alert severity="error">{disableError}</Alert>}

            <Typography variant="body2" color="text.secondary">
              Disabling this account immediately revokes all active sessions and prevents sign-in.
            </Typography>

            {disablingUser?.role === 'MANAGER' && disablingUser.activeReportCount > 0 && (
              <>
                <Alert severity="warning">
                  This manager currently has <strong>{disablingUser.activeReportCount}</strong>{' '}
                  active recruit(s). Select a same-department replacement manager for atomic
                  handover of active recruits and open diary entries.
                </Alert>
                <FormControl fullWidth size="small">
                  <InputLabel id="replacement-mgr-label">Replacement Manager</InputLabel>
                  <Select
                    labelId="replacement-mgr-label"
                    label="Replacement Manager"
                    value={replacementManagerId}
                    onChange={(e) => setReplacementManagerId(e.target.value)}
                  >
                    {eligibleReplacements.map((m) => (
                      <MenuItem key={m.id} value={m.id}>
                        {m.name} ({m.activeReportCount} reports)
                      </MenuItem>
                    ))}
                  </Select>
                </FormControl>
              </>
            )}
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setDisablingUser(null)} disabled={submittingDisable}>
            Cancel
          </Button>
          <Button
            variant="contained"
            color="error"
            onClick={() => void handleConfirmDisable()}
            disabled={submittingDisable}
          >
            {submittingDisable ? 'Disabling...' : 'Confirm Disable'}
          </Button>
        </DialogActions>
      </Dialog>
      <ResetTwoFactorDialog
        target={resetTarget}
        onClose={() => setResetTarget(null)}
        onDone={(name) => {
          setResetTarget(null);
          setResetNotice(`Two-factor authentication was reset for ${name}. They have been signed out everywhere.`);
          void loadUsers();
        }}
      />
    </Stack>
  );
}
