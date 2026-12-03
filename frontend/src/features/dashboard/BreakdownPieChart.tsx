import { Box, Card, CardContent, Stack, Typography } from '@mui/material';
import { PieChart } from '@mui/x-charts/PieChart';

export interface BreakdownSlice {
  key: string;
  label: string;
  count: number;
  color: string;
}

const numberSx = { fontVariantNumeric: 'tabular-nums', fontWeight: 700 } as const;

export function percentOf(count: number, total: number) {
  return total === 0 ? 0 : Math.round((count / total) * 100);
}

export function BreakdownPieChart({
  title,
  slices,
  emptyText,
}: {
  title: string;
  slices: BreakdownSlice[];
  emptyText: string;
}) {
  const total = slices.reduce((sum, s) => sum + s.count, 0);
  const summary =
    total === 0 ? `${title}: ${emptyText}` : `${title}: ${slices.map((s) => `${s.label} ${s.count}`).join(', ')}`;

  return (
    <Card variant="outlined" sx={{ flex: '1 1 320px', minWidth: 0 }} aria-label={summary} role="group">
      <CardContent>
        <Typography variant="subtitle1" fontWeight={700} gutterBottom>
          {title}
        </Typography>
        <Stack direction="row" spacing={3} alignItems="center" flexWrap="wrap" useFlexGap>
          {total === 0 ? (
            <Box
              sx={{ width: 140, height: 140, flexShrink: 0, display: 'flex', alignItems: 'center', justifyContent: 'center' }}
            >
              <Typography variant="body2" color="text.secondary">
                {emptyText}
              </Typography>
            </Box>
          ) : (
            <Box aria-hidden sx={{ width: 140, height: 140, flexShrink: 0 }}>
              <PieChart
                width={140}
                height={140}
                margin={{ top: 0, right: 0, bottom: 0, left: 0 }}
                slotProps={{ legend: { hidden: true } }}
                series={[
                  {
                    data: slices
                      .filter((s) => s.count > 0)
                      .map((s) => ({ id: s.key, value: s.count, label: s.label, color: s.color })),
                    valueFormatter: (item) => `${item.value} (${percentOf(item.value, total)}%)`,
                    paddingAngle: 1,
                    highlightScope: { fade: 'global', highlight: 'item' },
                  },
                ]}
              />
            </Box>
          )}
          <Stack spacing={1} component="ul" sx={{ listStyle: 'none', m: 0, p: 0, minWidth: 130 }}>
            {slices.map((s) => (
              <Stack key={s.key} component="li" direction="row" spacing={1} alignItems="center">
                <Box
                  aria-hidden
                  sx={{ width: 12, height: 12, borderRadius: '2px', bgcolor: s.color, flexShrink: 0 }}
                />
                <Typography variant="body2" sx={{ flex: 1 }}>
                  {s.label}
                </Typography>
                <Typography variant="body2" sx={numberSx} aria-label={`${title} ${s.label}`}>
                  {s.count}
                </Typography>
              </Stack>
            ))}
            {total > 0 && (
              <Typography variant="caption" color="text.secondary">
                Total {total}
              </Typography>
            )}
          </Stack>
        </Stack>
      </CardContent>
    </Card>
  );
}
