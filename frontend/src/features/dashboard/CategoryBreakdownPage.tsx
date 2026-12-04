import { useEffect, useMemo, useState } from 'react';
import { Link as RouterLink, useSearchParams } from 'react-router-dom';
import {
  Alert,
  Box,
  Button,
  CircularProgress,
  Paper,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  TableSortLabel,
  Typography,
} from '@mui/material';
import ArrowBackIcon from '@mui/icons-material/ArrowBack';
import {
  getDashboardCategories,
  type CategoryBreakdownRow,
  type DashboardCategoriesResponse,
} from '../../api/dashboardApi';
import { extractErrorMessage } from '../../api/client';

type SortKey = 'categoryName' | 'scope' | 'total' | 'todo' | 'inProgress' | 'blocked' | 'completed' | 'completionPercent';

export function CategoryBreakdownPage() {
  const [searchParams] = useSearchParams();
  const recruitId = searchParams.get('recruit_id') ?? undefined;
  const departmentId = searchParams.get('department_id') ?? undefined;

  const [data, setData] = useState<DashboardCategoriesResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [sortBy, setSortBy] = useState<SortKey>('total');
  const [sortDir, setSortDir] = useState<'asc' | 'desc'>('desc');

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    getDashboardCategories({
      recruit_id: recruitId,
      department_id: departmentId,
    })
      .then((res) => {
        if (!cancelled) setData(res);
      })
      .catch((err) => {
        if (!cancelled) setError(extractErrorMessage(err));
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [recruitId, departmentId]);

  const handleSort = (key: SortKey) => {
    if (sortBy === key) {
      setSortDir((prev) => (prev === 'asc' ? 'desc' : 'asc'));
    } else {
      setSortBy(key);
      setSortDir(key === 'categoryName' || key === 'scope' ? 'asc' : 'desc');
    }
  };

  const sortedRows = useMemo(() => {
    const items = [...(data?.items ?? [])];
    items.sort((a: CategoryBreakdownRow, b: CategoryBreakdownRow) => {
      const av = a[sortBy];
      const bv = b[sortBy];
      let cmp: number;
      if (typeof av === 'string' && typeof bv === 'string') {
        cmp = av.localeCompare(bv, undefined, { sensitivity: 'base' });
      } else {
        cmp = Number(av) - Number(bv);
      }
      return sortDir === 'asc' ? cmp : -cmp;
    });
    return items;
  }, [data, sortBy, sortDir]);

  const backParams = new URLSearchParams();
  if (recruitId) backParams.set('recruit_id', recruitId);
  if (departmentId) backParams.set('department_id', departmentId);
  const backTo = `/dashboard${backParams.toString() ? `?${backParams.toString()}` : ''}`;

  return (
    <Box>
      <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 2 }}>
        <Box>
          <Button
            component={RouterLink}
            to={backTo}
            startIcon={<ArrowBackIcon />}
            size="small"
            sx={{ mb: 0.5 }}
          >
            Back to dashboard
          </Button>
          <Typography variant="h5" fontWeight={700}>
            Tasks by Category — Full Breakdown
          </Typography>
          {data && (
            <Typography variant="body2" color="text.secondary">
              {data.totalCategories} categories · {data.totalTasks} published tasks
            </Typography>
          )}
        </Box>
      </Stack>

      {error && (
        <Alert severity="error" sx={{ mb: 2 }}>
          {error}
        </Alert>
      )}

      {loading ? (
        <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
          <CircularProgress />
        </Box>
      ) : (
        <Paper variant="outlined">
          <TableContainer>
            <Table size="small" aria-label="All categories breakdown table">
              <TableHead>
                <TableRow>
                  {(
                    [
                      ['categoryName', 'Category', 'left'],
                      ['scope', 'Scope', 'left'],
                      ['total', 'Total', 'right'],
                      ['todo', 'To Do', 'right'],
                      ['inProgress', 'In Progress', 'right'],
                      ['blocked', 'Blocked', 'right'],
                      ['completed', 'Completed', 'right'],
                      ['completionPercent', '% done', 'right'],
                    ] as const
                  ).map(([key, label, align]) => (
                    <TableCell key={key} align={align}>
                      <TableSortLabel
                        active={sortBy === key}
                        direction={sortBy === key ? sortDir : 'asc'}
                        onClick={() => handleSort(key)}
                      >
                        {label}
                      </TableSortLabel>
                    </TableCell>
                  ))}
                </TableRow>
              </TableHead>
              <TableBody>
                {sortedRows.length === 0 ? (
                  <TableRow>
                    <TableCell colSpan={8} align="center" sx={{ py: 3 }}>
                      <Typography color="text.secondary">No published tasks in scope.</Typography>
                    </TableCell>
                  </TableRow>
                ) : (
                  sortedRows.map((row) => (
                    <TableRow key={row.categoryId ?? row.categoryName} hover>
                      <TableCell>{row.categoryName}</TableCell>
                      <TableCell>{row.scope}</TableCell>
                      <TableCell align="right">{row.total}</TableCell>
                      <TableCell align="right">{row.todo}</TableCell>
                      <TableCell align="right">{row.inProgress}</TableCell>
                      <TableCell align="right">{row.blocked}</TableCell>
                      <TableCell align="right">{row.completed}</TableCell>
                      <TableCell align="right">{row.completionPercent}%</TableCell>
                    </TableRow>
                  ))
                )}
              </TableBody>
            </Table>
          </TableContainer>
        </Paper>
      )}
    </Box>
  );
}
