import { useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react';
import { Link as RouterLink, useLocation, useNavigate } from 'react-router-dom';
import {
  Alert,
  AlertTitle,
  Box,
  Button,
  Card,
  CardActionArea,
  CardContent,
  CircularProgress,
  InputAdornment,
  LinearProgress,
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
  useTheme,
} from '@mui/material';
import SearchIcon from '@mui/icons-material/Search';
import { darken } from '@mui/material/styles';
import { useAuth } from '../../auth/AuthContext';
import { listDepartments, listRecruits, type RecruitOption, type ReferenceItem } from '../../api/adminApi';
import { ReferenceOption } from '../../components/ReferenceOption';
import {
  getDashboard,
  getDashboardCategories,
  getDashboardOverdueBuckets,
  getDashboardTags,
  type DashboardCategoriesResponse,
  type DashboardOverdueBucketsResponse,
  type DashboardRecentEntry,
  type DashboardSummary,
  type DashboardSystemCounters,
  type TagCount,
} from '../../api/dashboardApi';
import { getRecruitChecklistProgress, type ChecklistProgressDto } from '../../api/checklistsApi';
import { ChecklistProgressSection } from '../checklists/ChecklistProgressSection';
import { extractErrorMessage } from '../../api/client';
import { displayLabel } from '../../api/types';
import { RecruitAutocomplete } from '../../components/RecruitAutocomplete';
import { StatusChip } from '../../components/StatusChip';
import { BreakdownPieChart, type BreakdownSlice } from './BreakdownPieChart';
import { CategoryDistributionCard } from './CategoryDistributionCard';
import { OverdueBucketsCard } from './OverdueBucketsCard';
import { TagCloudCard } from './TagCloudCard';
import { TrendChartsSection } from './TrendChartsSection';

const PRIORITIES = ['HIGH', 'MEDIUM', 'LOW'];
const SEVERITIES = ['CRITICAL', 'HIGH', 'MEDIUM', 'LOW'];

function useLevelColors(): Record<string, string> {
  const theme = useTheme();
  return {
    CRITICAL: darken(theme.palette.error.main, 0.45),
    HIGH: theme.palette.error.main,
    MEDIUM: theme.palette.warning.main,
    LOW: theme.palette.grey[400],
  };
}

function toSlices(keys: string[], counts: Record<string, number>, colors: Record<string, string>): BreakdownSlice[] {
  return keys.map((k) => ({ key: k, label: displayLabel(k), count: counts[k] ?? 0, color: colors[k] }));
}

const ENTRY_TYPE_META: Record<DashboardRecentEntry['entryType'], { label: string; path: string }> = {
  TASK: { label: 'Task', path: '/tasks' },
  ISSUE: { label: 'Issue', path: '/issues' },
  FEEDBACK: { label: 'Feedback', path: '/feedback' },
  NOTE: { label: 'Note', path: '/notes' },
};

const numberSx = { fontVariantNumeric: 'tabular-nums', fontWeight: 700 } as const;

function KpiCard({
  title,
  value,
  caption,
  to,
  children,
}: {
  title: string;
  value: number | string;
  caption?: string;
  to?: string;
  children?: ReactNode;
}) {
  const content = (
    <CardContent>
      <Typography variant="body2" color="text.secondary" fontWeight={600}>
        {title}
      </Typography>
      <Typography variant="h4" sx={numberSx} aria-label={`${title} value`}>
        {value}
      </Typography>
      {caption && (
        <Typography variant="caption" color="text.secondary">
          {caption}
        </Typography>
      )}
      {children}
    </CardContent>
  );
  return (
    <Card variant="outlined" sx={{ flex: '1 1 200px', minWidth: 200 }}>
      {to ? (
        <CardActionArea component={RouterLink} to={to}>
          {content}
        </CardActionArea>
      ) : (
        content
      )}
    </Card>
  );
}

function SystemCountersRow({ system }: { system: DashboardSystemCounters }) {
  const { pendingAccounts, awaitingEmailVerification, unacknowledgedNotifications, smtpWarning } = system;
  return (
    <Stack spacing={1} sx={{ mb: 2 }} component="section" aria-label="System">
      <Typography variant="overline" color="text.secondary" fontWeight={600}>
        System (not affected by filters)
      </Typography>
      {smtpWarning && (
        <Alert severity="error">
          <AlertTitle>Email server unreachable</AlertTitle>
          Sign-ups, verification and password reset emails are failing.
          {smtpWarning.lastCheckedAt && ` Last check ${new Date(smtpWarning.lastCheckedAt).toLocaleString()}.`}
          {smtpWarning.reason && ` Reason: ${smtpWarning.reason}`}
        </Alert>
      )}
      {pendingAccounts > 0 && (
        <Alert
          severity="warning"
          action={
            <Link component={RouterLink} to="/admin/users?role=PENDING" fontWeight={600}>
              Review
            </Link>
          }
        >
          {pendingAccounts === 1
            ? '1 account is awaiting role activation.'
            : `${pendingAccounts} accounts are awaiting role activation.`}
        </Alert>
      )}
      <Stack direction="row" spacing={2} flexWrap="wrap" useFlexGap>
        <KpiCard
          title="Pending Accounts"
          value={pendingAccounts}
          caption="Awaiting role activation"
          to="/admin/users?role=PENDING"
        />
        <KpiCard
          title="Awaiting Email Verification"
          value={awaitingEmailVerification}
          caption="Signed up, email not verified"
          to="/admin/users?role=EMAIL_VERIFICATION"
        />
        <KpiCard
          title="Unacknowledged Notifications"
          value={unacknowledgedNotifications}
          caption="Email and SMTP failures"
          to="/admin/notifications"
        />
      </Stack>
    </Stack>
  );
}

const DASHBOARD_REFRESH_MS = 60_000;

export function DashboardPage() {
  const { user } = useAuth();
  const isRecruit = user?.role === 'RECRUIT';
  const isAdmin = user?.role === 'ADMIN';
  const isViewer = user?.role === 'MANAGER' || isAdmin;
  const levelColors = useLevelColors();

  const navigate = useNavigate();
  const location = useLocation();
  const initialParams = new URLSearchParams(location.search);
  const [summary, setSummary] = useState<DashboardSummary | null>(null);
  const [tagCloud, setTagCloud] = useState<TagCount[]>([]);
  const [checklistProgress, setChecklistProgress] = useState<ChecklistProgressDto[]>([]);
  const [categories, setCategories] = useState<DashboardCategoriesResponse | null>(null);
  const [overdueBuckets, setOverdueBuckets] = useState<DashboardOverdueBucketsResponse | null>(null);
  const [searchQuery, setSearchQuery] = useState('');
  const [searchHint, setSearchHint] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [selectedRecruit, setSelectedRecruit] = useState<RecruitOption | null>(null);
  const [pendingRecruitId, setPendingRecruitId] = useState<string>(() =>
    isViewer ? (initialParams.get('recruit_id') ?? '') : '',
  );
  const [departmentId, setDepartmentId] = useState<string>(() =>
    isAdmin ? (initialParams.get('department_id') ?? '') : '',
  );
  const [departments, setDepartments] = useState<ReferenceItem[]>([]);
  const activeRecruitId = selectedRecruit?.id ?? (pendingRecruitId || undefined);

  useEffect(() => {
    if (isAdmin) {
      listDepartments(true).then(setDepartments).catch(() => setDepartments([]));
    }
  }, [isAdmin]);

  useEffect(() => {
    if (!isViewer || !pendingRecruitId) return;
    let active = true;
    listRecruits(isAdmin && departmentId ? { department_id: departmentId } : undefined)
      .then((list) => {
        if (!active) return;
        const match = list.find((r) => r.id === pendingRecruitId) ?? null;
        if (match) setSelectedRecruit(match);
        setPendingRecruitId('');
      })
      .catch(() => {
        if (active) setPendingRecruitId('');
      });
    return () => {
      active = false;
    };
  }, [isViewer, isAdmin, pendingRecruitId, departmentId]);

  const [refreshTick, setRefreshTick] = useState(0);
  const loadedFiltersRef = useRef<string | null>(null);

  useEffect(() => {
    const refresh = () => {
      if (document.visibilityState === 'visible') setRefreshTick((t) => t + 1);
    };
    const interval = window.setInterval(refresh, DASHBOARD_REFRESH_MS);
    window.addEventListener('focus', refresh);
    document.addEventListener('visibilitychange', refresh);
    return () => {
      window.clearInterval(interval);
      window.removeEventListener('focus', refresh);
      document.removeEventListener('visibilitychange', refresh);
    };
  }, []);

  useEffect(() => {
    let active = true;
    const filtersKey = `${activeRecruitId ?? ''}|${departmentId}`;
    // Show the spinner only when filters change; background refreshes keep the current numbers visible.
    if (loadedFiltersRef.current !== filtersKey) {
      setLoading(true);
      setError(null);
    }
    const filterParams = {
      recruit_id: activeRecruitId,
      department_id: isAdmin && departmentId ? departmentId : undefined,
    };
    const progressRecruitId = !isViewer ? user?.id : activeRecruitId;
    Promise.all([
      getDashboard(filterParams),
      getDashboardTags(filterParams).catch(() => [] as TagCount[]),
      progressRecruitId
        ? getRecruitChecklistProgress(progressRecruitId).catch(() => [] as ChecklistProgressDto[])
        : Promise.resolve([] as ChecklistProgressDto[]),
      getDashboardCategories({ ...filterParams, limit: 10 }).catch(() => null),
      getDashboardOverdueBuckets(filterParams).catch(() => null),
    ])
      .then(([res, tags, clProgress, cats, overdue]) => {
        if (active) {
          setSummary(res);
          setTagCloud(tags);
          setChecklistProgress(clProgress);
          setCategories(cats);
          setOverdueBuckets(overdue);
          setError(null);
          loadedFiltersRef.current = filtersKey;
        }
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
  }, [activeRecruitId, departmentId, isAdmin, isViewer, user?.id, location.key, refreshTick]);

  const handleSearchSubmit = (e: FormEvent) => {
    e.preventDefault();
    const trimmed = searchQuery.trim();
    if (trimmed.length < 2) {
      setSearchHint('Enter at least 2 characters to search.');
      return;
    }
    setSearchHint(null);
    const params = new URLSearchParams();
    params.set('q', trimmed);
    if (activeRecruitId) params.set('recruit_id', activeRecruitId);
    if (isAdmin && departmentId) params.set('department_id', departmentId);
    navigate(`/search?${params.toString()}`);
  };

  return (
    <Box>
      <Typography variant="h5" component="h1" fontWeight={700} gutterBottom>
        Dashboard
      </Typography>

      <Box component="form" onSubmit={handleSearchSubmit} sx={{ mb: 2 }}>
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1}>
          <TextField
            size="small"
            fullWidth
            label="Search diary"
            placeholder="Search tasks, issues, feedback, and notes..."
            value={searchQuery}
            onChange={(e) => {
              setSearchQuery(e.target.value);
              if (searchHint) setSearchHint(null);
            }}
            error={Boolean(searchHint)}
            helperText={searchHint ?? undefined}
            InputProps={{
              startAdornment: (
                <InputAdornment position="start">
                  <SearchIcon fontSize="small" />
                </InputAdornment>
              ),
            }}
          />
          <Button type="submit" variant="contained" sx={{ whiteSpace: 'nowrap', alignSelf: 'flex-start' }}>
            Search
          </Button>
        </Stack>
      </Box>

      {isAdmin && summary?.system && <SystemCountersRow system={summary.system} />}

      {isViewer && (
        <Stack direction="row" spacing={1} flexWrap="wrap" useFlexGap sx={{ mb: 2 }}>
          <RecruitAutocomplete
            value={selectedRecruit}
            departmentId={departmentId || undefined}
            onChange={(next) => {
              setSelectedRecruit(next);
              setPendingRecruitId('');
            }}
          />
          {isAdmin && (
            <TextField
              select
              size="small"
              label="Department"
              value={departmentId}
              onChange={(e) => {
                setDepartmentId(e.target.value);
                setSelectedRecruit(null);
                setPendingRecruitId('');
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
      )}

      {error && (
        <Alert severity="error" sx={{ mb: 2 }}>
          {error}
        </Alert>
      )}

      {loading && !summary ? (
        <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
          <CircularProgress />
        </Box>
      ) : (
        summary && (
          <Stack spacing={2}>
            <Stack direction="row" spacing={2} flexWrap="wrap" useFlexGap>
              <KpiCard
                title="Tasks"
                value={summary.tasks.total}
                caption={isRecruit ? `${summary.tasks.drafts} draft(s)` : 'Published tasks'}
                to="/tasks"
              >
                <Box sx={{ mt: 1 }}>
                  <LinearProgress
                    variant="determinate"
                    value={summary.tasks.completionPercent}
                    aria-label="Task completion"
                    sx={{ height: 8, borderRadius: 4 }}
                  />
                  <Typography variant="caption" color="text.secondary">
                    {summary.tasks.completed} of {summary.tasks.total} completed (
                    {summary.tasks.completionPercent}%)
                  </Typography>
                </Box>
              </KpiCard>
              <KpiCard title="Blocked" value={summary.tasks.blocked} caption="Waiting on linked issues" />
              <KpiCard
                title="Overdue"
                value={summary.tasks.overdue}
                caption="Past due date, not completed"
              />
              <KpiCard
                title="Open Issues"
                value={summary.issues.open}
                caption={
                  isRecruit
                    ? `${summary.issues.total} published · ${summary.issues.drafts} draft(s)`
                    : `${summary.issues.total} published`
                }
                to="/issues"
              />
              <KpiCard
                title="Feedback"
                value={summary.feedback.total}
                caption={isRecruit ? `${summary.feedback.drafts} draft(s)` : 'Submitted feedback'}
                to="/feedback"
              />
              <KpiCard
                title="Notes"
                value={summary.notes.total}
                caption={isRecruit ? `Shared · ${summary.notes.drafts} private` : 'Shared notes'}
                to="/notes"
              />
            </Stack>

            <Stack direction="row" spacing={2} flexWrap="wrap" useFlexGap>
              <BreakdownPieChart
                title="Tasks by Priority"
                slices={toSlices(PRIORITIES, summary.tasks.byPriority, levelColors)}
                emptyText="No tasks"
              />
              <BreakdownPieChart
                title="Blocked Tasks by Priority"
                slices={toSlices(PRIORITIES, summary.tasks.blockedByPriority ?? {}, levelColors)}
                emptyText="No blocked tasks"
              />
              <BreakdownPieChart
                title="Open Issues by Severity"
                slices={toSlices(SEVERITIES, summary.issues.openBySeverity, levelColors)}
                emptyText="No open issues"
              />
            </Stack>

            <TagCloudCard
              tags={tagCloud}
              recruitId={activeRecruitId}
              departmentId={isAdmin && departmentId ? departmentId : undefined}
            />

            <ChecklistProgressSection
              items={checklistProgress}
              assigneeId={isViewer ? activeRecruitId : undefined}
            />

            <Stack direction={{ xs: 'column', lg: 'row' }} spacing={2}>
              <CategoryDistributionCard
                data={categories}
                recruitId={activeRecruitId}
                departmentId={isAdmin && departmentId ? departmentId : undefined}
              />
              <OverdueBucketsCard data={overdueBuckets} />
            </Stack>

            <TrendChartsSection
              userId={user?.id}
              recruitId={activeRecruitId}
              departmentId={isAdmin && departmentId ? departmentId : undefined}
            />

            <Paper variant="outlined">
              <Typography variant="subtitle1" fontWeight={700} sx={{ px: 2, pt: 2 }}>
                Recent Entries
              </Typography>
              <TableContainer>
                <Table size="small">
                  <TableHead>
                    <TableRow>
                      <TableCell>Date</TableCell>
                      <TableCell>Type</TableCell>
                      {isViewer && <TableCell>Recruit</TableCell>}
                      <TableCell>Title</TableCell>
                      <TableCell>Status</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {summary.recentEntries.length === 0 ? (
                      <TableRow>
                        <TableCell colSpan={isViewer ? 5 : 4} align="center" sx={{ py: 3 }}>
                          <Typography color="text.secondary">No entries yet.</Typography>
                        </TableCell>
                      </TableRow>
                    ) : (
                      summary.recentEntries.map((entry) => {
                        const meta = ENTRY_TYPE_META[entry.entryType];
                        return (
                          <TableRow key={`${entry.entryType}-${entry.id}`} hover>
                            <TableCell sx={{ whiteSpace: 'nowrap' }}>{entry.entryDate}</TableCell>
                            <TableCell>{meta.label}</TableCell>
                            {isViewer && <TableCell>{entry.recruitName}</TableCell>}
                            <TableCell>
                              <Link
                                component={RouterLink}
                                to={`${meta.path}/${entry.id}`}
                                fontWeight={600}
                                underline="hover"
                              >
                                {entry.title}
                              </Link>
                            </TableCell>
                            <TableCell>
                              <StatusChip code={entry.status} />
                            </TableCell>
                          </TableRow>
                        );
                      })
                    )}
                  </TableBody>
                </Table>
              </TableContainer>
            </Paper>
          </Stack>
        )
      )}
    </Box>
  );
}
