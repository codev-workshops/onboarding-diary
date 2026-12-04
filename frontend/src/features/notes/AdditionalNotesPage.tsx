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
  createNote,
  downloadNotesCsv,
  listNotes,
  validateTags,
  type NoteItem,
  type NoteStatus,
} from '../../api/notesApi';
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

const STATUS_OPTIONS_RECRUIT: ToggleOption<NoteStatus>[] = [
  { value: 'PRIVATE', label: 'Private' },
  { value: 'SHARED_WITH_MANAGER', label: 'Shared' },
  { value: 'CLOSED', label: 'Closed' },
];

const STATUS_OPTIONS_VIEWER: ToggleOption<NoteStatus>[] = [
  { value: 'SHARED_WITH_MANAGER', label: 'Shared' },
  { value: 'CLOSED', label: 'Closed' },
];

function getLocalDateString(): string {
  const now = new Date();
  const year = now.getFullYear();
  const month = String(now.getMonth() + 1).padStart(2, '0');
  const day = String(now.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

export function formatNoteStatus(status: NoteStatus): string {
  switch (status) {
    case 'PRIVATE':
      return 'Private';
    case 'SHARED_WITH_MANAGER':
      return 'Shared';
    case 'CLOSED':
      return 'Closed';
  }
}

export function noteStatusColor(status: NoteStatus): 'default' | 'info' | 'success' {
  switch (status) {
    case 'PRIVATE':
      return 'default';
    case 'SHARED_WITH_MANAGER':
      return 'info';
    case 'CLOSED':
      return 'success';
  }
}

export function AdditionalNotesPage() {
  const { user } = useAuth();
  const isRecruit = user?.role === 'RECRUIT';
  const isAdmin = user?.role === 'ADMIN';
  const isViewer = user?.role === 'MANAGER' || user?.role === 'ADMIN';

  const [rows, setRows] = useState<NoteItem[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [search, setSearch] = useState('');
  const [filterTags, setFilterTags] = useState<string[]>([]);
  const [tagMatch, setTagMatch] = useState<TagMatchMode>('ANY');
  const [statuses, setStatuses] = useState<NoteStatus[]>([]);
  const [fromDate, setFromDate] = useState('');
  const [toDate, setToDate] = useState('');
  const [selectedRecruit, setSelectedRecruit] = useState<RecruitOption | null>(null);
  const [departmentId, setDepartmentId] = useState('');

  const [departments, setDepartments] = useState<ReferenceItem[]>([]);
  const [exporting, setExporting] = useState(false);

  const [createOpen, setCreateOpen] = useState(false);
  const [newDate, setNewDate] = useState(getLocalDateString);
  const [newTitle, setNewTitle] = useState('');
  const [newContent, setNewContent] = useState('');
  const [newTags, setNewTags] = useState<string[]>([]);
  const [newTagsError, setNewTagsError] = useState<string | null>(null);
  const [createError, setCreateError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (isAdmin) {
      listDepartments(true)
        .then(setDepartments)
        .catch(() => setDepartments([]));
    }
  }, [isAdmin]);

  const loadNotes = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await listNotes({
        page,
        size,
        status: statuses,
        tags: filterTags.length > 0 ? filterTags : undefined,
        tagMatch: filterTags.length > 1 ? tagMatch : undefined,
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
  }, [page, size, statuses, filterTags, tagMatch, fromDate, toDate, selectedRecruit, departmentId, search]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadNotes();
    }, 150);
    return () => window.clearTimeout(timer);
  }, [loadNotes]);

  const handleExport = async () => {
    setExporting(true);
    setError(null);
    try {
      await downloadNotesCsv({
        status: statuses,
        tags: filterTags.length > 0 ? filterTags : undefined,
        tagMatch: filterTags.length > 1 ? tagMatch : undefined,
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
    setNewTitle('');
    setNewContent('');
    setNewTags([]);
    setNewTagsError(null);
    setCreateError(null);
    setCreateOpen(true);
  };

  const handleCreate = async () => {
    if (!newDate) {
      setCreateError('Entry date is required.');
      return;
    }
    if (!newTitle.trim()) {
      setCreateError('Note title is required.');
      return;
    }
    if (!newContent.trim()) {
      setCreateError('Note content is required.');
      return;
    }
    const tags = newTags;
    const tagError = newTagsError ?? validateTags(tags);
    if (tagError) {
      setCreateError(tagError);
      return;
    }

    setSaving(true);
    setCreateError(null);
    try {
      await createNote({
        entryDate: newDate,
        title: newTitle.trim(),
        content: newContent.trim(),
        tags,
      });
      setCreateOpen(false);
      setPage(0);
      await loadNotes();
    } catch (err) {
      setCreateError(extractErrorMessage(err));
    } finally {
      setSaving(false);
    }
  };

  const colCount = isViewer ? 5 : 4;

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
            Additional Notes
          </Typography>
          <Typography variant="body2" color="text.secondary">
            {isRecruit
              ? 'Keep private onboarding notes and share them with your manager when ready.'
              : 'Review notes recruits have shared with their manager.'}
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
              New Note
            </Button>
          )}
        </Stack>
      </Stack>

      <Paper variant="outlined" sx={{ p: 1.5, mb: 2 }}>
        <Stack spacing={1.25}>
          <Stack direction="row" spacing={1} flexWrap="wrap" useFlexGap alignItems="center">
            <TextField
              size="small"
              label={isViewer ? 'Search title, content, recruit' : 'Search title or content'}
              value={search}
              onChange={(e) => {
                setSearch(e.target.value);
                setPage(0);
              }}
              sx={{ width: 250 }}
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
                <TableCell sx={{ fontWeight: 700, width: 240 }}>Tags</TableCell>
                <TableCell sx={{ fontWeight: 700, width: 110 }}>Status</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {loading ? (
                <TableRow>
                  <TableCell colSpan={colCount} align="center" sx={{ py: 4 }}>
                    <CircularProgress size={24} />
                  </TableCell>
                </TableRow>
              ) : rows.length === 0 ? (
                <TableRow>
                  <TableCell colSpan={colCount} align="center" sx={{ py: 4 }}>
                    <Typography variant="body2" color="text.secondary">
                      No notes match the current filters.
                    </Typography>
                  </TableCell>
                </TableRow>
              ) : (
                rows.map((note) => (
                  <TableRow key={note.id} hover>
                    <TableCell>{note.entryDate}</TableCell>
                    {isViewer && (
                      <TableCell>
                        <Typography variant="body2" fontWeight={500}>
                          {note.ownerName}
                        </Typography>
                      </TableCell>
                    )}
                    <TableCell>
                      <Tooltip
                        title={
                          <Box sx={{ whiteSpace: 'pre-wrap', maxWidth: 420 }}>
                            {note.content}
                          </Box>
                        }
                        arrow
                        placement="top-start"
                      >
                        <Link
                          component={RouterLink}
                          to={`/notes/${note.id}`}
                          underline="hover"
                          fontWeight={600}
                        >
                          {note.title}
                        </Link>
                      </Tooltip>
                    </TableCell>
                    <TableCell>
                      <Stack direction="row" spacing={0.5} flexWrap="wrap" useFlexGap>
                        {note.tags.map((t) => (
                          <Chip key={t} size="small" label={t} variant="outlined" />
                        ))}
                      </Stack>
                    </TableCell>
                    <TableCell>
                      <Chip
                        size="small"
                        label={formatNoteStatus(note.status)}
                        color={noteStatusColor(note.status)}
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
        <DialogTitle>New Private Note</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            {createError && <Alert severity="error">{createError}</Alert>}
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
              label="Title"
              value={newTitle}
              onChange={(e) => setNewTitle(e.target.value)}
              inputProps={{ maxLength: 150 }}
              required
              fullWidth
            />
            <TextField
              label="Content"
              value={newContent}
              onChange={(e) => setNewContent(e.target.value)}
              multiline
              minRows={4}
              inputProps={{ maxLength: 10000 }}
              required
              fullWidth
            />
            <TagEditor value={newTags} onChange={setNewTags} onErrorChange={setNewTagsError} />
          </Stack>
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={() => setCreateOpen(false)} disabled={saving}>
            Cancel
          </Button>
          <Button variant="contained" onClick={() => void handleCreate()} disabled={saving}>
            Save Private Note
          </Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
