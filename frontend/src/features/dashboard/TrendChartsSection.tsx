import { useEffect, useState } from 'react';
import {
  Alert,
  Box,
  Button,
  Card,
  CardContent,
  CircularProgress,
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
  Tooltip,
  Typography,
  useTheme,
} from '@mui/material';
import { LineChart } from '@mui/x-charts/LineChart';
import {
  getDashboardTrends,
  type DashboardTrendsResponse,
  type PeriodGranularity,
  type TrendRangeMode,
} from '../../api/dashboardApi';
import { extractErrorMessage } from '../../api/client';

const GRANULARITY_LABELS: { value: PeriodGranularity; label: string }[] = [
  { value: 'DAY', label: 'Day' },
  { value: 'WEEK', label: 'Week' },
  { value: 'MONTH', label: 'Month' },
];

function readSavedGranularity(key: string): PeriodGranularity {
  try {
    const raw = window.localStorage.getItem(key);
    if (raw === 'DAY' || raw === 'WEEK' || raw === 'MONTH') return raw;
  } catch {
    // ignore storage failures
  }
  return 'WEEK';
}

function saveGranularity(key: string, value: PeriodGranularity) {
  try {
    window.localStorage.setItem(key, value);
  } catch {
    // ignore storage failures
  }
}

function periodAxisLabel(label: string, partial: boolean) {
  return partial ? `${label}*` : label;
}

const MAX_BUCKETS: Record<PeriodGranularity, { limit: number; unit: string }> = {
  DAY: { limit: 92, unit: 'days' },
  WEEK: { limit: 104, unit: 'weeks' },
  MONTH: { limit: 60, unit: 'months' },
};

function getDisabledGranularities(
  range: TrendRangeMode,
  dateFrom: string,
  dateTo: string,
): Partial<Record<PeriodGranularity, string>> {
  const disabled: Partial<Record<PeriodGranularity, string>> = {};
  if (range === 'LAST_12_MONTHS') {
    disabled.DAY = 'Day view requires 92 days or fewer — narrow the date range.';
    return disabled;
  }
  if (range === 'CUSTOM' && dateFrom && dateTo && dateFrom <= dateTo) {
    const start = new Date(`${dateFrom}T00:00:00Z`);
    const end = new Date(`${dateTo}T00:00:00Z`);
    const days = Math.floor((end.getTime() - start.getTime()) / 86_400_000) + 1;
    if (days > MAX_BUCKETS.DAY.limit) {
      disabled.DAY = 'Day view requires 92 days or fewer — narrow the date range.';
    }
    const weeks = Math.ceil(days / 7) + 1;
    if (weeks > MAX_BUCKETS.WEEK.limit) {
      disabled.WEEK = 'Week view requires 104 weeks or fewer — narrow the date range.';
    }
    const months =
      (end.getUTCFullYear() - start.getUTCFullYear()) * 12 + (end.getUTCMonth() - start.getUTCMonth()) + 1;
    if (months > MAX_BUCKETS.MONTH.limit) {
      disabled.MONTH = 'Month view requires 60 months or fewer — narrow the date range.';
    }
  }
  return disabled;
}

function resolveAvailableGranularity(
  preferred: PeriodGranularity,
  disabled: Partial<Record<PeriodGranularity, string>>,
): PeriodGranularity {
  if (!disabled[preferred]) return preferred;
  const fallbackOrder: PeriodGranularity[] = ['WEEK', 'MONTH', 'DAY'];
  return fallbackOrder.find((g) => !disabled[g]) ?? preferred;
}

function useTrendData({
  granularity,
  range,
  dateFrom,
  dateTo,
  recruitId,
  departmentId,
}: {
  granularity: PeriodGranularity;
  range: TrendRangeMode;
  dateFrom: string;
  dateTo: string;
  recruitId?: string;
  departmentId?: string;
}) {
  const [data, setData] = useState<DashboardTrendsResponse | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (range === 'CUSTOM') {
      if (!dateFrom && !dateTo) {
        setError('Pick a From or To date for a custom range.');
        setData(null);
        return;
      }
      if (dateFrom && dateTo && dateFrom > dateTo) {
        setError('From date must be on or before To date.');
        setData(null);
        return;
      }
    }

    let cancelled = false;
    setLoading(true);
    setError(null);
    getDashboardTrends({
      granularity,
      range: range === 'CUSTOM' ? undefined : range,
      date_from: range === 'CUSTOM' && dateFrom ? dateFrom : undefined,
      date_to: range === 'CUSTOM' && dateTo ? dateTo : undefined,
      recruit_id: recruitId || undefined,
      department_id: departmentId || undefined,
    })
      .then((res) => {
        if (!cancelled) setData(res);
      })
      .catch((err) => {
        if (!cancelled) {
          setData(null);
          setError(extractErrorMessage(err));
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, [granularity, range, dateFrom, dateTo, recruitId, departmentId]);

  return { data, loading, error };
}

export function TrendChartsSection({
  userId,
  recruitId,
  departmentId,
}: {
  userId?: string;
  recruitId?: string;
  departmentId?: string;
}) {
  const theme = useTheme();
  const velocityStorageKey = `dashboard.velocity.granularity.${userId ?? 'anon'}`;
  const issueStorageKey = `dashboard.issueTrend.granularity.${userId ?? 'anon'}`;

  const [range, setRange] = useState<TrendRangeMode>('LAST_12_MONTHS');
  const [dateFrom, setDateFrom] = useState('');
  const [dateTo, setDateTo] = useState('');

  const [velocityGranularity, setVelocityGranularity] = useState<PeriodGranularity>(() =>
    readSavedGranularity(velocityStorageKey),
  );
  const [issueGranularity, setIssueGranularity] = useState<PeriodGranularity>(() =>
    readSavedGranularity(issueStorageKey),
  );

  const [velocityAsTable, setVelocityAsTable] = useState(false);
  const [issueAsTable, setIssueAsTable] = useState(false);

  useEffect(() => {
    setVelocityGranularity(readSavedGranularity(velocityStorageKey));
    setIssueGranularity(readSavedGranularity(issueStorageKey));
  }, [velocityStorageKey, issueStorageKey]);

  const disabledGranularities = getDisabledGranularities(range, dateFrom, dateTo);
  const effectiveVelocityGranularity = resolveAvailableGranularity(velocityGranularity, disabledGranularities);
  const effectiveIssueGranularity = resolveAvailableGranularity(issueGranularity, disabledGranularities);

  const velocity = useTrendData({
    granularity: effectiveVelocityGranularity,
    range,
    dateFrom,
    dateTo,
    recruitId,
    departmentId,
  });

  const issueTrend = useTrendData({
    granularity: effectiveIssueGranularity,
    range,
    dateFrom,
    dateTo,
    recruitId,
    departmentId,
  });

  const velocityPoints = velocity.data?.taskCompletion ?? [];
  const issuePoints = issueTrend.data?.issueTrend ?? [];
  const hasVelocityData = velocityPoints.some((p) => p.createdCount > 0 || p.completedCount > 0);
  const hasIssueData = issuePoints.some((p) => p.openedCount > 0 || p.resolvedCount > 0);

  return (
    <Stack spacing={2}>
      <Paper variant="outlined" sx={{ p: 1.5 }} aria-label="Time-series date filter">
        <Stack
          direction={{ xs: 'column', sm: 'row' }}
          spacing={1.5}
          alignItems={{ xs: 'flex-start', sm: 'center' }}
          flexWrap="wrap"
          useFlexGap
        >
          <Box>
            <Typography variant="subtitle2" fontWeight={700}>
              Time-series date range
            </Typography>
            <Typography variant="caption" color="text.secondary">
              Applies only to the trend charts below
            </Typography>
          </Box>
          <ToggleButtonGroup
            size="small"
            exclusive
            value={range}
            onChange={(_, next: TrendRangeMode | null) => {
              if (next) setRange(next);
            }}
            aria-label="Time-series range preset"
          >
            <ToggleButton value="LAST_12_MONTHS">Last 12 months</ToggleButton>
            <ToggleButton value="ALL_TIME">All time</ToggleButton>
            <ToggleButton value="CUSTOM">Custom</ToggleButton>
          </ToggleButtonGroup>

          {range === 'CUSTOM' && (
            <Stack direction="row" spacing={1} alignItems="center" flexWrap="wrap" useFlexGap>
              <TextField
                size="small"
                type="date"
                label="From"
                value={dateFrom}
                onChange={(e) => setDateFrom(e.target.value)}
                InputLabelProps={{ shrink: true }}
                sx={{ width: 155 }}
              />
              <TextField
                size="small"
                type="date"
                label="To"
                value={dateTo}
                onChange={(e) => setDateTo(e.target.value)}
                InputLabelProps={{ shrink: true }}
                sx={{ width: 155 }}
              />
            </Stack>
          )}
        </Stack>
      </Paper>

      <Stack direction={{ xs: 'column', lg: 'row' }} spacing={2}>
        {/* Task Completion Velocity */}
        <Card variant="outlined" sx={{ flex: '1 1 460px', minWidth: 0 }}>
          <CardContent>
            <Stack
              direction="row"
              justifyContent="space-between"
              alignItems="center"
              flexWrap="wrap"
              useFlexGap
              spacing={1}
              sx={{ mb: 1 }}
            >
              <Typography variant="subtitle1" fontWeight={700}>
                Task Trend
              </Typography>
              <Stack direction="row" spacing={1} alignItems="center">
                <ToggleButtonGroup
                  size="small"
                  exclusive
                  value={effectiveVelocityGranularity}
                  onChange={(_, next: PeriodGranularity | null) => {
                    if (next && !disabledGranularities[next]) {
                      setVelocityGranularity(next);
                      saveGranularity(velocityStorageKey, next);
                    }
                  }}
                  aria-label="Task completion velocity granularity"
                >
                  {GRANULARITY_LABELS.map((g) => {
                    const hint = disabledGranularities[g.value];
                    return (
                      <Tooltip key={g.value} title={hint ?? ''}>
                        <span>
                          <ToggleButton value={g.value} disabled={Boolean(hint)}>
                            {g.label}
                          </ToggleButton>
                        </span>
                      </Tooltip>
                    );
                  })}
                </ToggleButtonGroup>
                <Button
                  size="small"
                  variant="text"
                  aria-pressed={velocityAsTable}
                  onClick={() => setVelocityAsTable((prev) => !prev)}
                >
                  {velocityAsTable ? 'View as chart' : 'View as table'}
                </Button>
              </Stack>
            </Stack>

            {velocity.loading && !velocity.data ? (
              <Box sx={{ display: 'flex', justifyContent: 'center', py: 5 }}>
                <CircularProgress size={24} />
              </Box>
            ) : velocity.error ? (
              <Alert severity="info">{velocity.error}</Alert>
            ) : !hasVelocityData ? (
              <Typography variant="body2" color="text.secondary" sx={{ py: 3, textAlign: 'center' }}>
                No tasks in range.
              </Typography>
            ) : velocityAsTable ? (
              <TableContainer sx={{ maxHeight: 280 }}>
                <Table size="small" stickyHeader aria-label="Task trend table">
                  <TableHead>
                    <TableRow>
                      <TableCell>Period</TableCell>
                      <TableCell align="right">Created</TableCell>
                      <TableCell align="right">Completed</TableCell>
                      <TableCell>Note</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {velocityPoints.map((p) => (
                      <TableRow key={p.periodStart}>
                        <TableCell>{p.label}</TableCell>
                        <TableCell align="right">{p.createdCount}</TableCell>
                        <TableCell align="right">{p.completedCount}</TableCell>
                        <TableCell>{p.partial ? 'Partial' : ''}</TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </TableContainer>
            ) : (
              <Box sx={{ width: '100%', overflowX: 'auto' }}>
                <LineChart
                  height={240}
                  margin={{ left: 44, right: 36, top: 24, bottom: 40 }}
                  xAxis={[
                    {
                      scaleType: 'point',
                      data: velocityPoints.map((p) => periodAxisLabel(p.label, p.partial)),
                    },
                  ]}
                  yAxis={[{ tickMinStep: 1 }]}
                  series={[
                    {
                      data: velocityPoints.map((p) => p.createdCount),
                      label: 'Created',
                      color: theme.palette.primary.main,
                    },
                    {
                      data: velocityPoints.map((p) => p.completedCount),
                      label: 'Completed',
                      color: theme.palette.success.main,
                    },
                  ]}
                />
                {velocityPoints.some((p) => p.partial) && (
                  <Typography variant="caption" color="text.secondary">
                    * Partial period
                  </Typography>
                )}
              </Box>
            )}
          </CardContent>
        </Card>

        {/* Issue Trend */}
        <Card variant="outlined" sx={{ flex: '1 1 460px', minWidth: 0 }}>
          <CardContent>
            <Stack
              direction="row"
              justifyContent="space-between"
              alignItems="center"
              flexWrap="wrap"
              useFlexGap
              spacing={1}
              sx={{ mb: 1 }}
            >
              <Box>
                <Typography variant="subtitle1" fontWeight={700}>
                  Issue Trend
                </Typography>
                <Typography variant="caption" color="text.secondary">
                  Avg. days to resolve:{' '}
                  {issueTrend.data?.averageDaysToResolve != null
                    ? `${issueTrend.data.averageDaysToResolve}d (${issueTrend.data.resolvedIssuesInRange} resolved)`
                    : '—'}
                </Typography>
              </Box>
              <Stack direction="row" spacing={1} alignItems="center">
                <ToggleButtonGroup
                  size="small"
                  exclusive
                  value={effectiveIssueGranularity}
                  onChange={(_, next: PeriodGranularity | null) => {
                    if (next && !disabledGranularities[next]) {
                      setIssueGranularity(next);
                      saveGranularity(issueStorageKey, next);
                    }
                  }}
                  aria-label="Issue trend granularity"
                >
                  {GRANULARITY_LABELS.map((g) => {
                    const hint = disabledGranularities[g.value];
                    return (
                      <Tooltip key={g.value} title={hint ?? ''}>
                        <span>
                          <ToggleButton value={g.value} disabled={Boolean(hint)}>
                            {g.label}
                          </ToggleButton>
                        </span>
                      </Tooltip>
                    );
                  })}
                </ToggleButtonGroup>
                <Button
                  size="small"
                  variant="text"
                  aria-pressed={issueAsTable}
                  onClick={() => setIssueAsTable((prev) => !prev)}
                >
                  {issueAsTable ? 'View as chart' : 'View as table'}
                </Button>
              </Stack>
            </Stack>

            {issueTrend.loading && !issueTrend.data ? (
              <Box sx={{ display: 'flex', justifyContent: 'center', py: 5 }}>
                <CircularProgress size={24} />
              </Box>
            ) : issueTrend.error ? (
              <Alert severity="info">{issueTrend.error}</Alert>
            ) : !hasIssueData ? (
              <Typography variant="body2" color="text.secondary" sx={{ py: 3, textAlign: 'center' }}>
                No issues in range.
              </Typography>
            ) : issueAsTable ? (
              <TableContainer sx={{ maxHeight: 280 }}>
                <Table size="small" stickyHeader aria-label="Issue trend table">
                  <TableHead>
                    <TableRow>
                      <TableCell>Period</TableCell>
                      <TableCell align="right">Published</TableCell>
                      <TableCell align="right">Resolved</TableCell>
                      <TableCell>Note</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {issuePoints.map((p) => (
                      <TableRow key={p.periodStart}>
                        <TableCell>{p.label}</TableCell>
                        <TableCell align="right">{p.openedCount}</TableCell>
                        <TableCell align="right">{p.resolvedCount}</TableCell>
                        <TableCell>{p.partial ? 'Partial' : ''}</TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </TableContainer>
            ) : (
              <Box sx={{ width: '100%', overflowX: 'auto' }}>
                <LineChart
                  height={240}
                  margin={{ left: 44, right: 36, top: 24, bottom: 40 }}
                  xAxis={[
                    {
                      scaleType: 'point',
                      data: issuePoints.map((p) => periodAxisLabel(p.label, p.partial)),
                    },
                  ]}
                  yAxis={[{ tickMinStep: 1 }]}
                  series={[
                    {
                      data: issuePoints.map((p) => p.openedCount),
                      label: 'Published',
                      color: theme.palette.warning.main,
                    },
                    {
                      data: issuePoints.map((p) => p.resolvedCount),
                      label: 'Resolved',
                      color: theme.palette.success.main,
                    },
                  ]}
                />
                {issuePoints.some((p) => p.partial) && (
                  <Typography variant="caption" color="text.secondary">
                    * Partial period
                  </Typography>
                )}
              </Box>
            )}
          </CardContent>
        </Card>
      </Stack>
    </Stack>
  );
}
