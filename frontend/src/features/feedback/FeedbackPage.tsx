import { useCallback, useEffect, useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Alert,
  Box,
  Button,
  Chip,
  CircularProgress,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  Link,
  MenuItem,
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
import AddIcon from '@mui/icons-material/Add';
import DownloadIcon from '@mui/icons-material/Download';
import { useAuth } from '../../auth/AuthContext';
import { extractErrorMessage } from '../../api/client';
import {
  createFeedback,
  downloadFeedbackCsv,
  listFeedback,
  type FeedbackItem,
  type FeedbackStatus,
  type FeedbackType,
} from '../../api/feedbackApi';
import {
  listDepartments,
  type ReferenceItem,
  type RecruitOption,
} from '../../api/adminApi';
import { ReferenceOption } from '../../components/ReferenceOption';
import { MultiToggleFilter, type ToggleOption } from '../../components/MultiToggleFilter';
import { TablePaginationBar } from '../../components/TablePaginationBar';
import { RecruitAutocomplete } from '../../components/RecruitAutocomplete';

const STATUS_OPTIONS_RECRUIT: ToggleOption<FeedbackStatus>[] = [
  { value: 'DRAFT', label: 'Draft' },
  { value: 'SUBMITTED', label: 'Submitted' },
  { value: 'CLOSED', label: 'Closed' },
];

const STATUS_OPTIONS_VIEWER: ToggleOption<FeedbackStatus>[] = [
  { value: 'SUBMITTED', label: 'Submitted' },
  { value: 'CLOSED', label: 'Closed' },
];

const TYPE_OPTIONS: ToggleOption<FeedbackType>[] = [
  { value: 'POSITIVE', label: 'Positive' },
  { value: 'SUGGESTION', label: 'Suggestion' },
  { value: 'CONCERN', label: 'Concern' },
];

function getLocalDateString(): string {
  const now = new Date();
  const year = now.getFullYear();
  const month = String(now.getMonth() + 1).padStart(2, '0');
  const day = String(now.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

export function formatFeedbackStatus(status: FeedbackStatus): string {
  switch (status) {
    case 'DRAFT':
      return 'Draft';
    case 'SUBMITTED':
      return 'Submitted';
    case 'CLOSED':
      return 'Closed';
  }
}

export function feedbackStatusColor(status: FeedbackStatus): 'default' | 'info' | 'success' {
  switch (status) {
    case 'DRAFT':
      return 'default';
    case 'SUBMITTED':
      return 'info';
    case 'CLOSED':
      return 'success';
  }
}

export function formatFeedbackType(type: FeedbackType): string {
  switch (type) {
    case 'POSITIVE':
      return 'Positive';
    case 'SUGGESTION':
      return 'Suggestion';
    case 'CONCERN':
      return 'Concern';
  }
}

export function feedbackTypeColor(type: FeedbackType): 'success' | 'info' | 'warning' {
  switch (type) {
    case 'POSITIVE':
      return 'success';
    case 'SUGGESTION':
      return 'info';
    case 'CONCERN':
      return 'warning';
  }
}

export function FeedbackPage() {
  const { user } = useAuth();
  const isRecruit = user?.role === 'RECRUIT';
  const isAdmin = user?.role === 'ADMIN';
  const isViewer = user?.role === 'MANAGER' || user?.role === 'ADMIN';

  const [rows, setRows] = useState<FeedbackItem[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [search, setSearch] = useState('');
  const [statuses, setStatuses] = useState<FeedbackStatus[]>([]);
  const [types, setTypes] = useState<FeedbackType[]>([]);
  const [fromDate, setFromDate] = useState('');
  const [toDate, setToDate] = useState('');
  const [selectedRecruit, setSelectedRecruit] = useState<RecruitOption | null>(null);
  const [departmentId, setDepartmentId] = useState('');

  const [departments, setDepartments] = useState<ReferenceItem[]>([]);
  const [exporting, setExporting] = useState(false);

  const [createOpen, setCreateOpen] = useState(false);
  const [newDate, setNewDate] = useState(getLocalDateString);
  const [newSubject, setNewSubject] = useState('');
  const [newType, setNewType] = useState<FeedbackType>('POSITIVE');
  const [newDetails, setNewDetails] = useState('');
  const [createError, setCreateError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (isAdmin) {
      listDepartments(true)
        .then(setDepartments)
        .catch(() => setDepartments([]));
    }
  }, [isAdmin]);

  const loadFeedback = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await listFeedback({
        page,
        size,
        status: statuses,
        type: types,
        from: fromDate || undefined,
        to: toDate || undefined,
        recruitId: selectedRecruit?.id,
        departmentId: departmentId || undefined,
        q: search,
      });
      setRows(res.content);
      setTotalElements(res.totalElements);
      setTotalPages(res.totalPages);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [page, size, statuses, types, fromDate, toDate, selectedRecruit, departmentId, search]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadFeedback();
    }, 150);
    return () => window.clearTimeout(timer);
  }, [loadFeedback]);

  const handleExport = async () => {
    setExporting(true);
    setError(null);
    try {
      await downloadFeedbackCsv({
        status: statuses,
        type: types,
        from: fromDate || undefined,
        to: toDate || undefined,
        recruitId: selectedRecruit?.id,
        departmentId: departmentId || undefined,
        q: search,
      });
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setExporting(false);
    }
  };

  const openCreateModal = () => {
    setNewDate(getLocalDateString());
    setNewSubject('');
    setNewType('POSITIVE');
    setNewDetails('');
    setCreateError(null);
    setCreateOpen(true);
  };

  const handleCreate = async (initialStatus: 'DRAFT' | 'SUBMITTED') => {
    if (!newDate) {
      setCreateError('Entry date is required.');
      return;
    }
    if (!newSubject.trim()) {
      setCreateError('Feedback subject is required.');
      return;
    }
    if (!newDetails.trim()) {
      setCreateError('Feedback details are required.');
      return;
    }

    setSaving(true);
    setCreateError(null);
    try {
      await createFeedback({
        entryDate: newDate,
        subject: newSubject.trim(),
        type: newType,
        details: newDetails.trim(),
        initialStatus,
      });
      setCreateOpen(false);
      setPage(0);
      await loadFeedback();
    } catch (err) {
      setCreateError(extractErrorMessage(err));
    } finally {
      setSaving(false);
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
            Feedback
          </Typography>
          <Typography variant="body2" color="text.secondary">
            {isRecruit
              ? 'Share constructive onboarding feedback with your manager.'
              : 'Review submitted onboarding feedback across your scope.'}
          </Typography>
        </Box>
        <Stack direction="row" spacing={1}>
          <Button
            variant="outlined"
            size="small"
            startIcon={<DownloadIcon />}
            onClick={() => void handleExport()}
            disabled={exporting}
          >
            {exporting ? 'Exporting...' : 'Export CSV'}
          </Button>
          {isRecruit && (
            <Button
              variant="contained"
              size="small"
              startIcon={<AddIcon />}
              onClick={openCreateModal}
            >
              New Feedback
            </Button>
          )}
        </Stack>
      </Stack>

      <Paper variant="outlined" sx={{ p: 1.5, mb: 2 }}>
        <Stack spacing={1.25}>
          <Stack direction="row" spacing={1} flexWrap="wrap" useFlexGap alignItems="center">
            <TextField
              size="small"
              label={isViewer ? 'Search subject, details, recruit' : 'Search subject or details'}
              value={search}
              onChange={(e) => {
                setSearch(e.target.value);
                setPage(0);
              }}
              sx={{ width: 250 }}
            />
            {isViewer && (
              <RecruitAutocomplete
                value={selectedRecruit}
                departmentId={departmentId || undefined}
                onChange={(val) => {
                  setSelectedRecruit(val);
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
                  setPage(0);
                }}
                sx={{ width: 170 }}
              >
                <MenuItem value="">All Departments</MenuItem>
                {departments.map((d) => (
                  <MenuItem key={d.id} value={d.id}>
                    <ReferenceOption name={d.name} active={d.active} />
                  </MenuItem>
                ))}
              </TextField>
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
          </Stack>

          <Stack direction="row" spacing={2} flexWrap="wrap" useFlexGap alignItems="center">
            <MultiToggleFilter
              label="Type"
              options={TYPE_OPTIONS}
              selected={types}
              onChange={(next) => {
                setTypes(next);
                setPage(0);
              }}
            />
            <MultiToggleFilter
              label="Status"
              options={isRecruit ? STATUS_OPTIONS_RECRUIT : STATUS_OPTIONS_VIEWER}
              selected={statuses}
              onChange={(next) => {
                setStatuses(next);
                setPage(0);
              }}
            />
          </Stack>
        </Stack>
      </Paper>

      {error && (
        <Alert severity="error" sx={{ mb: 2 }}>
          {error}
        </Alert>
      )}

      <Paper variant="outlined">
        <TableContainer>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell sx={{ fontWeight: 700, width: 115 }}>Date</TableCell>
                {isViewer && <TableCell sx={{ fontWeight: 700, width: 180 }}>Recruit</TableCell>}
                <TableCell sx={{ fontWeight: 700 }}>Subject</TableCell>
                <TableCell sx={{ fontWeight: 700, width: 120 }}>Type</TableCell>
                <TableCell sx={{ fontWeight: 700, width: 120 }}>Status</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {loading ? (
                <TableRow>
                  <TableCell colSpan={isViewer ? 5 : 4} align="center" sx={{ py: 4 }}>
                    <CircularProgress size={24} />
                  </TableCell>
                </TableRow>
              ) : rows.length === 0 ? (
                <TableRow>
                  <TableCell colSpan={isViewer ? 5 : 4} align="center" sx={{ py: 4 }}>
                    <Typography variant="body2" color="text.secondary">
                      No onboarding feedback matches the current filters.
                    </Typography>
                  </TableCell>
                </TableRow>
              ) : (
                rows.map((item) => (
                  <TableRow key={item.id} hover>
                    <TableCell>{item.entryDate}</TableCell>
                    {isViewer && (
                      <TableCell>
                        <Typography variant="body2" fontWeight={500}>
                          {item.ownerName}
                        </Typography>
                      </TableCell>
                    )}
                    <TableCell>
                      <Tooltip
                        title={
                          <Box sx={{ whiteSpace: 'pre-wrap', maxWidth: 420 }}>
                            {item.details}
                          </Box>
                        }
                        arrow
                        placement="top-start"
                      >
                        <Link
                          component={RouterLink}
                          to={`/feedback/${item.id}`}
                          underline="hover"
                          fontWeight={600}
                        >
                          {item.subject}
                        </Link>
                      </Tooltip>
                    </TableCell>
                    <TableCell>
                      <Chip
                        size="small"
                        label={formatFeedbackType(item.type)}
                        color={feedbackTypeColor(item.type)}
                        variant="outlined"
                      />
                    </TableCell>
                    <TableCell>
                      <Chip
                        size="small"
                        label={formatFeedbackStatus(item.status)}
                        color={feedbackStatusColor(item.status)}
                      />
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
          onSizeChange={(newSize) => {
            setSize(newSize);
            setPage(0);
          }}
        />
      </Paper>

      <Dialog open={createOpen} onClose={() => !saving && setCreateOpen(false)} fullWidth maxWidth="sm">
        <DialogTitle>New Onboarding Feedback</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            {createError && <Alert severity="error">{createError}</Alert>}
            <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1.5}>
              <TextField
                type="date"
                label="Entry Date"
                value={newDate}
                onChange={(e) => setNewDate(e.target.value)}
                slotProps={{ inputLabel: { shrink: true } }}
                required
                fullWidth
              />
              <TextField
                select
                label="Type"
                value={newType}
                onChange={(e) => setNewType(e.target.value as FeedbackType)}
                required
                fullWidth
              >
                {TYPE_OPTIONS.map((opt) => (
                  <MenuItem key={opt.value} value={opt.value}>
                    {opt.label}
                  </MenuItem>
                ))}
              </TextField>
            </Stack>
            <TextField
              label="Subject"
              value={newSubject}
              onChange={(e) => setNewSubject(e.target.value)}
              inputProps={{ maxLength: 150 }}
              required
              fullWidth
            />
            <TextField
              label="Details"
              value={newDetails}
              onChange={(e) => setNewDetails(e.target.value)}
              multiline
              minRows={4}
              inputProps={{ maxLength: 4000 }}
              required
              fullWidth
            />
          </Stack>
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={() => setCreateOpen(false)} disabled={saving}>
            Cancel
          </Button>
          <Button
            variant="outlined"
            onClick={() => void handleCreate('DRAFT')}
            disabled={saving}
          >
            Save as Draft
          </Button>
          <Button
            variant="contained"
            onClick={() => void handleCreate('SUBMITTED')}
            disabled={saving}
          >
            Submit Feedback
          </Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
