import { useEffect, useState } from 'react';
import { Link as RouterLink, Navigate, useSearchParams } from 'react-router-dom';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import {
  Alert,
  Box,
  Button,
  Link,
  Paper,
  Stack,
  TextField,
  Typography,
} from '@mui/material';
import { getAuthOptions, login, verifyLogin } from '../../api/authApi';
import { extractErrorCode, extractErrorMessage } from '../../api/client';
import { useAuth } from '../../auth/AuthContext';
import { landingPathFor, safeNextPath } from '../../auth/loginChallenge';
import { useAuthResult } from '../../auth/useAuthResult';
import {
  VerificationCodeField,
  emptyVerification,
  isVerificationComplete,
  toPayload,
  type VerificationValue,
} from '../twofactor/VerificationCodeField';

const loginSchema = z.object({
  email: z.string().trim().min(1, 'Email is required').email('Enter a valid email address'),
  password: z.string().min(1, 'Password is required'),
});

type LoginFormValues = z.infer<typeof loginSchema>;

export function LoginPage() {
  const { user } = useAuth();
  const handleResult = useAuthResult();
  const [searchParams] = useSearchParams();
  const next = safeNextPath(searchParams.get('next'));
  const [email, setEmail] = useState('');
  const [passwordResetAvailable, setPasswordResetAvailable] = useState(false);

  useEffect(() => {
    let cancelled = false;
    getAuthOptions()
      .then((o) => !cancelled && setPasswordResetAvailable(o.passwordResetAvailable))
      .catch(() => undefined);
    return () => {
      cancelled = true;
    };
  }, []);
  const [serverError, setServerError] = useState<string | null>(null);
  const [challengeToken, setChallengeToken] = useState<string | null>(null);
  const [verification, setVerification] = useState<VerificationValue>(emptyVerification);
  const [verifying, setVerifying] = useState(false);
  const [codeError, setCodeError] = useState<string | null>(null);

  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<LoginFormValues>({
    resolver: zodResolver(loginSchema),
    defaultValues: { email: '', password: '' },
  });

  if (user) {
    return <Navigate to={next ?? landingPathFor(user.role)} replace />;
  }

  const backToPassword = (message: string | null) => {
    setChallengeToken(null);
    setVerification(emptyVerification);
    setCodeError(null);
    setServerError(message);
  };

  const onSubmit = async (values: LoginFormValues) => {
    setServerError(null);
    try {
      const result = await login(values);
      if (result.status === 'TOTP_REQUIRED' && result.challengeToken) {
        setChallengeToken(result.challengeToken);
        setVerification(emptyVerification);
        setCodeError(null);
        return;
      }
      setEmail(values.email.trim());
      handleResult(result, { email: values.email.trim(), next });
    } catch (err) {
      setServerError(extractErrorMessage(err, 'Unable to sign in. Please check your credentials.'));
    }
  };

  const onVerify = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!challengeToken) {
      return;
    }
    if (!isVerificationComplete(verification)) {
      setCodeError(
        verification.useRecovery ? 'Enter a recovery code like XXXXX-XXXXX.' : 'Enter the 6-digit code.',
      );
      return;
    }
    setVerifying(true);
    setCodeError(null);
    try {
      handleResult(await verifyLogin({ challengeToken, ...toPayload(verification) }), { email, next });
    } catch (err) {
      if (extractErrorCode(err) === 'MFA_CHALLENGE_INVALID') {
        backToPassword(extractErrorMessage(err, 'Your sign-in session has expired. Please sign in again.'));
      } else {
        setCodeError(extractErrorMessage(err, 'The verification code is invalid or has expired.'));
      }
    } finally {
      setVerifying(false);
    }
  };

  if (challengeToken) {
    return (
      <Box
        sx={{
          minHeight: '100vh',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          bgcolor: 'background.default',
          p: 2,
        }}
      >
        <Paper sx={{ width: '100%', maxWidth: 420, p: 4 }}>
          <Stack spacing={2.5} component="form" onSubmit={(e) => void onVerify(e)} noValidate>
            <Box>
              <Typography variant="h5" color="primary" gutterBottom>
                Onboarding Diary
              </Typography>
              <Typography variant="h6">Two-factor verification</Typography>
              <Typography variant="body2" color="text.secondary">
                {verification.useRecovery
                  ? 'Enter one of your unused recovery codes.'
                  : 'Enter the 6-digit code from your authenticator app (Onboarding-Diary).'}
              </Typography>
            </Box>
            <VerificationCodeField
              value={verification}
              onChange={(v) => {
                setVerification(v);
                setCodeError(null);
              }}
              autoFocus
              disabled={verifying}
              error={Boolean(codeError)}
              helperText={codeError ?? '5 attempts · expires in 5 minutes'}
            />
            <Button type="submit" variant="contained" size="large" fullWidth disabled={verifying}>
              {verifying ? 'Verifying...' : 'Verify'}
            </Button>
            <Button onClick={() => backToPassword(null)} disabled={verifying}>
              Back to sign in
            </Button>
          </Stack>
        </Paper>
      </Box>
    );
  }

  return (
    <Box
      sx={{
        minHeight: '100vh',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        bgcolor: 'background.default',
        p: 2,
      }}
    >
      <Paper sx={{ width: '100%', maxWidth: 420, p: 4 }}>
        <Stack spacing={2.5}>
          <Box>
            <Typography variant="h5" color="primary" gutterBottom>
              Onboarding Diary
            </Typography>
            <Typography variant="h6">Sign in to your account</Typography>
            <Typography variant="body2" color="text.secondary">
              Track your onboarding tasks, issues, feedback, and notes.
            </Typography>
          </Box>

          {serverError && <Alert severity="error">{serverError}</Alert>}

          <Box component="form" onSubmit={handleSubmit(onSubmit)} noValidate>
            <Stack spacing={2}>
              <TextField
                label="Email"
                type="email"
                fullWidth
                autoComplete="email"
                {...register('email')}
                error={Boolean(errors.email)}
                helperText={errors.email?.message}
              />
              <TextField
                label="Password"
                type="password"
                fullWidth
                autoComplete="current-password"
                {...register('password')}
                error={Boolean(errors.password)}
                helperText={errors.password?.message}
              />
              {passwordResetAvailable && (
                <Link
                  component={RouterLink}
                  to="/forgot-password"
                  underline="hover"
                  variant="body2"
                  sx={{ alignSelf: 'flex-end' }}
                >
                  Forgot password?
                </Link>
              )}
              <Button
                type="submit"
                variant="contained"
                size="large"
                fullWidth
                disabled={isSubmitting}
              >
                {isSubmitting ? 'Signing in...' : 'Sign In'}
              </Button>
            </Stack>
          </Box>

          <Typography variant="body2" color="text.secondary" textAlign="center">
            New recruit?{' '}
            <Link component={RouterLink} to="/signup" underline="hover" fontWeight={600}>
              Create an account
            </Link>
          </Typography>
        </Stack>
      </Paper>
    </Box>
  );
}
