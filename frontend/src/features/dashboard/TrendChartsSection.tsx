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
  Typography,
  useTheme,
} from '@mui/material';
import { BarChart } from '@mui/x-charts/BarChart';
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

  const velocity = useTrendData({
    granularity: velocityGranularity,
    range,
    dateFrom,
    dateTo,
    recruitId,
    departmentId,
  });

  const issueTrend = useTrendData({
    granularity: issueGranularity,
    range,
    dateFrom,
    dateTo,
    recruitId,
    departmentId,
  });

  const velocityPoints = velocity.data?.taskCompletion ?? [];
  const issuePoints = issueTrend.data?.issueTrend ?? [];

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
                Task Completion Velocity
              </Typography>
              <Stack direction="row" spacing={1} alignItems="center">
                <ToggleButtonGroup
                  size="small"
                  exclusive
                  value={velocityGranularity}
                  onChange={(_, next: PeriodGranularity | null) => {
                    if (next) {
                      setVelocityGranularity(next);
                      saveGranularity(velocityStorageKey, next);
                    }
                  }}
                  aria-label="Task completion velocity granularity"
                >
                  {GRANULARITY_LABELS.map((g) => (
                    <ToggleButton key={g.value} value={g.value}>
                      {g.label}
                    </ToggleButton>
                  ))}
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
            ) : velocityPoints.length === 0 ? (
              <Typography variant="body2" color="text.secondary" sx={{ py: 3, textAlign: 'center' }}>
                No completed tasks in range.
              </Typography>
            ) : velocityAsTable ? (
              <TableContainer sx={{ maxHeight: 280 }}>
                <Table size="small" stickyHeader aria-label="Task completion velocity table">
                  <TableHead>
                    <TableRow>
                      <TableCell>Period</TableCell>
                      <TableCell align="right">Completed</TableCell>
                      <TableCell>Note</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {velocityPoints.map((p) => (
                      <TableRow key={p.periodStart}>
                        <TableCell>{p.label}</TableCell>
                        <TableCell align="right">{p.completedCount}</TableCell>
                        <TableCell>{p.partial ? 'Partial' : ''}</TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </TableContainer>
            ) : (
              <Box sx={{ width: '100%', overflowX: 'auto' }}>
                <BarChart
                  height={240}
                  margin={{ left: 36, right: 16, top: 16, bottom: 36 }}
                  xAxis={[
                    {
                      scaleType: 'band',
                      data: velocityPoints.map((p) => periodAxisLabel(p.label, p.partial)),
                    },
                  ]}
                  series={[
                    {
                      data: velocityPoints.map((p) => p.completedCount),
                      label: 'Completed tasks',
                      color: theme.palette.success.main,
                    },
                  ]}
                  slotProps={{ legend: { hidden: true } }}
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
                  value={issueGranularity}
                  onChange={(_, next: PeriodGranularity | null) => {
                    if (next) {
                      setIssueGranularity(next);
                      saveGranularity(issueStorageKey, next);
                    }
                  }}
                  aria-label="Issue trend granularity"
                >
                  {GRANULARITY_LABELS.map((g) => (
                    <ToggleButton key={g.value} value={g.value}>
                      {g.label}
                    </ToggleButton>
                  ))}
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
            ) : issuePoints.length === 0 ? (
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
                  margin={{ left: 36, right: 16, top: 24, bottom: 36 }}
                  xAxis={[
                    {
                      scaleType: 'point',
                      data: issuePoints.map((p) => periodAxisLabel(p.label, p.partial)),
                    },
                  ]}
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
