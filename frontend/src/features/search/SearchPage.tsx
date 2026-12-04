import { useEffect, useMemo, useState, type FormEvent } from 'react';
import { Link as RouterLink, useSearchParams } from 'react-router-dom';
import {
  Alert,
  Box,
  Button,
  Chip,
  CircularProgress,
  InputAdornment,
  Link,
  MenuItem,
  Pagination,
  Paper,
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
  Typography,
} from '@mui/material';
import SearchIcon from '@mui/icons-material/Search';
import { useAuth } from '../../auth/AuthContext';
import { listDepartments, listRecruits, type RecruitOption, type ReferenceItem } from '../../api/adminApi';
import { extractErrorMessage } from '../../api/client';
import { searchRecords, type SearchGroup, type SearchResponse, type SearchType } from '../../api/searchApi';
import type { TagMatchMode } from '../../api/tagsApi';
import { RecruitAutocomplete } from '../../components/RecruitAutocomplete';
import { ReferenceOption } from '../../components/ReferenceOption';
import { StatusChip } from '../../components/StatusChip';
import { TagFilter } from '../../components/TagFilter';

const GROUP_META: Record<Exclude<SearchType, 'ALL'>, { label: string; path: string }> = {
  TASK: { label: 'Tasks', path: '/tasks' },
  ISSUE: { label: 'Issues', path: '/issues' },
  FEEDBACK: { label: 'Feedback', path: '/feedback' },
  NOTE: { label: 'Notes', path: '/notes' },
};

function parseTagsParam(raw: string | null): string[] {
  if (!raw) return [];
  return raw
    .split(',')
    .map((t) => t.trim().toLowerCase())
    .filter(Boolean);
}

function parseTypeParam(raw: string | null): SearchType {
  const upper = raw?.trim().toUpperCase();
  if (upper === 'TASK' || upper === 'ISSUE' || upper === 'FEEDBACK' || upper === 'NOTE') {
    return upper;
  }
  return 'ALL';
}

export function SearchPage() {
  const { user } = useAuth();
  const isAdmin = user?.role === 'ADMIN';
  const isViewer = user?.role === 'MANAGER' || isAdmin;
  const [searchParams, setSearchParams] = useSearchParams();

  const appliedQuery = searchParams.get('q') ?? '';
  const appliedType = parseTypeParam(searchParams.get('type'));
  const appliedTags = useMemo(() => parseTagsParam(searchParams.get('tags')), [searchParams]);
  const appliedTagMatch: TagMatchMode = searchParams.get('tag_match')?.toUpperCase() === 'ALL' ? 'ALL' : 'ANY';
  const appliedRecruitId = searchParams.get('recruit_id') ?? '';
  const appliedDepartmentId = isAdmin ? (searchParams.get('department_id') ?? '') : '';
  const appliedPage = Math.max(0, Number(searchParams.get('page') ?? '0') || 0);

  const [queryInput, setQueryInput] = useState(appliedQuery);
  const [shortHint, setShortHint] = useState<string | null>(null);
  const [departments, setDepartments] = useState<ReferenceItem[]>([]);
  const [selectedRecruit, setSelectedRecruit] = useState<RecruitOption | null>(null);

  const [result, setResult] = useState<SearchResponse | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    setQueryInput(appliedQuery);
  }, [appliedQuery]);

  useEffect(() => {
    if (isAdmin) {
      listDepartments(true).then(setDepartments).catch(() => setDepartments([]));
    }
  }, [isAdmin]);

  useEffect(() => {
    if (!isViewer || !appliedRecruitId) {
      setSelectedRecruit(null);
      return;
    }
    if (selectedRecruit?.id === appliedRecruitId) return;
    listRecruits({ department_id: appliedDepartmentId || undefined })
      .then((list) => {
        const match = list.find((r) => r.id === appliedRecruitId) ?? null;
        setSelectedRecruit(match);
      })
      .catch(() => setSelectedRecruit(null));
  }, [isViewer, appliedRecruitId, appliedDepartmentId, selectedRecruit?.id]);

  const trimmedApplied = appliedQuery.trim();
  const hasShortQuery = appliedQuery.length > 0 && trimmedApplied.length < 2;
  const canSearch = !hasShortQuery && (trimmedApplied.length >= 2 || appliedTags.length > 0);

  useEffect(() => {
    if (!canSearch) {
      setResult(null);
      setLoading(false);
      setError(null);
      return;
    }
    let active = true;
    setLoading(true);
    setError(null);
    searchRecords({
      q: trimmedApplied || undefined,
      type: appliedType,
      tags: appliedTags,
      tag_match: appliedTagMatch,
      recruit_id: isViewer && appliedRecruitId ? appliedRecruitId : undefined,
      department_id: isAdmin && appliedDepartmentId ? appliedDepartmentId : undefined,
      page: appliedPage,
      size: 20,
    })
      .then((res) => {
        if (active) setResult(res);
      })
      .catch((err) => {
        if (active) setError(extractErrorMessage(err));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [
    canSearch,
    trimmedApplied,
    appliedType,
    appliedTags,
    appliedTagMatch,
    appliedRecruitId,
    appliedDepartmentId,
    appliedPage,
    isViewer,
    isAdmin,
  ]);

  const updateParams = (patch: Record<string, string | null | undefined>) => {
    const next = new URLSearchParams(searchParams);
    for (const [k, v] of Object.entries(patch)) {
      if (v === null || v === undefined || v === '') {
        next.delete(k);
      } else {
        next.set(k, v);
      }
    }
    setSearchParams(next);
  };

  const handleSearchSubmit = (e: FormEvent) => {
    e.preventDefault();
    const trimmed = queryInput.trim();
    if (trimmed.length > 0 && trimmed.length < 2) {
      setShortHint('Enter at least 2 characters to search.');
      return;
    }
    if (trimmed.length === 0 && appliedTags.length === 0) {
      setShortHint('Enter at least 2 characters or select a tag to search.');
      return;
    }
    setShortHint(null);
    updateParams({ q: trimmed || null, page: null });
  };

  const renderGroup = (groupKey: Exclude<SearchType, 'ALL'>, group: SearchGroup) => {
    if (appliedType !== 'ALL' && appliedType !== groupKey) return null;
    if (group.items.length === 0) return null;
    const meta = GROUP_META[groupKey];
    return (
      <Paper key={groupKey} variant="outlined">
        <Stack
          direction="row"
          justifyContent="space-between"
          alignItems="center"
          sx={{ px: 2, pt: 1.5, pb: 1 }}
        >
          <Typography variant="subtitle1" fontWeight={700}>
            {meta.label} ({group.totalElements})
          </Typography>
        </Stack>
        <TableContainer>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Date</TableCell>
                {isViewer && <TableCell>Recruit</TableCell>}
                <TableCell>Title</TableCell>
                <TableCell>Status</TableCell>
                {groupKey !== 'FEEDBACK' && <TableCell>Tags</TableCell>}
              </TableRow>
            </TableHead>
            <TableBody>
              {group.items.map((hit) => (
                <TableRow key={hit.id} hover>
                  <TableCell sx={{ whiteSpace: 'nowrap' }}>{hit.entryDate}</TableCell>
                  {isViewer && <TableCell>{hit.recruitName}</TableCell>}
                  <TableCell>
                    <Link
                      component={RouterLink}
                      to={`${meta.path}/${hit.id}`}
                      fontWeight={600}
                      underline="hover"
                    >
                      {hit.title}
                    </Link>
                  </TableCell>
                  <TableCell>
                    <StatusChip code={hit.status} />
                  </TableCell>
                  {groupKey !== 'FEEDBACK' && (
                    <TableCell>
                      <Stack direction="row" spacing={0.5} flexWrap="wrap" useFlexGap>
                        {hit.tags.map((t) => (
                          <Chip key={t} size="small" label={t} variant="outlined" />
                        ))}
                      </Stack>
                    </TableCell>
                  )}
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </TableContainer>
        {group.totalPages > 1 && (
          <Box sx={{ display: 'flex', justifyContent: 'flex-end', p: 1.5 }}>
            <Pagination
              count={group.totalPages}
              page={group.page + 1}
              onChange={(_, p) =>
                updateParams({
                  type: appliedType === 'ALL' ? groupKey : appliedType,
                  page: String(p - 1),
                })
              }
              size="small"
            />
          </Box>
        )}
      </Paper>
    );
  };

  const counts = result?.counts;

  return (
    <Box>
      <Typography variant="h5" component="h1" fontWeight={700} gutterBottom>
        Search Results
      </Typography>

      <Paper variant="outlined" sx={{ p: 2, mb: 2 }}>
        <Stack spacing={2}>
          <Box component="form" onSubmit={handleSearchSubmit}>
            <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1}>
              <TextField
                size="small"
                fullWidth
                label="Search records"
                placeholder="Search tasks, issues, feedback, and notes..."
                value={queryInput}
                onChange={(e) => {
                  setQueryInput(e.target.value);
                  if (shortHint) setShortHint(null);
                }}
                InputProps={{
                  startAdornment: (
                    <InputAdornment position="start">
                      <SearchIcon fontSize="small" />
                    </InputAdornment>
                  ),
                }}
              />
              <Button type="submit" variant="contained" sx={{ whiteSpace: 'nowrap' }}>
                Search
              </Button>
            </Stack>
          </Box>

          <Stack direction="row" spacing={1.5} flexWrap="wrap" useFlexGap alignItems="center">
            <TagFilter
              tags={appliedTags}
              matchMode={appliedTagMatch}
              onTagsChange={(nextTags) =>
                updateParams({
                  tags: nextTags.length > 0 ? nextTags.join(',') : null,
                  tag_match: nextTags.length > 1 ? appliedTagMatch : null,
                  page: null,
                })
              }
              onMatchModeChange={(nextMatch) =>
                updateParams({
                  tag_match: appliedTags.length > 1 ? nextMatch : null,
                  page: null,
                })
              }
            />
            {isViewer && (
              <RecruitAutocomplete
                value={selectedRecruit}
                departmentId={appliedDepartmentId || undefined}
                onChange={(rec) => {
                  setSelectedRecruit(rec);
                  updateParams({ recruit_id: rec?.id ?? null, page: null });
                }}
              />
            )}
            {isAdmin && (
              <TextField
                select
                size="small"
                label="Department"
                value={appliedDepartmentId}
                onChange={(e) => {
                  setSelectedRecruit(null);
                  updateParams({ department_id: e.target.value || null, recruit_id: null, page: null });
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
          </Stack>

          <ToggleButtonGroup
            size="small"
            exclusive
            value={appliedType}
            onChange={(_, val: SearchType | null) => {
              if (val) updateParams({ type: val === 'ALL' ? null : val, page: null });
            }}
            aria-label="Filter by record type"
            sx={{ flexWrap: 'wrap' }}
          >
            <ToggleButton value="ALL">All{counts ? ` (${counts.total})` : ''}</ToggleButton>
            <ToggleButton value="TASK">Tasks{counts ? ` (${counts.tasks})` : ''}</ToggleButton>
            <ToggleButton value="ISSUE">Issues{counts ? ` (${counts.issues})` : ''}</ToggleButton>
            <ToggleButton value="FEEDBACK">Feedback{counts ? ` (${counts.feedback})` : ''}</ToggleButton>
            <ToggleButton value="NOTE">Notes{counts ? ` (${counts.notes})` : ''}</ToggleButton>
          </ToggleButtonGroup>
        </Stack>
      </Paper>

      {(shortHint || hasShortQuery) && (
        <Alert severity="info" sx={{ mb: 2 }}>
          {shortHint ?? 'Enter at least 2 characters to search.'}
        </Alert>
      )}

      {!shortHint && !canSearch && !hasShortQuery && (
        <Alert severity="info" sx={{ mb: 2 }}>
          Enter at least 2 characters or select a tag to search.
        </Alert>
      )}

      {error && (
        <Alert severity="error" sx={{ mb: 2 }}>
          {error}
        </Alert>
      )}

      {loading && (
        <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
          <CircularProgress />
        </Box>
      )}

      {!loading && result && (
        <Stack spacing={2}>
          {result.counts.total === 0 ||
          (appliedType === 'TASK' && result.tasks.items.length === 0) ||
          (appliedType === 'ISSUE' && result.issues.items.length === 0) ||
          (appliedType === 'FEEDBACK' && result.feedback.items.length === 0) ||
          (appliedType === 'NOTE' && result.notes.items.length === 0) ? (
            <Paper variant="outlined" sx={{ p: 4, textAlign: 'center' }}>
              <Typography color="text.secondary">No results.</Typography>
            </Paper>
          ) : (
            <>
              {renderGroup('TASK', result.tasks)}
              {renderGroup('ISSUE', result.issues)}
              {renderGroup('FEEDBACK', result.feedback)}
              {renderGroup('NOTE', result.notes)}
            </>
          )}
        </Stack>
      )}
    </Box>
  );
}
