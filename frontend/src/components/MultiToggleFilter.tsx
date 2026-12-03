import { Box, Button, ButtonGroup, Typography } from '@mui/material';

export interface ToggleOption<T extends string> {
  value: T;
  label: string;
}

interface MultiToggleFilterProps<T extends string> {
  label: string;
  options: ToggleOption<T>[];
  selected: T[];
  onChange: (next: T[]) => void;
}

export function MultiToggleFilter<T extends string>({
  label,
  options,
  selected,
  onChange,
}: MultiToggleFilterProps<T>) {
  const isAll = selected.length === 0;

  const toggle = (value: T) => {
    if (selected.includes(value)) {
      onChange(selected.filter((v) => v !== value));
    } else {
      onChange([...selected, value]);
    }
  };

  return (
    <Box sx={{ display: 'inline-flex', alignItems: 'center', gap: 0.75, flexWrap: 'wrap' }}>
      <Typography variant="caption" color="text.secondary" fontWeight={600}>
        {label}:
      </Typography>
      <ButtonGroup size="small" variant="outlined" role="group" aria-label={`${label} filter`}>
        <Button
          variant={isAll ? 'contained' : 'outlined'}
          aria-pressed={isAll}
          onClick={() => onChange([])}
          sx={{ px: 1.25, py: 0.25, fontSize: '0.75rem' }}
        >
          All
        </Button>
        {options.map((opt) => {
          const active = selected.includes(opt.value);
          return (
            <Button
              key={opt.value}
              variant={active ? 'contained' : 'outlined'}
              aria-pressed={active}
              onClick={() => toggle(opt.value)}
              sx={{ px: 1.25, py: 0.25, fontSize: '0.75rem' }}
            >
              {opt.label}
            </Button>
          );
        })}
      </ButtonGroup>
    </Box>
  );
}
