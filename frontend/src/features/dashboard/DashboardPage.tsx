import { useEffect, useRef, useState, type ReactNode } from 'react';
import { Link as RouterLink, useLocation } from 'react-router-dom';
import {
  Alert,
  Box,
  Card,
  CardActionArea,
  CardContent,
  CircularProgress,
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
} from '@mui/material';
import { useAuth } from '../../auth/AuthContext';
import { listDepartments, type RecruitOption, type ReferenceItem } from '../../api/adminApi';
import { getDashboard, type DashboardRecentEntry, type DashboardSummary } from '../../api/dashboardApi';
import { extractErrorMessage } from '../../api/client';
import { displayLabel } from '../../api/types';
import { RecruitAutocomplete } from '../../components/RecruitAutocomplete';
import { StatusChip } from '../../components/StatusChip';

const PRIORITIES = ['HIGH', 'MEDIUM', 'LOW'];
const SEVERITIES = ['CRITICAL', 'HIGH', 'MEDIUM', 'LOW'];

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

const SLICE_COLORS: Record<string, string> = {
  CRITICAL: '#b71c1c',
  HIGH: '#ef6c00',
  MEDIUM: '#fbc02d',
  LOW: '#43a047',
};

function polar(cx: number, cy: number, r: number, angle: number) {
  return { x: cx + r * Math.cos(angle), y: cy + r * Math.sin(angle) };
}

function PieChart({ title, slices }: { title: string; slices: { key: string; value: number }[] }) {
  const size = 140;
  const c = size / 2;
  const r = c - 2;
  const total = slices.reduce((sum, sl) => sum + sl.value, 0);
  const visible = slices.filter((sl) => sl.value > 0);
  const description =
    total === 0
      ? `${title}: no data`
      : `${title}: ${slices.map((sl) => `${displayLabel(sl.key)} ${sl.value}`).join(', ')}`;

  let angle = -Math.PI / 2;
  return (
    <svg width={size} height={size} viewBox={`0 0 ${size} ${size}`} role="img" aria-label={description}>
      {total === 0 ? (
        <circle cx={c} cy={c} r={r} fill="#eeeeee" />
      ) : visible.length === 1 ? (
        <circle cx={c} cy={c} r={r} fill={SLICE_COLORS[visible[0].key]} />
      ) : (
        visible.map((sl) => {
          const sweep = (sl.value / total) * 2 * Math.PI;
          const start = polar(c, c, r, angle);
          angle += sweep;
          const end = polar(c, c, r, angle);
          const largeArc = sweep > Math.PI ? 1 : 0;
          return (
            <path
              key={sl.key}
              d={`M ${c} ${c} L ${start.x} ${start.y} A ${r} ${r} 0 ${largeArc} 1 ${end.x} ${end.y} Z`}
              fill={SLICE_COLORS[sl.key]}
              stroke="#fff"
              strokeWidth={1.5}
            >
              <title>{`${displayLabel(sl.key)}: ${sl.value}`}</title>
            </path>
          );
        })
      )}
    </svg>
  );
}

function BreakdownCard({
  title,
  keys,
  counts,
}: {
  title: string;
  keys: string[];
  counts: Record<string, number>;
}) {
  const slices = keys.map((k) => ({ key: k, value: counts[k] ?? 0 }));
  const total = slices.reduce((sum, sl) => sum + sl.value, 0);
  return (
    <Card variant="outlined" sx={{ flex: '1 1 320px', minWidth: 300 }}>
      <CardContent>
        <Typography variant="subtitle1" fontWeight={700} gutterBottom>
          {title}
        </Typography>
        <Stack direction="row" spacing={3} alignItems="center">
          <PieChart title={title} slices={slices} />
          <Stack spacing={1} component="ul" sx={{ listStyle: 'none', m: 0, p: 0, minWidth: 130 }}>
            {slices.map((sl) => (
              <Stack key={sl.key} component="li" direction="row" spacing={1} alignItems="center">
                <Box
                  aria-hidden
                  sx={{ width: 12, height: 12, borderRadius: '2px', bgcolor: SLICE_COLORS[sl.key], flexShrink: 0 }}
                />
                <Typography variant="body2" sx={{ flex: 1 }}>
                  {displayLabel(sl.key)}
                </Typography>
                <Typography variant="body2" sx={numberSx} aria-label={`${title} ${displayLabel(sl.key)}`}>
                  {sl.value}
                </Typography>
              </Stack>
            ))}
            <Typography variant="caption" color="text.secondary">
              {total === 0 ? 'No data yet' : `Total ${total}`}
            </Typography>
          </Stack>
        </Stack>
      </CardContent>
    </Card>
  );
}

const DASHBOARD_REFRESH_MS = 60_000;

export function DashboardPage() {
  const { user } = useAuth();
  const isRecruit = user?.role === 'RECRUIT';
  const isAdmin = user?.role === 'ADMIN';
  const isViewer = user?.role === 'MANAGER' || isAdmin;

  const [summary, setSummary] = useState<DashboardSummary | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [selectedRecruit, setSelectedRecruit] = useState<RecruitOption | null>(null);
  const [departmentId, setDepartmentId] = useState('');
  const [departments, setDepartments] = useState<ReferenceItem[]>([]);

  useEffect(() => {
    if (isAdmin) {
      listDepartments().then(setDepartments).catch(() => setDepartments([]));
    }
  }, [isAdmin]);

  const location = useLocation();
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
    const filtersKey = `${selectedRecruit?.id ?? ''}|${departmentId}`;
    // Show the spinner only when filters change; background refreshes keep the current numbers visible.
    if (loadedFiltersRef.current !== filtersKey) {
      setLoading(true);
      setError(null);
    }
    getDashboard({
      recruit_id: selectedRecruit?.id,
      department_id: isAdmin && departmentId ? departmentId : undefined,
    })
      .then((res) => {
        if (active) {
          setSummary(res);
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
  }, [selectedRecruit, departmentId, isAdmin, location.key, refreshTick]);

  const pendingCount = summary?.pendingUsersCount ?? 0;

  return (
    <Box>
      <Typography variant="h5" component="h1" fontWeight={700} gutterBottom>
        Dashboard
      </Typography>

      {isViewer && (
        <Stack direction="row" spacing={1} flexWrap="wrap" useFlexGap sx={{ mb: 2 }}>
          <RecruitAutocomplete
            value={selectedRecruit}
            departmentId={departmentId || undefined}
            onChange={setSelectedRecruit}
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
              }}
              sx={{ width: 190 }}
            >
              <MenuItem value="">All Departments</MenuItem>
              {departments.map((d) => (
                <MenuItem key={d.id} value={d.id}>
                  {d.name}
                </MenuItem>
              ))}
            </TextField>
          )}
        </Stack>
      )}

      {isAdmin && summary && pendingCount > 0 && (
        <Alert
          severity="warning"
          sx={{ mb: 2 }}
          action={
            <Link component={RouterLink} to="/admin/users?role=PENDING" fontWeight={600}>
              Review
            </Link>
          }
        >
          {pendingCount === 1
            ? '1 account is awaiting role activation.'
            : `${pendingCount} accounts are awaiting role activation.`}
        </Alert>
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
              {isAdmin && (
                <KpiCard
                  title="Pending Accounts"
                  value={pendingCount}
                  caption="Awaiting role activation"
                  to="/admin/users?role=PENDING"
                />
              )}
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
              <BreakdownCard title="Tasks by Priority" keys={PRIORITIES} counts={summary.tasks.byPriority} />
              <BreakdownCard
                title="Open Issues by Severity"
                keys={SEVERITIES}
                counts={summary.issues.openBySeverity}
              />
            </Stack>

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
                            {isViewer && <TableCell>{entry.ownerName}</TableCell>}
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
