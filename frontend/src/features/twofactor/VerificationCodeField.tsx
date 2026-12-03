import { Button, Stack, TextField } from '@mui/material';
import type { VerificationPayload } from '../../api/authApi';

export interface VerificationValue {
  useRecovery: boolean;
  value: string;
}

export const emptyVerification: VerificationValue = { useRecovery: false, value: '' };

export function toPayload(v: VerificationValue): VerificationPayload {
  const value = v.value.trim();
  return v.useRecovery ? { recoveryCode: value } : { code: value.replace(/\s/g, '') };
}

export function isVerificationComplete(v: VerificationValue): boolean {
  const value = v.value.replace(/[\s-]/g, '');
  return v.useRecovery ? value.length === 10 : /^\d{6}$/.test(value);
}

/** Authenticator code input with a toggle to a recovery code (Section 11.3.8). */
export function VerificationCodeField({
  value,
  onChange,
  label,
  error,
  helperText,
  autoFocus,
  disabled,
}: {
  value: VerificationValue;
  onChange: (next: VerificationValue) => void;
  label?: string;
  error?: boolean;
  helperText?: string;
  autoFocus?: boolean;
  disabled?: boolean;
}) {
  return (
    <Stack spacing={0.5} alignItems="flex-start">
      <TextField
        label={value.useRecovery ? 'Recovery code' : (label ?? 'Authentication code')}
        placeholder={value.useRecovery ? 'XXXXX-XXXXX' : '123 456'}
        fullWidth
        autoFocus={autoFocus}
        disabled={disabled}
        autoComplete="one-time-code"
        value={value.value}
        error={error}
        helperText={helperText}
        onChange={(e) => onChange({ ...value, value: e.target.value })}
        slotProps={{
          htmlInput: {
            inputMode: value.useRecovery ? 'text' : 'numeric',
            maxLength: value.useRecovery ? 11 : 7,
            'aria-label': value.useRecovery ? 'Recovery code' : (label ?? 'Authentication code'),
          },
        }}
      />
      <Button
        size="small"
        disabled={disabled}
        onClick={() => onChange({ useRecovery: !value.useRecovery, value: '' })}
      >
        {value.useRecovery ? 'Use authenticator code' : 'Use a recovery code'}
      </Button>
    </Stack>
  );
}
