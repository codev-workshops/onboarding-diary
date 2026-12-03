import { Box, Button, Chip } from '@mui/material';

export type ActiveFilter = 'ALL' | 'ACTIVE' | 'INACTIVE';

export const CODE_PATTERN = /^[A-Z0-9_]+$/;

export function activeParam(filter: ActiveFilter): boolean | undefined {
  return filter === 'ALL' ? undefined : filter === 'ACTIVE';
}

export function ActiveFilterPills({ value, onChange }: { value: ActiveFilter; onChange: (next: ActiveFilter) => void }) {
  const labels: Record<ActiveFilter, string> = { ALL: 'All', ACTIVE: 'Active', INACTIVE: 'Inactive' };
  return (
    <Box sx={{ display: 'inline-flex', gap: 0.75 }} role="group" aria-label="Status filter">
      {(Object.keys(labels) as ActiveFilter[]).map((v) => (
        <Button
          key={v}
          size="small"
          variant={value === v ? 'contained' : 'outlined'}
          color={value === v ? 'primary' : 'inherit'}
          aria-pressed={value === v}
          onClick={() => onChange(v)}
          sx={{ minWidth: 'auto', px: 1.25, py: 0.25, fontSize: '0.75rem', borderRadius: 4 }}
        >
          {labels[v]}
        </Button>
      ))}
    </Box>
  );
}

export function ActiveStatusChip({ active }: { active: boolean }) {
  return <Chip size="small" label={active ? 'Active' : 'Inactive'} color={active ? 'success' : 'default'} variant="outlined" />;
}
