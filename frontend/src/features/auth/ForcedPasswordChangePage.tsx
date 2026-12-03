import { useState } from 'react';
import { Navigate, useNavigate } from 'react-router-dom';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { Alert, Button, Stack, TextField } from '@mui/material';
import { completePasswordChange } from '../../api/authApi';
import { extractErrorCode, extractErrorMessage } from '../../api/client';
import { useAuth } from '../../auth/AuthContext';
import { getLoginChallenge, landingPathFor, setLoginChallenge } from '../../auth/loginChallenge';
import { useAuthResult } from '../../auth/useAuthResult';
import { AuthCard } from '../../components/AuthCard';
import { newPasswordPairSchema, type NewPasswordPair } from './passwordRules';

/** Forced change of an Admin-set temporary password at `/login/change-password` (US-52). */
export function ForcedPasswordChangePage() {
  const navigate = useNavigate();
  const { user } = useAuth();
  const handleResult = useAuthResult();
  const [challenge] = useState(() => getLoginChallenge());
  const [serverError, setServerError] = useState<string | null>(null);
  const [expired, setExpired] = useState(false);

  const {
    register,
    handleSubmit,
    setError,
    formState: { errors, isSubmitting },
  } = useForm<NewPasswordPair>({
    resolver: zodResolver(newPasswordPairSchema),
    defaultValues: { newPassword: '', confirmPassword: '' },
  });

  if (!challenge) {
    return <Navigate to={user ? landingPathFor(user.role) : '/login'} replace />;
  }

  const backToSignIn = () => {
    setLoginChallenge(null);
    navigate('/login', { replace: true });
  };

  const onSubmit = async (values: NewPasswordPair) => {
    setServerError(null);
    try {
      handleResult(await completePasswordChange(challenge.token, values.newPassword), { email: challenge.email });
    } catch (err) {
      const code = extractErrorCode(err);
      if (code === 'PASSWORD_REUSE_NOT_ALLOWED') {
        setError('newPassword', { message: 'Must be different from your temporary password.' });
      } else if (code === 'MFA_CHALLENGE_INVALID' || code === 'TEMPORARY_PASSWORD_EXPIRED') {
        setExpired(true);
        setServerError(extractErrorMessage(err, 'Your sign-in session has expired. Please sign in again.'));
      } else {
        setServerError(extractErrorMessage(err, 'Unable to set your new password. Please try again.'));
      }
    }
  };

  return (
    <AuthCard
      title="Set a new password"
      subtitle="An administrator set a temporary password for your account. Choose your own password to continue."
    >
      {serverError && <Alert severity="error">{serverError}</Alert>}
      {expired ? (
        <Button variant="contained" onClick={backToSignIn}>
          Back to sign in
        </Button>
      ) : (
        <Stack spacing={2} component="form" onSubmit={handleSubmit(onSubmit)} noValidate>
          <TextField
            label="New password"
            type="password"
            autoComplete="new-password"
            autoFocus
            fullWidth
            {...register('newPassword')}
            error={Boolean(errors.newPassword)}
            helperText={errors.newPassword?.message ?? '8–72 characters with at least one letter and one number.'}
          />
          <TextField
            label="Confirm new password"
            type="password"
            autoComplete="new-password"
            fullWidth
            {...register('confirmPassword')}
            error={Boolean(errors.confirmPassword)}
            helperText={errors.confirmPassword?.message}
          />
          <Button type="submit" variant="contained" size="large" disabled={isSubmitting}>
            {isSubmitting ? 'Saving...' : 'Set password and continue'}
          </Button>
          <Button onClick={backToSignIn} disabled={isSubmitting}>
            Back to sign in
          </Button>
        </Stack>
      )}
    </AuthCard>
  );
}
