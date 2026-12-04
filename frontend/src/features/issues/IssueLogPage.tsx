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
  createIssue,
  downloadIssuesCsv,
  listIssues,
  type IssueItem,
  type IssueSeverity,
  type IssueStatus,
} from '../../api/issuesApi';
import {
  listDepartments,
  type ReferenceItem,
  type RecruitOption,
} from '../../api/adminApi';
import { ReferenceOption } from '../../components/ReferenceOption';
import { MultiToggleFilter, type ToggleOption } from '../../components/MultiToggleFilter';
import { TablePaginationBar } from '../../components/TablePaginationBar';
import { RecruitAutocomplete } from '../../components/RecruitAutocomplete';
import { TagEditor } from '../../components/TagEditor';
import { TagFilter } from '../../components/TagFilter';
import type { TagMatchMode } from '../../api/tagsApi';

const STATUS_OPTIONS_RECRUIT: ToggleOption<IssueStatus>[] = [
  { value: 'DRAFT', label: 'Draft' },
  { value: 'OPEN', label: 'Open' },
  { value: 'IN_PROGRESS', label: 'In Progress' },
  { value: 'RESOLVED', label: 'Resolved' },
];

const STATUS_OPTIONS_VIEWER: ToggleOption<IssueStatus>[] = [
  { value: 'OPEN', label: 'Open' },
  { value: 'IN_PROGRESS', label: 'In Progress' },
  { value: 'RESOLVED', label: 'Resolved' },
];

const SEVERITY_OPTIONS: ToggleOption<IssueSeverity>[] = [
  { value: 'LOW', label: 'Low' },
  { value: 'MEDIUM', label: 'Medium' },
  { value: 'HIGH', label: 'High' },
  { value: 'CRITICAL', label: 'Critical' },
];

function getLocalDateString(): string {
  const now = new Date();
  const year = now.getFullYear();
  const month = String(now.getMonth() + 1).padStart(2, '0');
  const day = String(now.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

export function formatIssueStatus(status: IssueStatus): string {
  switch (status) {
    case 'DRAFT':
      return 'Draft';
    case 'OPEN':
      return 'Open';
    case 'IN_PROGRESS':
      return 'In Progress';
    case 'RESOLVED':
      return 'Resolved';
  }
}

export function issueStatusColor(status: IssueStatus): 'default' | 'error' | 'warning' | 'success' {
  switch (status) {
    case 'DRAFT':
      return 'default';
    case 'OPEN':
      return 'error';
    case 'IN_PROGRESS':
      return 'warning';
    case 'RESOLVED':
      return 'success';
  }
}

export function formatIssueSeverity(severity: IssueSeverity): string {
  switch (severity) {
    case 'LOW':
      return 'Low';
    case 'MEDIUM':
      return 'Medium';
    case 'HIGH':
      return 'High';
    case 'CRITICAL':
      return 'Critical';
  }
}

export function issueSeverityColor(severity: IssueSeverity): 'default' | 'info' | 'warning' | 'error' {
  switch (severity) {
    case 'LOW':
      return 'default';
    case 'MEDIUM':
      return 'info';
    case 'HIGH':
      return 'warning';
    case 'CRITICAL':
      return 'error';
  }
}

export function IssueLogPage() {
  const { user } = useAuth();
  const isRecruit = user?.role === 'RECRUIT';
  const isAdmin = user?.role === 'ADMIN';
  const isViewer = user?.role === 'MANAGER' || user?.role === 'ADMIN';

  const [rows, setRows] = useState<IssueItem[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [search, setSearch] = useState('');
  const [statuses, setStatuses] = useState<IssueStatus[]>([]);
  const [severities, setSeverities] = useState<IssueSeverity[]>([]);
  const [fromDate, setFromDate] = useState('');
  const [toDate, setToDate] = useState('');
  const [selectedRecruit, setSelectedRecruit] = useState<RecruitOption | null>(null);
  const [departmentId, setDepartmentId] = useState('');

  const [departments, setDepartments] = useState<ReferenceItem[]>([]);
  const [exporting, setExporting] = useState(false);

  const [createOpen, setCreateOpen] = useState(false);
  const [newDate, setNewDate] = useState(getLocalDateString);
  const [newTitle, setNewTitle] = useState('');
  const [newDescription, setNewDescription] = useState('');
  const [newSeverity, setNewSeverity] = useState<IssueSeverity>('MEDIUM');
  const [newTags, setNewTags] = useState<string[]>([]);
  const [newTagsError, setNewTagsError] = useState<string | null>(null);
  const [filterTags, setFilterTags] = useState<string[]>([]);
  const [tagMatch, setTagMatch] = useState<TagMatchMode>('ANY');
  const [createError, setCreateError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (isAdmin) {
      listDepartments(true)
        .then(setDepartments)
        .catch(() => setDepartments([]));
    }
  }, [isAdmin]);

  const loadIssues = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await listIssues({
        page,
        size,
        status: statuses,
        severity: severities,
        from: fromDate || undefined,
        to: toDate || undefined,
        recruitId: selectedRecruit?.id,
        departmentId: departmentId || undefined,
        q: search,
        tags: filterTags.length > 0 ? filterTags : undefined,
        tagMatch: filterTags.length > 1 ? tagMatch : undefined,
      });
      setRows(res.content);
      setTotalElements(res.totalElements);
      setTotalPages(res.totalPages);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [page, size, statuses, severities, fromDate, toDate, selectedRecruit, departmentId, search, filterTags, tagMatch]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadIssues();
    }, 150);
    return () => window.clearTimeout(timer);
  }, [loadIssues]);

  const handleExport = async () => {
    setExporting(true);
    setError(null);
    try {
      await downloadIssuesCsv({
        status: statuses,
        severity: severities,
        from: fromDate || undefined,
        to: toDate || undefined,
        recruitId: selectedRecruit?.id,
        departmentId: departmentId || undefined,
        q: search,
        tags: filterTags.length > 0 ? filterTags : undefined,
        tagMatch: filterTags.length > 1 ? tagMatch : undefined,
      });
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setExporting(false);
    }
  };

  const openCreateModal = () => {
    setNewDate(getLocalDateString());
    setNewTitle('');
    setNewDescription('');
    setNewSeverity('MEDIUM');
    setNewTags([]);
    setNewTagsError(null);
    setCreateError(null);
    setCreateOpen(true);
  };

  const handleCreate = async (initialStatus: 'DRAFT' | 'OPEN') => {
    if (!newDate) {
      setCreateError('Entry date is required.');
      return;
    }
    if (!newTitle.trim()) {
      setCreateError('Issue title is required.');
      return;
    }
    if (!newDescription.trim()) {
      setCreateError('Issue description is required.');
      return;
    }

    if (newTagsError) {
      setCreateError(newTagsError);
      return;
    }

    setSaving(true);
    setCreateError(null);
    try {
      await createIssue({
        entryDate: newDate,
        title: newTitle.trim(),
        description: newDescription.trim(),
        severity: newSeverity,
        initialStatus,
        ...(newTags.length > 0 ? { tags: newTags } : {}),
      });
      setCreateOpen(false);
      setPage(0);
      await loadIssues();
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
            Issue Log
          </Typography>
          <Typography variant="body2" color="text.secondary">
            {isRecruit
              ? 'Report onboarding blockers, track progress, and record resolution notes.'
              : 'Review published onboarding issues across your scope.'}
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
              Report Issue
            </Button>
          )}
        </Stack>
      </Stack>

      <Paper variant="outlined" sx={{ p: 1.5, mb: 2 }}>
        <Stack spacing={1.25}>
          <Stack direction="row" spacing={1} flexWrap="wrap" useFlexGap alignItems="center">
            <TextField
              size="small"
              label={isViewer ? 'Search title, description, recruit' : 'Search title or description'}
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
              label="Status"
              options={isRecruit ? STATUS_OPTIONS_RECRUIT : STATUS_OPTIONS_VIEWER}
              selected={statuses}
              onChange={(next) => {
                setStatuses(next);
                setPage(0);
              }}
            />
            <MultiToggleFilter
              label="Severity"
              options={SEVERITY_OPTIONS}
              selected={severities}
              onChange={(next) => {
                setSeverities(next);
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
                <TableCell sx={{ fontWeight: 700 }}>Title</TableCell>
                <TableCell sx={{ fontWeight: 700, width: 110 }}>Severity</TableCell>
                <TableCell sx={{ fontWeight: 700, width: 125 }}>Status</TableCell>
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
                      No onboarding issues match the current filters.
                    </Typography>
                  </TableCell>
                </TableRow>
              ) : (
                rows.map((issue) => (
                  <TableRow key={issue.id} hover>
                    <TableCell>{issue.entryDate}</TableCell>
                    {isViewer && (
                      <TableCell>
                        <Typography variant="body2" fontWeight={500}>
                          {issue.ownerName}
                        </Typography>
                      </TableCell>
                    )}
                    <TableCell>
                      <Tooltip
                        title={
                          <Box sx={{ whiteSpace: 'pre-wrap', maxWidth: 420 }}>
                            <Typography variant="caption" fontWeight={700} display="block">
                              Description
                            </Typography>
                            <Typography variant="caption" display="block">
                              {issue.description}
                            </Typography>
                            {issue.resolutionNotes && (
                              <>
                                <Typography variant="caption" fontWeight={700} display="block" sx={{ mt: 0.75 }}>
                                  Resolution Notes
                                </Typography>
                                <Typography variant="caption" display="block">
                                  {issue.resolutionNotes}
                                </Typography>
                              </>
                            )}
                          </Box>
                        }
                        arrow
                        placement="top-start"
                      >
                        <Link
                          component={RouterLink}
                          to={`/issues/${issue.id}`}
                          underline="hover"
                          fontWeight={600}
                        >
                          {issue.title}
                        </Link>
                      </Tooltip>
                      {issue.tags && issue.tags.length > 0 && (
                        <Stack direction="row" spacing={0.5} flexWrap="wrap" useFlexGap sx={{ mt: 0.5 }}>
                          {issue.tags.map((t) => (
                            <Chip key={t} label={t} size="small" variant="outlined" />
                          ))}
                        </Stack>
                      )}
                    </TableCell>
                    <TableCell>
                      <Chip
                        size="small"
                        label={formatIssueSeverity(issue.severity)}
                        color={issueSeverityColor(issue.severity)}
                        variant="outlined"
                      />
                    </TableCell>
                    <TableCell>
                      <Chip
                        size="small"
                        label={formatIssueStatus(issue.status)}
                        color={issueStatusColor(issue.status)}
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
        <DialogTitle>Report Onboarding Issue</DialogTitle>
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
                label="Severity"
                value={newSeverity}
                onChange={(e) => setNewSeverity(e.target.value as IssueSeverity)}
                required
                fullWidth
              >
                {SEVERITY_OPTIONS.map((opt) => (
                  <MenuItem key={opt.value} value={opt.value}>
                    {opt.label}
                  </MenuItem>
                ))}
              </TextField>
            </Stack>
            <TextField
              label="Title"
              value={newTitle}
              onChange={(e) => setNewTitle(e.target.value)}
              inputProps={{ maxLength: 200 }}
              required
              fullWidth
            />
            <TagEditor value={newTags} onChange={setNewTags} onErrorChange={setNewTagsError} />
            <TextField
              label="Description"
              value={newDescription}
              onChange={(e) => setNewDescription(e.target.value)}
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
            onClick={() => void handleCreate('OPEN')}
            disabled={saving}
          >
            Publish to Open
          </Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
