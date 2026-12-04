import { useEffect, useState } from 'react';
import { Link as RouterLink, useParams, useSearchParams } from 'react-router-dom';
import {
  Alert,
  Box,
  Button,
  Card,
  CardContent,
  CircularProgress,
  Divider,
  Paper,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  Typography,
  useTheme,
} from '@mui/material';
import { darken } from '@mui/material/styles';
import ArrowBackIcon from '@mui/icons-material/ArrowBack';
import DownloadIcon from '@mui/icons-material/Download';
import PrintIcon from '@mui/icons-material/Print';
import { BarChart } from '@mui/x-charts/BarChart';
import {
  downloadReportCsv,
  getRecruitProgressSummary,
  type RecruitProgressSummaryResponse,
} from '../../api/reportsApi';
import { extractErrorMessage } from '../../api/client';
import { displayLabel } from '../../api/types';
import { BreakdownPieChart, type BreakdownSlice } from '../dashboard/BreakdownPieChart';
import { PrintLayout } from '../../components/PrintLayout';

const PRIORITIES = ['HIGH', 'MEDIUM', 'LOW'];
const SEVERITIES = ['CRITICAL', 'HIGH', 'MEDIUM', 'LOW'];
const ISSUE_STATUSES = ['OPEN', 'IN_PROGRESS', 'RESOLVED'];
const FEEDBACK_TYPES = ['POSITIVE', 'SUGGESTION', 'CONCERN'];

const numberSx = { fontVariantNumeric: 'tabular-nums', fontWeight: 700 } as const;

function slugify(name: string): string {
  return name
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '') || 'recruit';
}

export function RecruitProgressSummaryPage() {
  const { recruitId } = useParams<{ recruitId: string }>();
  const [searchParams] = useSearchParams();
  const dateFrom = searchParams.get('date_from') || undefined;
  const dateTo = searchParams.get('date_to') || undefined;
  const theme = useTheme();

  const [data, setData] = useState<RecruitProgressSummaryResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [downloading, setDownloading] = useState(false);

  useEffect(() => {
    if (!recruitId) return;
    let active = true;
    setLoading(true);
    setError(null);
    getRecruitProgressSummary(recruitId, { date_from: dateFrom, date_to: dateTo })
      .then((res) => {
        if (active) setData(res);
      })
      .catch((err) => {
        if (active) setError(extractErrorMessage(err, 'Failed to load progress summary.'));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [recruitId, dateFrom, dateTo]);

  const handleDownloadCsv = async () => {
    if (!recruitId) return;
    setDownloading(true);
    try {
      await downloadReportCsv({
        type: 'RECRUIT_PROGRESS',
        recruit_id: recruitId,
        date_from: dateFrom,
        date_to: dateTo,
      });
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to download CSV.'));
    } finally {
      setDownloading(false);
    }
  };

  const handleExportPdf = () => {
    if (!data) return;
    const prevTitle = document.title;
    const dateStamp = new Date().toISOString().slice(0, 10);
    document.title = `progress-${slugify(data.recruitName)}-${dateStamp}`;
    window.print();
    document.title = prevTitle;
  };

  const levelColors: Record<string, string> = {
    CRITICAL: darken(theme.palette.error.main, 0.45),
    HIGH: theme.palette.error.main,
    MEDIUM: theme.palette.warning.main,
    LOW: theme.palette.grey[400],
  };

  if (loading) {
    return (
      <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
        <CircularProgress />
      </Box>
    );
  }

  if (error || !data) {
    return (
      <Box>
        <Button component={RouterLink} to="/reports" startIcon={<ArrowBackIcon />} size="small" sx={{ mb: 1 }}>
          Back to reports
        </Button>
        <Alert severity="error">{error ?? 'Progress summary not found.'}</Alert>
      </Box>
    );
  }

  const prioritySlices: BreakdownSlice[] = PRIORITIES.map((k) => ({
    key: k,
    label: displayLabel(k),
    count: data.tasksByPriority[k] ?? 0,
    color: levelColors[k],
  }));

  const severitySlices: BreakdownSlice[] = SEVERITIES.map((k) => ({
    key: k,
    label: displayLabel(k),
    count: data.issuesBySeverity[k] ?? 0,
    color: levelColors[k],
  }));

  const rangeLabel =
    data.dateFrom || data.dateTo
      ? `${data.dateFrom ?? 'Start'} – ${data.dateTo ?? 'Today'}`
      : 'All time';

  const catKeys = data.tasksByCategory.map((c, i) => c.categoryId ?? `cat-${i}`);
  const catLabels = new Map(data.tasksByCategory.map((c, i) => [catKeys[i], c.categoryName]));

  const reportHeader = (
    <Box sx={{ pb: 1.5, mb: 2, borderBottom: 1, borderColor: 'divider' }}>
      <Stack direction="row" justifyContent="space-between" alignItems="flex-start" flexWrap="wrap" gap={1}>
        <Box>
          <Typography variant="h5" component="h1" fontWeight={700}>
            Recruit Progress Summary — {data.recruitName}
          </Typography>
          <Typography variant="body2" color="text.secondary">
            {data.recruitEmail}
            {data.departmentName ? ` · Department: ${data.departmentName}` : ''}
            {data.managerName ? ` · Manager: ${data.managerName}` : ''}
          </Typography>
        </Box>
        <Box sx={{ textAlign: { xs: 'left', sm: 'right' } }}>
          <Typography variant="body2">
            <strong>Start date:</strong> {data.recruitSince ?? '—'} · <strong>Range:</strong> {rangeLabel}
          </Typography>
          <Typography variant="caption" color="text.secondary">
            Generated {new Date(data.generatedAt).toLocaleString()}
          </Typography>
        </Box>
      </Stack>
    </Box>
  );

  return (
    <Box>
      <Stack
        direction="row"
        justifyContent="space-between"
        alignItems="center"
        flexWrap="wrap"
        gap={1}
        sx={{ mb: 2 }}
        className="no-print"
      >
        <Button component={RouterLink} to="/reports" startIcon={<ArrowBackIcon />} size="small">
          Back to reports
        </Button>
        <Stack direction="row" spacing={1}>
          <Button
            variant="outlined"
            size="small"
            startIcon={<DownloadIcon />}
            onClick={handleDownloadCsv}
            disabled={downloading}
          >
            {downloading ? 'Downloading…' : 'Download CSV'}
          </Button>
          <Button variant="contained" size="small" startIcon={<PrintIcon />} onClick={handleExportPdf}>
            Export PDF
          </Button>
        </Stack>
      </Stack>

      <PrintLayout header={reportHeader}>
        <Stack spacing={2.5}>
          {/* 1. Summary Tiles */}
          <Stack direction="row" spacing={2} flexWrap="wrap" useFlexGap className="print-avoid-break">
            {[
              {
                label: 'Task Completion',
                value: `${data.completionPercent}%`,
                caption: `${data.completedTasks} of ${data.totalTasks} published`,
              },
              { label: 'Blocked Tasks', value: String(data.blockedTasks), caption: 'Current state' },
              { label: 'Overdue Tasks', value: String(data.overdueTasks), caption: 'Current state' },
              { label: 'Estimated Hours', value: `${data.estimatedHours}h`, caption: 'Tasks in range' },
              { label: 'Logged Hours', value: `${data.loggedHours}h`, caption: 'Time entries in range' },
            ].map((tile) => (
              <Card key={tile.label} variant="outlined" sx={{ flex: '1 1 160px', minWidth: 150 }}>
                <CardContent sx={{ py: 1.5, '&:last-child': { pb: 1.5 } }}>
                  <Typography variant="body2" color="text.secondary" fontWeight={600}>
                    {tile.label}
                  </Typography>
                  <Typography variant="h5" sx={numberSx}>
                    {tile.value}
                  </Typography>
                  <Typography variant="caption" color="text.secondary">
                    {tile.caption}
                  </Typography>
                </CardContent>
              </Card>
            ))}
          </Stack>

          {/* 2. Tasks by Category & Tasks by Priority */}
          <Stack direction={{ xs: 'column', lg: 'row' }} spacing={2} className="print-avoid-break">
            <Card variant="outlined" sx={{ flex: '1 1 420px', minWidth: 0 }}>
              <CardContent>
                <Typography variant="subtitle1" fontWeight={700} gutterBottom>
                  Tasks by Category
                </Typography>
                {data.tasksByCategory.length === 0 ? (
                  <Typography variant="body2" color="text.secondary">
                    No published tasks in range.
                  </Typography>
                ) : (
                  <Stack spacing={1}>
                    <BarChart
                      skipAnimation
                      layout="horizontal"
                      height={Math.max(160, data.tasksByCategory.length * 30 + 36)}
                      margin={{ left: 120, right: 20, top: 8, bottom: 24 }}
                      yAxis={[
                        {
                          scaleType: 'band',
                          data: catKeys,
                          valueFormatter: (v: string) => catLabels.get(v) ?? v,
                        },
                      ]}
                      series={[
                        {
                          data: data.tasksByCategory.map((c) => c.total),
                          label: 'Tasks',
                          color: theme.palette.primary.main,
                        },
                      ]}
                      slotProps={{ legend: { hidden: true } }}
                    />
                    <Typography variant="caption" color="text.secondary">
                      {data.tasksByCategory
                        .map((c) => `${c.categoryName}: ${c.total} (${c.completed} done)`)
                        .join(' · ')}
                    </Typography>
                  </Stack>
                )}
              </CardContent>
            </Card>
            <BreakdownPieChart
              title="Tasks by Priority"
              slices={prioritySlices}
              emptyText="No published tasks in range."
              skipAnimation
            />
          </Stack>

          {/* 3. Issues by Severity, Status & Average Resolution Time */}
          <Stack direction={{ xs: 'column', lg: 'row' }} spacing={2} className="print-avoid-break">
            <BreakdownPieChart
              title="Open Issues by Severity"
              slices={severitySlices}
              emptyText="No open issues."
              skipAnimation
            />
            <Card variant="outlined" sx={{ flex: '1 1 320px', minWidth: 0 }}>
              <CardContent>
                <Typography variant="subtitle1" fontWeight={700} gutterBottom>
                  Issues by Status & Resolution Time
                </Typography>
                <Stack spacing={1}>
                  {ISSUE_STATUSES.map((s) => (
                    <Stack key={s} direction="row" justifyContent="space-between">
                      <Typography variant="body2">{displayLabel(s)}</Typography>
                      <Typography variant="body2" sx={numberSx}>
                        {data.issuesByStatus[s] ?? 0}
                      </Typography>
                    </Stack>
                  ))}
                  <Divider sx={{ my: 1 }} />
                  <Stack direction="row" justifyContent="space-between">
                    <Typography variant="body2" fontWeight={600}>
                      Avg. days to resolve
                    </Typography>
                    <Typography variant="body2" sx={numberSx}>
                      {data.averageDaysToResolve != null
                        ? `${data.averageDaysToResolve}d (${data.resolvedIssuesCount} resolved)`
                        : '—'}
                    </Typography>
                  </Stack>
                </Stack>
              </CardContent>
            </Card>
          </Stack>

          {/* 4. Feedback by Type */}
          <Card variant="outlined" className="print-avoid-break">
            <CardContent>
              <Typography variant="subtitle1" fontWeight={700} gutterBottom>
                Feedback by Type
              </Typography>
              <Stack direction="row" spacing={3} flexWrap="wrap" useFlexGap>
                {FEEDBACK_TYPES.map((t) => (
                  <Box key={t}>
                    <Typography variant="body2" color="text.secondary">
                      {displayLabel(t)}
                    </Typography>
                    <Typography variant="h6" sx={numberSx}>
                      {data.feedbackByType[t] ?? 0}
                    </Typography>
                  </Box>
                ))}
              </Stack>
            </CardContent>
          </Card>

          {/* 5. Checklist Progress Table */}
          <Paper variant="outlined" className="print-avoid-break">
            <Box sx={{ p: 2, pb: 1 }}>
              <Typography variant="subtitle1" fontWeight={700}>
                Checklist Progress
              </Typography>
            </Box>
            {data.checklists.length === 0 ? (
              <Typography variant="body2" color="text.secondary" sx={{ px: 2, pb: 2 }}>
                No checklists connected to this recruit.
              </Typography>
            ) : (
              <TableContainer>
                <Table size="small" aria-label="Checklist progress table">
                  <TableHead>
                    <TableRow>
                      <TableCell>Checklist</TableCell>
                      <TableCell align="right">Tasks</TableCell>
                      <TableCell align="right">Est. Hours Done</TableCell>
                      <TableCell align="right">Logged Hours</TableCell>
                      <TableCell align="right">Overdue</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {data.checklists.map((cl) => (
                      <TableRow key={cl.checklistId}>
                        <TableCell>{cl.checklistName}</TableCell>
                        <TableCell align="right" sx={numberSx}>
                          {cl.completedTasks}/{cl.totalTasks}
                        </TableCell>
                        <TableCell align="right">
                          {cl.completedEstimateHours}/{cl.totalEstimateHours}h
                        </TableCell>
                        <TableCell align="right">{cl.loggedHours}h</TableCell>
                        <TableCell align="right">{cl.overdueTasks}</TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </TableContainer>
            )}
          </Paper>
        </Stack>
      </PrintLayout>
    </Box>
  );
}
