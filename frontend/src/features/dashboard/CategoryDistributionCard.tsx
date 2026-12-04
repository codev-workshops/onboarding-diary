import { useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Box,
  Button,
  Card,
  CardContent,
  Link,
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
import type { DashboardCategoriesResponse } from '../../api/dashboardApi';

export function CategoryDistributionCard({
  data,
  recruitId,
  departmentId,
}: {
  data: DashboardCategoriesResponse | null;
  recruitId?: string;
  departmentId?: string;
}) {
  const [asTable, setAsTable] = useState(false);
  const theme = useTheme();
  const items = data?.items ?? [];
  const hasCategoryData = items.some((r) => r.total > 0);

  const nameCounts = new Map<string, number>();
  for (const r of items) {
    nameCounts.set(r.categoryName, (nameCounts.get(r.categoryName) ?? 0) + 1);
  }
  const keyToLabel = new Map<string, string>();
  const rowKeys = items.map((r, i) => {
    const key = r.categoryId ?? `other-${i}`;
    const isDuplicate = (nameCounts.get(r.categoryName) ?? 0) > 1;
    const label = r.other
      ? isDuplicate
        ? 'Other (grouped)'
        : 'Other'
      : isDuplicate
        ? `${r.categoryName} (${r.scope})`
        : r.categoryName;
    keyToLabel.set(key, label);
    return key;
  });

  const params = new URLSearchParams();
  if (recruitId) params.set('recruit_id', recruitId);
  if (departmentId) params.set('department_id', departmentId);
  const allCategoriesTo = `/dashboard/categories${params.toString() ? `?${params.toString()}` : ''}`;

  return (
    <Card variant="outlined" sx={{ flex: '1 1 420px', minWidth: 0 }}>
      <CardContent>
        <Stack direction="row" justifyContent="space-between" alignItems="center" spacing={1} sx={{ mb: 1 }}>
          <Typography variant="subtitle1" fontWeight={700}>
            Tasks by Category
          </Typography>
          <Stack direction="row" spacing={1} alignItems="center">
            <Link component={RouterLink} to={allCategoriesTo} variant="body2" underline="hover">
              View all categories
            </Link>
            <Button
              size="small"
              variant="text"
              aria-pressed={asTable}
              onClick={() => setAsTable((prev) => !prev)}
            >
              {asTable ? 'View as chart' : 'View as table'}
            </Button>
          </Stack>
        </Stack>

        {!hasCategoryData ? (
          <Typography variant="body2" color="text.secondary" sx={{ py: 3, textAlign: 'center' }}>
            No published tasks yet.
          </Typography>
        ) : asTable ? (
          <TableContainer>
            <Table size="small" aria-label="Tasks by category table">
              <TableHead>
                <TableRow>
                  <TableCell>Category</TableCell>
                  <TableCell>Scope</TableCell>
                  <TableCell align="right">Total</TableCell>
                  <TableCell align="right">Done</TableCell>
                  <TableCell align="right">% Done</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {items.map((row) => (
                  <TableRow key={row.categoryId ?? 'other'}>
                    <TableCell>{row.categoryName}</TableCell>
                    <TableCell>{row.scope}</TableCell>
                    <TableCell align="right">{row.total}</TableCell>
                    <TableCell align="right">{row.completed}</TableCell>
                    <TableCell align="right">{row.completionPercent}%</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </TableContainer>
        ) : (
          <Box sx={{ width: '100%', overflowX: 'auto' }}>
            <BarChart
              layout="horizontal"
              height={Math.max(180, items.length * 32 + 40)}
              margin={{ left: 130, right: 24, top: 10, bottom: 28 }}
              xAxis={[{ tickMinStep: 1 }]}
              yAxis={[
                {
                  scaleType: 'band',
                  data: rowKeys,
                  valueFormatter: (value: string) => keyToLabel.get(value) ?? value,
                },
              ]}
              series={[
                {
                  data: items.map((r) => r.total),
                  label: 'Tasks',
                  color: theme.palette.primary.main,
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
