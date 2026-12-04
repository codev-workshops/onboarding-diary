import { useState } from 'react';
import {
  Box,
  Button,
  Card,
  CardContent,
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
import { BarChart } from '@mui/x-charts/BarChart';
import type { DashboardOverdueBucketsResponse } from '../../api/dashboardApi';

export function OverdueBucketsCard({ data }: { data: DashboardOverdueBucketsResponse | null }) {
  const [asTable, setAsTable] = useState(false);
  const theme = useTheme();
  const buckets = data?.buckets ?? [];
  const totalOverdue = data?.totalOverdue ?? 0;
  const hasOverdueData = totalOverdue > 0 && buckets.some((b) => b.count > 0);

  return (
    <Card variant="outlined" sx={{ flex: '1 1 420px', minWidth: 0 }}>
      <CardContent>
        <Stack direction="row" justifyContent="space-between" alignItems="center" spacing={1} sx={{ mb: 1 }}>
          <Stack direction="row" spacing={1} alignItems="baseline">
            <Typography variant="subtitle1" fontWeight={700}>
              Overdue by Days
            </Typography>
            {totalOverdue > 0 && (
              <Typography variant="caption" color="text.secondary">
                {totalOverdue} overdue
              </Typography>
            )}
          </Stack>
          <Button
            size="small"
            variant="text"
            aria-pressed={asTable}
            onClick={() => setAsTable((prev) => !prev)}
          >
            {asTable ? 'View as chart' : 'View as table'}
          </Button>
        </Stack>

        {!hasOverdueData ? (
          <Typography variant="body2" color="text.secondary" sx={{ py: 3, textAlign: 'center' }}>
            No overdue tasks
          </Typography>
        ) : asTable ? (
          <TableContainer sx={{ maxHeight: 280 }}>
            <Table size="small" stickyHeader aria-label="Overdue by days table">
              <TableHead>
                <TableRow>
                  <TableCell>Days Overdue</TableCell>
                  <TableCell align="right">Tasks</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {buckets.map((b) => (
                  <TableRow key={b.key}>
                    <TableCell>{b.label}</TableCell>
                    <TableCell align="right">{b.count}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </TableContainer>
        ) : (
          <Box sx={{ width: '100%', overflowX: 'auto' }}>
            <BarChart
              height={260}
              margin={{ left: 44, right: 16, top: 16, bottom: 52 }}
              xAxis={[
                {
                  scaleType: 'band',
                  data: buckets.map((b) => b.label),
                  label: 'Days overdue',
                },
              ]}
              yAxis={[{ tickMinStep: 1 }]}
              series={[
                {
                  data: buckets.map((b) => b.count),
                  label: 'Overdue tasks',
                  color: theme.palette.error.main,
                },
              ]}
              slotProps={{ legend: { hidden: true } }}
            />
          </Box>
        )}
      </CardContent>
    </Card>
  );
}
