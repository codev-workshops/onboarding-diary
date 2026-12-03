import { useState } from 'react';
import { Link as RouterLink, useSearchParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { Alert, Box, Button, CircularProgress, Link, Stack, TextField } from '@mui/material';
import { confirmPasswordReset, lookupPasswordReset } from '../../api/authApi';
import { extractErrorCode, extractErrorMessage } from '../../api/client';
import { useAuth } from '../../auth/AuthContext';
import { AuthCard } from '../../components/AuthCard';
import {
  VerificationCodeField,
  emptyVerification,
  isVerificationComplete,
  toPayload,
  type VerificationValue,
} from '../twofactor/VerificationCodeField';
import { newPasswordPairSchema, type NewPasswordPair } from './passwordRules';

const INVALID_LINK =
  'This password reset link is invalid or has expired. Request a new link. Contact an administrator for help if this continues.';

/** `/reset-password?token=…` (US-50): checks the link first, then asks for a code only when enrolled. */
export function ResetPasswordPage() {
  const [searchParams] = useSearchParams();
  const token = searchParams.get('token') ?? '';
  const { clearSession } = useAuth();
  const lookup = useQuery({
    queryKey: ['password-reset', token],
    queryFn: () => lookupPasswordReset(token),
    enabled: token.length > 0,
    staleTime: Infinity,
  });
  const [verification, setVerification] = useState<VerificationValue>(emptyVerification);
  const [codeError, setCodeError] = useState<string | null>(null);
  const [serverError, setServerError] = useState<string | null>(null);
  const [linkDead, setLinkDead] = useState(false);
  const [done, setDone] = useState(false);

  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<NewPasswordPair>({
    resolver: zodResolver(newPasswordPairSchema),
    defaultValues: { newPassword: '', confirmPassword: '' },
  });

  if (token && lookup.isLoading) {
    return (
      <Box sx={{ display: 'flex', justifyContent: 'center', alignItems: 'center', minHeight: '100vh' }}>
        <CircularProgress aria-label="Checking link" />
      </Box>
    );
  }

  const totpRequired = Boolean(lookup.data?.totpRequired);
  const invalid = !token || lookup.isError || lookup.data?.valid === false || linkDead;

  const onSubmit = async (values: NewPasswordPair) => {
    setServerError(null);
    if (totpRequired && !isVerificationComplete(verification)) {
      setCodeError(verification.useRecovery ? 'Enter a recovery code like XXXXX-XXXXX.' : 'Enter the 6-digit code.');
      return;
    }
    try {
      await confirmPasswordReset({
        token,
        newPassword: values.newPassword,
        ...(totpRequired ? toPayload(verification) : {}),
      });
      // The reset signed out every session, including one in this browser.
      clearSession();
      setDone(true);
    } catch (err) {
      const code = extractErrorCode(err);
      if (code === 'PASSWORD_RESET_LINK_INVALID') {
        setLinkDead(true);
        setServerError(extractErrorMessage(err, INVALID_LINK));
      } else if (code === 'VERIFICATION_FAILED' || code === 'VERIFICATION_REQUIRED') {
        setCodeError(extractErrorMessage(err, 'The code is incorrect. Try again.'));
      } else {
        setServerError(extractErrorMessage(err, 'Unable to reset your password. Please try again.'));
      }
    }
  };

  const footer = (
    <Link component={RouterLink} to="/login" underline="hover" textAlign="center" variant="body2">
      Back to sign in
    </Link>
  );

  if (done) {
    return (
      <AuthCard title="Password changed">
        <Alert severity="success">
          Your password has been changed and you've been signed out everywhere. Sign in with your new password.
        </Alert>
        <Button component={RouterLink} to="/login" variant="contained">
          Sign in
        </Button>
      </AuthCard>
    );
  }

  if (invalid) {
    return (
      <AuthCard title="Reset link not valid">
        <Alert severity="error">{serverError ?? INVALID_LINK}</Alert>
        <Button component={RouterLink} to="/forgot-password" variant="contained">
          Request a new link
        </Button>
        {footer}
      </AuthCard>
    );
  }

  return (
    <AuthCard title="Choose a new password">
      {serverError && <Alert severity="error">{serverError}</Alert>}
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
        {totpRequired && (
          <VerificationCodeField
            value={verification}
            onChange={(v) => {
              setVerification(v);
              setCodeError(null);
            }}
            disabled={isSubmitting}
            error={Boolean(codeError)}
            helperText={codeError ?? 'Your account uses two-factor authentication. 5 attempts.'}
          />
        )}
        <Button type="submit" variant="contained" size="large" disabled={isSubmitting}>
          {isSubmitting ? 'Saving...' : 'Change password'}
        </Button>
      </Stack>
      {footer}
    </AuthCard>
  );
}
