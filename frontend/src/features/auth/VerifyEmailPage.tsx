import { useState } from 'react';
import { Link as RouterLink, Navigate, useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import { Alert, Box, Button, CircularProgress, Stack, TextField } from '@mui/material';
import { resendVerification, verifyEmail } from '../../api/authApi';
import { apiClient, extractErrorCode, extractErrorMessage } from '../../api/client';
import { useAuth } from '../../auth/AuthContext';
import { landingPathFor } from '../../auth/loginChallenge';
import { useAuthResult } from '../../auth/useAuthResult';
import { AuthCard } from '../../components/AuthCard';

/** `/verify-email?token=…` (US-42): signed-in account re-enters its password to verify. */
export function VerifyEmailPage() {
  const { user, isLoading, clearSession } = useAuth();
  const location = useLocation();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const token = searchParams.get('token') ?? '';
  const handleResult = useAuthResult();
  const [password, setPassword] = useState('');
  const [passwordError, setPasswordError] = useState<string | null>(null);
  const [linkError, setLinkError] = useState<string | null>(token ? null : 'This verification link is incomplete.');
  const [submitting, setSubmitting] = useState(false);
  const [resendState, setResendState] = useState<{ severity: 'success' | 'error'; message: string } | null>(null);
  const [resending, setResending] = useState(false);

  if (isLoading) {
    return (
      <Box sx={{ display: 'flex', justifyContent: 'center', alignItems: 'center', minHeight: '100vh' }}>
        <CircularProgress />
      </Box>
    );
  }
  const loginPath = `/login?next=${encodeURIComponent(location.pathname + location.search)}`;
  if (!user) {
    return <Navigate to={loginPath} replace />;
  }
  if (user.role !== 'EMAIL_VERIFICATION') {
    const switchAccount = async () => {
      try {
        await apiClient.post('/api/auth/logout');
      } catch {
        // Clear the local session regardless.
      } finally {
        clearSession();
        navigate(loginPath, { replace: true });
      }
    };
    return (
      <AuthCard title="Email already verified">
        <Alert severity="info">
          You're signed in as <strong>{user.email}</strong>, which is already verified. If this link is for a
          different account, sign out and sign in to that account.
        </Alert>
        <Button component={RouterLink} to={landingPathFor(user.role)} variant="contained">
          Continue as {user.email}
        </Button>
        <Button onClick={() => void switchAccount()}>Sign out and use another account</Button>
      </AuthCard>
    );
  }

  const onSubmit = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!password) {
      setPasswordError('Password is required');
      return;
    }
    setSubmitting(true);
    setPasswordError(null);
    try {
      handleResult(await verifyEmail({ token, password }), { email: user.email, next: '/account' });
    } catch (err) {
      const code = extractErrorCode(err);
      if (code === 'VERIFICATION_PASSWORD_INVALID') {
        setPasswordError(extractErrorMessage(err, 'Incorrect password.'));
      } else {
        setLinkError(extractErrorMessage(err, 'This verification link is invalid or has expired.'));
      }
    } finally {
      setSubmitting(false);
    }
  };

  const onResend = async () => {
    setResending(true);
    try {
      await resendVerification();
      setResendState({ severity: 'success', message: `We sent a new verification link to ${user.email}.` });
    } catch (err) {
      setResendState({ severity: 'error', message: extractErrorMessage(err, 'Unable to send a new link.') });
    } finally {
      setResending(false);
    }
  };

  const resend = (
    <>
      {resendState && <Alert severity={resendState.severity}>{resendState.message}</Alert>}
      <Button onClick={() => void onResend()} disabled={resending}>
        {resending ? 'Sending...' : 'Resend verification email'}
      </Button>
    </>
  );

  if (linkError) {
    return (
      <AuthCard title="Verification link not valid">
        <Alert severity="error">{linkError}</Alert>
        {resend}
        <Button component={RouterLink} to="/account">
          Go to Account
        </Button>
      </AuthCard>
    );
  }

  return (
    <AuthCard
      title="Verify your email"
      subtitle={`Enter the password for ${user.email} to confirm this email address is yours.`}
    >
      <Stack spacing={2} component="form" onSubmit={(e) => void onSubmit(e)} noValidate>
        <TextField
          label="Password"
          type="password"
          autoComplete="current-password"
          autoFocus
          fullWidth
          value={password}
          onChange={(e) => {
            setPassword(e.target.value);
            setPasswordError(null);
          }}
          error={Boolean(passwordError)}
          helperText={passwordError ?? '5 attempts before the link stops working.'}
          disabled={submitting}
        />
        <Button type="submit" variant="contained" size="large" disabled={submitting}>
          {submitting ? 'Verifying...' : 'Verify email'}
        </Button>
      </Stack>
      {resend}
    </AuthCard>
  );
}
