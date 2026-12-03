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
import { setTemporaryPassword } from '../../api/adminApi';
import { extractErrorCode, extractErrorMessage } from '../../api/client';
import { useAuth } from '../../auth/AuthContext';
import {
  VerificationCodeField,
  emptyVerification,
  isVerificationComplete,
  toPayload,
  type VerificationValue,
} from '../twofactor/VerificationCodeField';
import { generatePassword, newPasswordRule } from '../auth/passwordRules';

/** Admin sets a 24-hour temporary password (US-51), with the same re-authentication as Reset 2FA. */
export function SetPasswordDialog({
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
  const [newPassword, setNewPassword] = useState('');
  const [generated, setGenerated] = useState(false);
  const [passwordError, setPasswordError] = useState<string | null>(null);
  const [verification, setVerification] = useState<VerificationValue>(emptyVerification);
  const [adminPassword, setAdminPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    setNewPassword('');
    setGenerated(false);
    setPasswordError(null);
    setVerification(emptyVerification);
    setAdminPassword('');
    setError(null);
  }, [target]);

  const confirm = async () => {
    if (!target) return;
    const rule = newPasswordRule.safeParse(newPassword);
    if (!rule.success) {
      setPasswordError(rule.error.issues[0]?.message ?? 'Enter a valid password.');
      return;
    }
    if (adminEnrolled ? !isVerificationComplete(verification) : !adminPassword) {
      setError(adminEnrolled ? 'Enter your authentication code or a recovery code.' : 'Enter your password.');
      return;
    }
    setSubmitting(true);
    setError(null);
    try {
      await setTemporaryPassword(target.id, {
        newPassword,
        ...(adminEnrolled ? toPayload(verification) : { password: adminPassword }),
      });
      onDone(target.name);
    } catch (err) {
      if (extractErrorCode(err) === 'SESSION_REVOKED') return;
      setError(extractErrorMessage(err, 'Failed to set the password.'));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Dialog open={target !== null} onClose={submitting ? undefined : onClose} fullWidth maxWidth="xs">
      <DialogTitle>Set a temporary password for {target?.name}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <Typography variant="body2">
            They will be signed out everywhere and must choose a new password at their next sign-in. The temporary
            password expires in 24 hours. Two-factor settings are kept. Share the password with them securely.
          </Typography>
          {error && <Alert severity="error">{error}</Alert>}
          <Stack direction="row" spacing={1} alignItems="flex-start">
            <TextField
              label="Temporary password"
              type={generated ? 'text' : 'password'}
              autoComplete="new-password"
              value={newPassword}
              disabled={submitting}
              fullWidth
              onChange={(e) => {
                setNewPassword(e.target.value);
                setGenerated(false);
                setPasswordError(null);
              }}
              error={Boolean(passwordError)}
              helperText={
                passwordError ??
                (generated
                  ? 'Copy this password now; it will not be shown again.'
                  : '8–72 characters with at least one letter and one number.')
              }
              inputProps={{ 'aria-label': 'Temporary password' }}
            />
            <Button
              variant="outlined"
              sx={{ mt: 1 }}
              disabled={submitting}
              onClick={() => {
                setNewPassword(generatePassword());
                setGenerated(true);
                setPasswordError(null);
              }}
            >
              Generate
            </Button>
          </Stack>
          {adminEnrolled ? (
            <VerificationCodeField
              value={verification}
              onChange={(v) => {
                setVerification(v);
                setError(null);
              }}
              label="Your authentication code"
              disabled={submitting}
            />
          ) : (
            <TextField
              label="Your password"
              type="password"
              autoComplete="current-password"
              value={adminPassword}
              disabled={submitting}
              onChange={(e) => {
                setAdminPassword(e.target.value);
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
        <Button variant="contained" onClick={() => void confirm()} disabled={submitting}>
          {submitting ? 'Saving...' : 'Set password'}
        </Button>
      </DialogActions>
    </Dialog>
  );
}
