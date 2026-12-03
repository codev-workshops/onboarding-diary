import { useEffect, useState } from 'react';
import {
  Alert,
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  Stack,
  TextField,
  Typography,
} from '@mui/material';
import { resetUserTwoFactor } from '../../api/adminApi';
import { extractErrorCode, extractErrorMessage } from '../../api/client';
import { useAuth } from '../../auth/AuthContext';
import {
  VerificationCodeField,
  emptyVerification,
  isVerificationComplete,
  toPayload,
  type VerificationValue,
} from '../twofactor/VerificationCodeField';

/** Reset 2FA confirmation with Admin re-authentication (US-38). */
export function ResetTwoFactorDialog({
  target,
  onClose,
  onDone,
}: {
  target: { id: string; name: string } | null;
  onClose: () => void;
  onDone: (name: string) => void;
}) {
  const { user } = useAuth();
  const adminEnrolled = Boolean(user?.twoFactor?.enrolled && user.twoFactor.policy !== 'NOT_AVAILABLE');
  const [verification, setVerification] = useState<VerificationValue>(emptyVerification);
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    setVerification(emptyVerification);
    setPassword('');
    setError(null);
  }, [target]);

  const confirm = async () => {
    if (!target) return;
    if (adminEnrolled ? !isVerificationComplete(verification) : !password) {
      setError(adminEnrolled ? 'Enter your authentication code or a recovery code.' : 'Enter your password.');
      return;
    }
    setSubmitting(true);
    setError(null);
    try {
      await resetUserTwoFactor(target.id, adminEnrolled ? toPayload(verification) : { password });
      onDone(target.name);
    } catch (err) {
      if (extractErrorCode(err) === 'SESSION_REVOKED') return;
      setError(extractErrorMessage(err, 'Failed to reset two-factor authentication.'));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Dialog open={target !== null} onClose={submitting ? undefined : onClose} fullWidth maxWidth="xs">
      <DialogTitle>Reset two-factor for {target?.name}?</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <Typography variant="body2">
            This removes their authenticator and recovery codes and signs them out everywhere. If two-factor is
            mandatory for their role, they will set it up again at their next sign-in.
          </Typography>
          {error && <Alert severity="error">{error}</Alert>}
          {adminEnrolled ? (
            <VerificationCodeField
              value={verification}
              onChange={(v) => {
                setVerification(v);
                setError(null);
              }}
              label="Your authentication code"
              disabled={submitting}
              autoFocus
            />
          ) : (
            <TextField
              label="Your password"
              type="password"
              autoComplete="current-password"
              value={password}
              disabled={submitting}
              autoFocus
              onChange={(e) => {
                setPassword(e.target.value);
                setError(null);
              }}
            />
          )}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose} disabled={submitting}>
          Cancel
        </Button>
        <Button variant="contained" color="error" onClick={() => void confirm()} disabled={submitting}>
          {submitting ? 'Resetting...' : 'Reset 2FA'}
        </Button>
      </DialogActions>
    </Dialog>
  );
}
