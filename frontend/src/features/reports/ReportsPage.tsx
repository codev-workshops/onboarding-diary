import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Alert,
  Box,
  Button,
  Card,
  CardContent,
  Checkbox,
  Chip,
  CircularProgress,
  FormControlLabel,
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
  Typography,
} from '@mui/material';
import DownloadIcon from '@mui/icons-material/Download';
import AssessmentIcon from '@mui/icons-material/Assessment';
import { useAuth } from '../../auth/AuthContext';
import {
  listAdminUsers,
  listDepartments,
  type AdminUserItem,
  type RecruitOption,
  type ReferenceItem,
} from '../../api/adminApi';
import {
  downloadReportCsv,
  getFeedbackThemes,
  getOpenRisks,
  getTeamRollup,
  type FeedbackThemesResponse,
  type OpenRisksResponse,
  type ReportType,
  type TeamRollupResponse,
} from '../../api/reportsApi';
import { extractErrorMessage } from '../../api/client';
import { displayLabel } from '../../api/types';
import { RecruitAutocomplete } from '../../components/RecruitAutocomplete';
import { ReferenceOption } from '../../components/ReferenceOption';

const ALL_REPORT_TYPES: { value: ReportType; label: string; managementOnly?: boolean }[] = [
  { value: 'TASKS', label: 'Tasks' },
  { value: 'ISSUES', label: 'Issues' },
  { value: 'FEEDBACK', label: 'Feedback' },
  { value: 'COMBINED', label: 'Combined' },
  { value: 'RECRUIT_PROGRESS', label: 'Recruit Progress Summary' },
  { value: 'TEAM_ROLLUP', label: 'Team / Manager Rollup', managementOnly: true },
  { value: 'OPEN_RISKS', label: 'Open Blockers & High-Severity Issues', managementOnly: true },
  { value: 'FEEDBACK_THEMES', label: 'Feedback Themes Summary', managementOnly: true },
];

const PREVIEW_TYPES = new Set<ReportType>(['TEAM_ROLLUP', 'OPEN_RISKS', 'FEEDBACK_THEMES']);

export function ReportsPage() {
  const { user } = useAuth();
  const isRecruit = user?.role === 'RECRUIT';
  const isManager = user?.role === 'MANAGER';
  const isAdmin = user?.role === 'ADMIN';

  const availableTypes = ALL_REPORT_TYPES.filter((t) => !t.managementOnly || !isRecruit);

  const [type, setType] = useState<ReportType>('COMBINED');
  const [dateFrom, setDateFrom] = useState('');
  const [dateTo, setDateTo] = useState('');
  const [recruit, setRecruit] = useState<RecruitOption | null>(null);
  const [recruitInput, setRecruitInput] = useState('');
  const [departmentId, setDepartmentId] = useState('');
  const [managerId, setManagerId] = useState('');
  const [departments, setDepartments] = useState<ReferenceItem[]>([]);
  const [managers, setManagers] = useState<AdminUserItem[]>([]);
  const fromRef = useRef<HTMLInputElement>(null);
  const toRef = useRef<HTMLInputElement>(null);
  const [includeNotes, setIncludeNotes] = useState(false);
  const [includeDrafts, setIncludeDrafts] = useState(false);
  const [downloading, setDownloading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);

  const [previewLoading, setPreviewLoading] = useState(false);
  const [previewError, setPreviewError] = useState<string | null>(null);
  const [teamRollup, setTeamRollup] = useState<TeamRollupResponse | null>(null);
  const [openRisks, setOpenRisks] = useState<OpenRisksResponse | null>(null);
  const [feedbackThemes, setFeedbackThemes] = useState<FeedbackThemesResponse | null>(null);

  useEffect(() => {
    if (!isAdmin) return;
    let active = true;
    listDepartments(true)
      .then((res) => {
        if (active) setDepartments(res);
      })
      .catch(() => {
        if (active) setDepartments([]);
      });
    (async () => {
      try {
        const all: AdminUserItem[] = [];
        let page = 0;
        let totalPages = 1;
        while (page < totalPages) {
          const res = await listAdminUsers({ role: ['MANAGER'], page, size: 100 });
          const items = res.content ?? [];
          all.push(...items);
          totalPages = res.totalPages ?? 1;
          page += 1;
          if (items.length === 0) break;
        }
        if (active) setManagers(all);
      } catch {
        if (active) setManagers([]);
      }
    })();
    return () => {
      active = false;
    };
  }, [isAdmin]);

  const dateRangeError = dateFrom && dateTo && dateFrom > dateTo ? 'From date cannot be after To date.' : null;
  const recruitLabel = recruit ? `${recruit.name} (${recruit.email})` : '';
  const recruitError =
    !isRecruit && recruitInput.trim() && recruitInput !== recruitLabel
      ? 'Select a recruit from the list or clear the field.'
      : null;

  const isPreviewReport = PREVIEW_TYPES.has(type);
  const isProgressSummary = type === 'RECRUIT_PROGRESS';
  const progressRecruitId = isRecruit ? user?.id : recruit?.id;
  const progressQuery = new URLSearchParams();
  if (dateFrom) progressQuery.set('date_from', dateFrom);
  if (dateTo) progressQuery.set('date_to', dateTo);
  const progressQueryString = progressQuery.toString() ? `?${progressQuery.toString()}` : '';

  useEffect(() => {
    if (!isPreviewReport || isRecruit || dateRangeError || recruitError) {
      setTeamRollup(null);
      setOpenRisks(null);
      setFeedbackThemes(null);
      setPreviewError(null);
      return;
    }
    let active = true;
    setPreviewLoading(true);
    setPreviewError(null);
    const params = {
      recruit_id: recruit?.id,
      manager_id: isAdmin && managerId ? managerId : undefined,
      department_id: isAdmin && departmentId ? departmentId : undefined,
      date_from: dateFrom || undefined,
      date_to: dateTo || undefined,
    };
    const req =
      type === 'TEAM_ROLLUP'
        ? getTeamRollup(params).then((res) => {
            if (active) setTeamRollup(res);
          })
        : type === 'OPEN_RISKS'
          ? getOpenRisks(params).then((res) => {
              if (active) setOpenRisks(res);
            })
          : getFeedbackThemes(params).then((res) => {
              if (active) setFeedbackThemes(res);
            });
    req
      .catch((err) => {
        if (active) setPreviewError(extractErrorMessage(err, 'Failed to load report preview.'));
      })
      .finally(() => {
        if (active) setPreviewLoading(false);
      });
    return () => {
      active = false;
    };
  }, [type, isPreviewReport, isRecruit, isAdmin, recruit, managerId, departmentId, dateFrom, dateTo, dateRangeError, recruitError]);

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    setSuccess(null);
    // Partially typed dates report an empty value without firing onChange, so re-check on submit.
    const partialDate = Boolean(fromRef.current?.validity?.badInput || toRef.current?.validity?.badInput);
    const blocking = partialDate ? 'Enter a complete date or clear the field.' : dateRangeError ?? recruitError;
    if (blocking) {
      setError(blocking);
      return;
    }
    if (isProgressSummary && !progressRecruitId) {
      setError('Select a recruit to generate a Progress Summary.');
      return;
    }
    setDownloading(true);
    try {
      await downloadReportCsv({
        type,
        date_from: dateFrom || undefined,
        date_to: dateTo || undefined,
        recruit_id: isRecruit ? undefined : recruit?.id,
        manager_id: isAdmin && isPreviewReport && managerId ? managerId : undefined,
        department_id: isAdmin && isPreviewReport && departmentId ? departmentId : undefined,
        include_notes: type === 'COMBINED' ? includeNotes : undefined,
        include_drafts: isRecruit && !isProgressSummary ? includeDrafts : undefined,
      });
      setSuccess('Report downloaded.');
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to generate report.'));
    } finally {
      setDownloading(false);
    }
  };

  return (
    <Box>
      <Typography variant="h5" component="h1" fontWeight={700} gutterBottom>
        Reports
      </Typography>
      <Card variant="outlined" sx={{ maxWidth: 720, mb: 3 }}>
        <CardContent>
          <Box component="form" onSubmit={handleSubmit} noValidate>
            <Stack spacing={2}>
              <TextField
                select
                size="small"
                label="Report Type"
                value={type}
                onChange={(e) => {
                  const nextType = e.target.value as ReportType;
                  if (isManager && (nextType === 'RECRUIT_PROGRESS' || PREVIEW_TYPES.has(nextType))
                      && !isProgressSummary && !isPreviewReport) {
                    setRecruit(null);
                    setRecruitInput('');
                  }
                  setType(nextType);
                  setError(null);
                  setSuccess(null);
                }}
              >
                {availableTypes.map((t) => (
                  <MenuItem key={t.value} value={t.value}>
                    {t.label}
                  </MenuItem>
                ))}
              </TextField>
              <Stack direction="row" spacing={1}>
                <TextField
                  size="small"
                  type="date"
                  label="From"
                  inputRef={fromRef}
                  value={dateFrom}
                  onChange={(e) => setDateFrom(e.target.value)}
                  slotProps={{ inputLabel: { shrink: true } }}
                  error={Boolean(dateRangeError)}
                  sx={{ flex: 1 }}
                />
                <TextField
                  size="small"
                  type="date"
                  label="To"
                  inputRef={toRef}
                  value={dateTo}
                  onChange={(e) => setDateTo(e.target.value)}
                  slotProps={{ inputLabel: { shrink: true } }}
                  error={Boolean(dateRangeError)}
                  helperText={dateRangeError ?? ' '}
                  sx={{ flex: 1 }}
                />
              </Stack>
              {isAdmin && isPreviewReport && (
                <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1}>
                  <TextField
                    select
                    size="small"
                    label="Department"
                    value={departmentId}
                    onChange={(e) => setDepartmentId(e.target.value)}
                    sx={{ flex: 1 }}
                  >
                    <MenuItem value="">All Departments</MenuItem>
                    {departments.map((d) => (
                      <MenuItem key={d.id} value={d.id}>
                        <ReferenceOption name={d.name} active={d.active} />
                      </MenuItem>
                    ))}
                  </TextField>
                  <TextField
                    select
                    size="small"
                    label="Manager"
                    value={managerId}
                    onChange={(e) => setManagerId(e.target.value)}
                    sx={{ flex: 1 }}
                  >
                    <MenuItem value="">All Managers</MenuItem>
                    {managers.map((m) => (
                      <MenuItem key={m.id} value={m.id}>
                        {m.name} ({m.email})
                      </MenuItem>
                    ))}
                  </TextField>
                </Stack>
              )}
              {isRecruit ? (
                <TextField size="small" label="Recruit" value={user?.name ?? 'Myself'} disabled />
              ) : (
                <Box>
                  <RecruitAutocomplete
                    value={recruit}
                    departmentId={isAdmin && isPreviewReport && departmentId ? departmentId : undefined}
                    assignableOnly={isManager && (isProgressSummary || isPreviewReport)}
                    onChange={setRecruit}
                    onInputChange={setRecruitInput}
                    minWidth={320}
                  />
                  <Typography variant="caption" color={recruitError ? 'error' : 'text.secondary'}>
                    {recruitError ??
                      (isProgressSummary
                        ? 'Select one recruit for the Progress Summary.'
                        : isManager
                          ? 'Leave blank for all my recruits.'
                          : 'Leave blank for all recruits.')}
                  </Typography>
                </Box>
              )}
              {type === 'COMBINED' && (
                <FormControlLabel
                  control={<Checkbox checked={includeNotes} onChange={(e) => setIncludeNotes(e.target.checked)} />}
                  label="Include Shared Notes"
                />
              )}
              {isRecruit && !isProgressSummary && (
                <FormControlLabel
                  control={<Checkbox checked={includeDrafts} onChange={(e) => setIncludeDrafts(e.target.checked)} />}
                  label="Include Own Drafts"
                />
              )}
              {error && <Alert severity="error">{error}</Alert>}
              {success && <Alert severity="success">{success}</Alert>}
              <Stack direction="row" spacing={1.5} flexWrap="wrap" useFlexGap>
                {isProgressSummary && (
                  <Button
                    component={RouterLink}
                    to={progressRecruitId ? `/reports/progress/${progressRecruitId}${progressQueryString}` : '#'}
                    variant="contained"
                    startIcon={<AssessmentIcon />}
                    disabled={!progressRecruitId || Boolean(dateRangeError) || Boolean(recruitError)}
                  >
                    Open Progress Summary
                  </Button>
                )}
                <Button
                  type="submit"
                  variant={isProgressSummary ? 'outlined' : 'contained'}
                  startIcon={<DownloadIcon />}
                  disabled={
                    downloading ||
                    Boolean(dateRangeError) ||
                    Boolean(recruitError) ||
                    (isProgressSummary && !progressRecruitId)
                  }
                >
                  {downloading ? 'Generating…' : 'Download CSV'}
                </Button>
              </Stack>
            </Stack>
          </Box>
        </CardContent>
      </Card>

      {isPreviewReport && !isRecruit && (
        <Paper variant="outlined">
          <Box sx={{ p: 2, pb: 1 }}>
            <Typography variant="subtitle1" fontWeight={700}>
              Preview — {availableTypes.find((t) => t.value === type)?.label}
            </Typography>
          </Box>
          {previewLoading ? (
            <Box sx={{ display: 'flex', justifyContent: 'center', py: 4 }}>
              <CircularProgress size={24} />
            </Box>
          ) : previewError ? (
            <Box sx={{ p: 2 }}>
              <Alert severity="error">{previewError}</Alert>
            </Box>
          ) : type === 'TEAM_ROLLUP' && teamRollup ? (
            teamRollup.rows.length === 0 ? (
              <Typography variant="body2" color="text.secondary" sx={{ p: 2 }}>
                No recruits match the selected filters.
              </Typography>
            ) : (
              <TableContainer>
                <Table size="small" aria-label="Team rollup preview">
                  <TableHead>
                    <TableRow>
                      <TableCell>Recruit</TableCell>
                      <TableCell>Department</TableCell>
                      <TableCell>Manager</TableCell>
                      <TableCell>Start Date</TableCell>
                      <TableCell align="right">Tasks</TableCell>
                      <TableCell align="right">% Done</TableCell>
                      <TableCell align="right">Blocked</TableCell>
                      <TableCell align="right">Overdue</TableCell>
                      <TableCell align="right">Est / Log (h)</TableCell>
                      <TableCell align="right">Open High/Crit</TableCell>
                      <TableCell align="right">Feedback (P/S/C)</TableCell>
                      <TableCell>Last Activity</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {teamRollup.rows.map((r) => (
                      <TableRow key={r.recruitId} hover>
                        <TableCell>
                          <Link
                            component={RouterLink}
                            to={`/reports/progress/${r.recruitId}${progressQueryString}`}
                            fontWeight={600}
                          >
                            {r.recruitName}
                          </Link>
                        </TableCell>
                        <TableCell>{r.departmentName ?? '—'}</TableCell>
                        <TableCell>{r.managerName ?? '—'}</TableCell>
                        <TableCell>{r.recruitSince ?? '—'}</TableCell>
                        <TableCell align="right">
                          {r.tasksCompleted}/{r.tasksPublished}
                        </TableCell>
                        <TableCell align="right">{r.completionPercent}%</TableCell>
                        <TableCell align="right">{r.tasksBlocked}</TableCell>
                        <TableCell align="right">{r.tasksOverdue}</TableCell>
                        <TableCell align="right">
                          {r.estimatedHours}/{r.loggedHours}
                        </TableCell>
                        <TableCell align="right">{r.openHighCriticalIssues}</TableCell>
                        <TableCell align="right">
                          {r.feedbackPositive}/{r.feedbackSuggestion}/{r.feedbackConcern}
                        </TableCell>
                        <TableCell>{r.lastActivityDate ?? '—'}</TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </TableContainer>
            )
          ) : type === 'OPEN_RISKS' && openRisks ? (
            openRisks.rows.length === 0 ? (
              <Typography variant="body2" color="text.secondary" sx={{ p: 2 }}>
                No open high-severity or blocking issues match the selected filters.
              </Typography>
            ) : (
              <TableContainer>
                <Table size="small" aria-label="Open risks preview">
                  <TableHead>
                    <TableRow>
                      <TableCell>Recruit</TableCell>
                      <TableCell>Manager</TableCell>
                      <TableCell>Issue</TableCell>
                      <TableCell>Severity</TableCell>
                      <TableCell>Status</TableCell>
                      <TableCell align="right">Days Open</TableCell>
                      <TableCell>Blocked Tasks</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {openRisks.rows.map((r) => (
                      <TableRow key={r.issueId} hover>
                        <TableCell>{r.recruitName}</TableCell>
                        <TableCell>{r.managerName ?? '—'}</TableCell>
                        <TableCell>
                          <Link component={RouterLink} to={`/issues/${r.issueId}`} fontWeight={600}>
                            {r.title}
                          </Link>
                        </TableCell>
                        <TableCell>
                          <Chip
                            size="small"
                            label={displayLabel(r.severity)}
                            color={r.severity === 'CRITICAL' || r.severity === 'HIGH' ? 'error' : 'default'}
                          />
                        </TableCell>
                        <TableCell>{displayLabel(r.status)}</TableCell>
                        <TableCell align="right">{r.daysOpen}</TableCell>
                        <TableCell>
                          {r.blockedTaskCount > 0
                            ? `${r.blockedTaskCount}: ${r.blockedTaskTitles.join(', ')}`
                            : '—'}
                        </TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </TableContainer>
            )
          ) : type === 'FEEDBACK_THEMES' && feedbackThemes ? (
            feedbackThemes.rows.length === 0 ? (
              <Typography variant="body2" color="text.secondary" sx={{ p: 2 }}>
                No feedback cohorts match the selected filters.
              </Typography>
            ) : (
              <TableContainer>
                <Table size="small" aria-label="Feedback themes preview">
                  <TableHead>
                    <TableRow>
                      <TableCell>Cohort</TableCell>
                      <TableCell>Department</TableCell>
                      <TableCell align="right">Recruits</TableCell>
                      <TableCell align="right">Positive</TableCell>
                      <TableCell align="right">Suggestion</TableCell>
                      <TableCell align="right">Concern</TableCell>
                      <TableCell align="right">Open</TableCell>
                      <TableCell align="right">Closed</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {feedbackThemes.rows.map((r) => (
                      <TableRow key={`${r.cohort}|${r.departmentName}`} hover>
                        <TableCell>{r.cohort}</TableCell>
                        <TableCell>{r.departmentName}</TableCell>
                        <TableCell align="right">{r.recruitCount}</TableCell>
                        <TableCell align="right">
                          {r.positiveCount} ({r.positivePercent}%)
                        </TableCell>
                        <TableCell align="right">
                          {r.suggestionCount} ({r.suggestionPercent}%)
                        </TableCell>
                        <TableCell align="right">
                          {r.concernCount} ({r.concernPercent}%)
                        </TableCell>
                        <TableCell align="right">{r.openCount}</TableCell>
                        <TableCell align="right">{r.closedCount}</TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </TableContainer>
            )
          ) : null}
        </Paper>
      )}
    </Box>
  );
}
