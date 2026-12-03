import { Chip, type ChipProps } from '@mui/material';
import { displayLabel } from '../api/types';

const COLOR_MAP: Record<string, ChipProps['color']> = {
  DRAFT: 'default',
  PRIVATE: 'default',
  TODO: 'primary',
  OPEN: 'warning',
  IN_PROGRESS: 'info',
  BLOCKED: 'error',
  COMPLETED: 'success',
  RESOLVED: 'success',
  SUBMITTED: 'primary',
  SHARED_WITH_MANAGER: 'primary',
  CLOSED: 'default',
  LOW: 'default',
  MEDIUM: 'warning',
  HIGH: 'error',
  CRITICAL: 'error',
  POSITIVE: 'success',
  SUGGESTION: 'info',
  CONCERN: 'error',
  ACTIVE: 'success',
  DISABLED: 'error',
  PENDING: 'warning',
  EMAIL_VERIFICATION: 'warning',
  RECRUIT: 'primary',
  MANAGER: 'secondary',
  ADMIN: 'info',
};

export function StatusChip({ code, size = 'small' }: { code: string; size?: 'small' | 'medium' }) {
  return (
    <Chip
      label={displayLabel(code)}
      color={COLOR_MAP[code] ?? 'default'}
      size={size}
      variant={code === 'DRAFT' || code === 'PRIVATE' || code === 'CLOSED' ? 'outlined' : 'filled'}
      sx={{ fontWeight: 600, fontSize: '0.75rem' }}
    />
  );
}
