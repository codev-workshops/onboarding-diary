import { Box, Button, Typography } from '@mui/material';
import { displayLabel } from '../api/types';

interface MultiToggleGroupProps {
  label: string;
  options: string[];
  selected: string[];
  onChange: (next: string[]) => void;
}

export function MultiToggleGroup({ label, options, selected, onChange }: MultiToggleGroupProps) {
  const isAll = selected.length === 0;

  const toggle = (value: string) => {
    if (selected.includes(value)) {
      onChange(selected.filter((item) => item !== value));
    } else {
      onChange([...selected, value]);
    }
  };

  return (
    <Box sx={{ display: 'inline-flex', alignItems: 'center', gap: 0.75, flexWrap: 'wrap' }}>
      <Typography variant="caption" color="text.secondary" sx={{ fontWeight: 600, mr: 0.25 }}>
        {label}:
      </Typography>
      <Button
        size="small"
        variant={isAll ? 'contained' : 'outlined'}
        color={isAll ? 'primary' : 'inherit'}
        onClick={() => onChange([])}
        sx={{ minWidth: 'auto', px: 1.25, py: 0.25, fontSize: '0.75rem', borderRadius: 4 }}
      >
        All
      </Button>
      {options.map((opt) => {
        const active = selected.includes(opt);
        return (
          <Button
            key={opt}
            size="small"
            variant={active ? 'contained' : 'outlined'}
            color={active ? 'primary' : 'inherit'}
            onClick={() => toggle(opt)}
            sx={{ minWidth: 'auto', px: 1.25, py: 0.25, fontSize: '0.75rem', borderRadius: 4 }}
          >
            {displayLabel(opt)}
          </Button>
        );
      })}
    </Box>
  );
}
