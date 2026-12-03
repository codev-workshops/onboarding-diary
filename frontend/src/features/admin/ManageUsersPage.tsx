import { useCallback, useEffect, useState } from 'react';
import { Link as RouterLink, useNavigate, useSearchParams } from 'react-router-dom';
import {
  Alert,
  Box,
  CircularProgress,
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
  Typography,
} from '@mui/material';
import { listAdminUsers, listDepartments, type AdminUserItem, type ReferenceItem } from '../../api/adminApi';
import { ReferenceOption } from '../../components/ReferenceOption';
import { extractErrorMessage } from '../../api/client';
import type { AccountStatus, PageResponse, UserRole } from '../../api/types';
import { MultiToggleFilter } from '../../components/MultiToggleFilter';
import { StatusChip } from '../../components/StatusChip';
import { TablePaginationBar } from '../../components/TablePaginationBar';

const ROLE_OPTIONS: { value: UserRole; label: string }[] = [
  { value: 'EMAIL_VERIFICATION', label: 'Email verification' },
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
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const initialRoleParam = searchParams.get('role');
  const initialRoles: UserRole[] =
    initialRoleParam && ROLE_OPTIONS.some((o) => o.value === initialRoleParam)
      ? [initialRoleParam as UserRole]
      : [];

  const [query, setQuery] = useState('');
  const [roles, setRoles] = useState<UserRole[]>(initialRoles);
  const [statuses, setStatuses] = useState<AccountStatus[]>([]);
  const [departmentId, setDepartmentId] = useState('');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);

  const [departments, setDepartments] = useState<ReferenceItem[]>([]);
  const [data, setData] = useState<PageResponse<AdminUserItem> | null>(null);
  const [loading, setLoading] = useState(true);
  const [pageError, setPageError] = useState<string | null>(null);

  useEffect(() => {
    listDepartments(true).then(setDepartments).catch(() => setDepartments([]));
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
    void loadUsers();
  }, [loadUsers]);

  return (
    <Stack spacing={2.5}>
      <Box>
        <Typography variant="h4">Manage Users</Typography>
        <Typography variant="body2" color="text.secondary">
          Find a user and open their account to change role, department, manager, or security settings.
        </Typography>
      </Box>

      {pageError && <Alert severity="error">{pageError}</Alert>}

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
                  <ReferenceOption name={d.name} active={d.active} />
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
              </TableRow>
            </TableHead>
            <TableBody>
              {loading ? (
                <TableRow>
                  <TableCell colSpan={7} align="center" sx={{ py: 4 }}>
                    <CircularProgress size={24} />
                  </TableCell>
                </TableRow>
              ) : !data || data.content.length === 0 ? (
                <TableRow>
                  <TableCell colSpan={7} align="center" sx={{ py: 4 }}>
                    <Typography variant="body2" color="text.secondary">
                      No users match your current filters.
                    </Typography>
                  </TableCell>
                </TableRow>
              ) : (
                data.content.map((u) => (
                  <TableRow
                    key={u.id}
                    hover
                    onClick={() => navigate(`/admin/users/${u.id}`)}
                    sx={{ cursor: 'pointer' }}
                  >
                    <TableCell sx={{ fontWeight: 500 }}>
                      <Link
                        component={RouterLink}
                        to={`/admin/users/${u.id}`}
                        underline="hover"
                        onClick={(e) => e.stopPropagation()}
                      >
                        {u.name}
                      </Link>
                    </TableCell>
                    <TableCell>{u.email}</TableCell>
                    <TableCell>
                      <StatusChip code={u.role} />
                      {u.role === 'EMAIL_VERIFICATION' && u.verificationExpiresAt && (
                        <Typography variant="caption" color="text.secondary" display="block">
                          Expires {new Date(u.verificationExpiresAt).toLocaleString()}
                        </Typography>
                      )}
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

    </Stack>
  );
}
