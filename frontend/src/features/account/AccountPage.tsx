import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import axios from 'axios';
import {
  Alert,
  Box,
  Button,
  Divider,
  Grid2,
  Paper,
  Stack,
  TextField,
  Typography,
} from '@mui/material';
import { changePassword, resendVerification, revokeAllSessions, updateProfile } from '../../api/authApi';
import { extractErrorCode, extractErrorMessage } from '../../api/client';
import type { ApiErrorEnvelope } from '../../api/types';
import { useAuth } from '../../auth/AuthContext';
import { ConfirmDialog } from '../../components/ConfirmDialog';
import { StatusChip } from '../../components/StatusChip';
import { TwoFactorCard } from './TwoFactorCard';
import {
  VerificationCodeField,
  emptyVerification,
  isVerificationComplete,
  toPayload,
  type VerificationValue,
} from '../twofactor/VerificationCodeField';

const profileSchema = z.object({
  name: z.string().trim().min(1, 'Name is required').max(120, 'Name must be at most 120 characters'),
  startDate: z.string().optional(),
});

const passwordSchema = z
  .object({
    currentPassword: z.string().min(1, 'Current password is required'),
    newPassword: z
      .string()
      .min(8, 'New password must be at least 8 characters')
      .max(72, 'New password must be at most 72 characters')
      .regex(/[A-Za-z]/, 'New password must include at least one letter')
      .regex(/\d/, 'New password must include at least one number'),
    confirmNewPassword: z.string().min(1, 'Please confirm your new password'),
  })
  .refine((data) => data.newPassword === data.confirmNewPassword, {
    message: 'Passwords do not match',
    path: ['confirmNewPassword'],
  });

type ProfileFormValues = z.infer<typeof profileSchema>;
type PasswordFormValues = z.infer<typeof passwordSchema>;

export function AccountPage() {
  const { user, token, setSession, clearSession, refreshProfile } = useAuth();
  const navigate = useNavigate();

  const [profileError, setProfileError] = useState<string | null>(null);
  const [profileConflict, setProfileConflict] = useState(false);
  const [profileSuccess, setProfileSuccess] = useState<string | null>(null);

  const [passwordError, setPasswordError] = useState<string | null>(null);
  const [passwordSuccess, setPasswordSuccess] = useState<string | null>(null);
  const [passwordVerification, setPasswordVerification] = useState<VerificationValue>(emptyVerification);
  const [passwordCodeError, setPasswordCodeError] = useState<string | null>(null);

  const [revokeOpen, setRevokeOpen] = useState(false);
  const [revoking, setRevoking] = useState(false);

  const profileForm = useForm<ProfileFormValues>({
    resolver: zodResolver(profileSchema),
    defaultValues: {
      name: user?.name ?? '',
      startDate: user?.startDate ?? '',
    },
  });

  const passwordForm = useForm<PasswordFormValues>({
    resolver: zodResolver(passwordSchema),
    defaultValues: {
      currentPassword: '',
      newPassword: '',
      confirmNewPassword: '',
    },
  });

  useEffect(() => {
    if (user) {
      profileForm.reset({
        name: user.name,
        startDate: user.startDate ?? '',
      });
    }
  }, [user, profileForm]);

  if (!user) {
    return null;
  }

  const onProfileSubmit = async (values: ProfileFormValues) => {
    setProfileError(null);
    setProfileConflict(false);
    setProfileSuccess(null);
    try {
      const updated = await updateProfile({
        name: values.name.trim(),
        startDate: values.startDate ? values.startDate : null,
        version: user.version,
      });
      if (token) {
        setSession(token, updated);
      }
      setProfileSuccess('Profile updated successfully.');
    } catch (err) {
      if (
        axios.isAxiosError<ApiErrorEnvelope>(err) &&
        err.response?.data?.error?.code === 'OPTIMISTIC_LOCK_CONFLICT'
      ) {
        setProfileConflict(true);
      }
      setProfileError(extractErrorMessage(err, 'Failed to update profile.'));
    }
  };

  const unverified = user.role === 'EMAIL_VERIFICATION';
  const twoFactorActive = Boolean(user.twoFactor?.enrolled && user.twoFactor.policy !== 'NOT_AVAILABLE');

  const onPasswordSubmit = async (values: PasswordFormValues) => {
    setPasswordError(null);
    setPasswordSuccess(null);
    setPasswordCodeError(null);
    if (twoFactorActive && !isVerificationComplete(passwordVerification)) {
      setPasswordCodeError(
        passwordVerification.useRecovery ? 'Enter a recovery code like XXXXX-XXXXX.' : 'Enter the 6-digit code.',
      );
      return;
    }
    try {
      const res = await changePassword({
        currentPassword: values.currentPassword,
        newPassword: values.newPassword,
        ...(twoFactorActive ? toPayload(passwordVerification) : {}),
      });
      setSession(res.token, res.user);
      passwordForm.reset();
      setPasswordVerification(emptyVerification);
      setPasswordSuccess('Password updated. All older sessions have been signed out.');
    } catch (err) {
      const code = extractErrorCode(err);
      if (code === 'VERIFICATION_FAILED' || code === 'VERIFICATION_REQUIRED') {
        setPasswordCodeError(extractErrorMessage(err));
        return;
      }
      setPasswordError(extractErrorMessage(err, 'Failed to change password.'));
    }
  };

  const handleRevokeAll = async () => {
    setRevoking(true);
    try {
      await revokeAllSessions();
      clearSession();
      navigate('/login', { replace: true });
    } finally {
      setRevoking(false);
      setRevokeOpen(false);
    }
  };

  return (
    <Stack spacing={3} sx={{ maxWidth: 960 }}>
      <Box>
        <Typography variant="h4">Account &amp; Profile</Typography>
        <Typography variant="body2" color="text.secondary">
          Manage your profile details, password, and active sessions.
        </Typography>
      </Box>

      {user.role === 'EMAIL_VERIFICATION' && <VerificationBanner email={user.email} expiresAt={user.emailVerificationExpiresAt} />}

      {user.role === 'PENDING' && (
        <Alert severity="info">
          <strong>Account Awaiting Activation:</strong> Your account is currently in{' '}
          <strong>Pending</strong> status. An Administrator will assign your role, department, and
          manager so you can access your onboarding diary.
        </Alert>
      )}

      <Paper sx={{ p: 3 }}>
        <Stack spacing={2.5}>
          <Typography variant="h6">Profile Information</Typography>

          <Grid2 container spacing={2}>
            <Grid2 size={{ xs: 12, sm: 6, md: 3 }}>
              <Stack spacing={0.5}>
                <Typography variant="caption" color="text.secondary">
                  Email
                </Typography>
                <Typography variant="body2" fontWeight={500}>
                  {user.email}
                </Typography>
              </Stack>
            </Grid2>
            <Grid2 size={{ xs: 12, sm: 6, md: 3 }}>
              <Stack spacing={0.5}>
                <Typography variant="caption" color="text.secondary">
                  Role
                </Typography>
                <Box>
                  <StatusChip code={user.role} />
                </Box>
              </Stack>
            </Grid2>
            <Grid2 size={{ xs: 12, sm: 6, md: 3 }}>
              <Stack spacing={0.5}>
                <Typography variant="caption" color="text.secondary">
                  Department
                </Typography>
                <Typography variant="body2" fontWeight={500}>
                  {user.departmentName ?? 'Not assigned'}
                </Typography>
              </Stack>
            </Grid2>
            <Grid2 size={{ xs: 12, sm: 6, md: 3 }}>
              <Stack spacing={0.5}>
                <Typography variant="caption" color="text.secondary">
                  Assigned Manager
                </Typography>
                <Typography variant="body2" fontWeight={500}>
                  {user.managerName ?? 'Not assigned'}
                </Typography>
              </Stack>
            </Grid2>
          </Grid2>

          <Divider />

          {profileError && (
            <Alert
              severity={profileConflict ? 'warning' : 'error'}
              action={
                profileConflict ? (
                  <Button
                    color="inherit"
                    size="small"
                    onClick={() => {
                      setProfileError(null);
                      setProfileConflict(false);
                      void refreshProfile();
                    }}
                  >
                    Reload Latest
                  </Button>
                ) : undefined
              }
            >
              {profileError}
            </Alert>
          )}
          {profileSuccess && <Alert severity="success">{profileSuccess}</Alert>}

          <Box component="form" onSubmit={profileForm.handleSubmit(onProfileSubmit)} noValidate>
            <Stack spacing={2} sx={{ maxWidth: 480 }}>
              <TextField
                label="Full Name"
                fullWidth
                {...profileForm.register('name')}
                error={Boolean(profileForm.formState.errors.name)}
                helperText={profileForm.formState.errors.name?.message}
              />
              <TextField
                label="Start Date"
                type="date"
                fullWidth
                slotProps={{ inputLabel: { shrink: true } }}
                {...profileForm.register('startDate')}
              />
              <Box>
                <Button
                  type="submit"
                  variant="contained"
                  disabled={profileForm.formState.isSubmitting}
                >
                  {profileForm.formState.isSubmitting ? 'Saving...' : 'Save Profile'}
                </Button>
              </Box>
            </Stack>
          </Box>
        </Stack>
      </Paper>

      {!unverified && (
      <Paper sx={{ p: 3 }}>
        <Stack spacing={2.5}>
          <Typography variant="h6">Change Password</Typography>
          {passwordError && <Alert severity="error">{passwordError}</Alert>}
          {passwordSuccess && <Alert severity="success">{passwordSuccess}</Alert>}

          <Box component="form" onSubmit={passwordForm.handleSubmit(onPasswordSubmit)} noValidate>
            <Stack spacing={2} sx={{ maxWidth: 480 }}>
              <TextField
                label="Current Password"
                type="password"
                fullWidth
                autoComplete="current-password"
                {...passwordForm.register('currentPassword')}
                error={Boolean(passwordForm.formState.errors.currentPassword)}
                helperText={passwordForm.formState.errors.currentPassword?.message}
              />
              <TextField
                label="New Password"
                type="password"
                fullWidth
                autoComplete="new-password"
                {...passwordForm.register('newPassword')}
                error={Boolean(passwordForm.formState.errors.newPassword)}
                helperText={
                  passwordForm.formState.errors.newPassword?.message ??
                  'Minimum 8 characters with at least one letter and one number'
                }
              />
              <TextField
                label="Confirm New Password"
                type="password"
                fullWidth
                autoComplete="new-password"
                {...passwordForm.register('confirmNewPassword')}
                error={Boolean(passwordForm.formState.errors.confirmNewPassword)}
                helperText={passwordForm.formState.errors.confirmNewPassword?.message}
              />
              {twoFactorActive && (
                <VerificationCodeField
                  value={passwordVerification}
                  onChange={(v) => {
                    setPasswordVerification(v);
                    setPasswordCodeError(null);
                  }}
                  error={Boolean(passwordCodeError)}
                  helperText={passwordCodeError ?? undefined}
                  disabled={passwordForm.formState.isSubmitting}
                />
              )}
              <Box>
                <Button
                  type="submit"
                  variant="contained"
                  disabled={passwordForm.formState.isSubmitting}
                >
                  {passwordForm.formState.isSubmitting ? 'Updating...' : 'Update Password'}
                </Button>
              </Box>
            </Stack>
          </Box>
        </Stack>
      </Paper>

      )}

      {user.twoFactor && !unverified && <TwoFactorCard status={user.twoFactor} />}

      {!unverified && (
      <Paper sx={{ p: 3 }}>
        <Stack spacing={1.5}>
          <Typography variant="h6">Session Security</Typography>
          <Typography variant="body2" color="text.secondary">
            Immediately invalidate all active sessions across all browsers and devices. You will be
            signed out and redirected to the sign-in screen.
          </Typography>
          <Box>
            <Button
              variant="outlined"
              color="error"
              onClick={() => setRevokeOpen(true)}
            >
              Sign Out All Sessions
            </Button>
          </Box>
        </Stack>
      </Paper>
      )}

      <ConfirmDialog
        open={revokeOpen}
        title="Sign Out All Sessions?"
        message="This will immediately revoke every active session for your account across all devices. You will need to sign in again."
        confirmLabel="Sign Out All"
        confirmColor="error"
        isSubmitting={revoking}
        onCancel={() => setRevokeOpen(false)}
        onConfirm={() => void handleRevokeAll()}
      />
    </Stack>
  );
}

function VerificationBanner({ email, expiresAt }: { email: string; expiresAt?: string | null }) {
  const [sending, setSending] = useState(false);
  const [result, setResult] = useState<{ severity: 'success' | 'error'; message: string } | null>(null);

  const onResend = async () => {
    setSending(true);
    setResult(null);
    try {
      await resendVerification();
      setResult({ severity: 'success', message: `We sent a new verification link to ${email}.` });
    } catch (err) {
      setResult({ severity: 'error', message: extractErrorMessage(err, 'Unable to send a new link.') });
    } finally {
      setSending(false);
    }
  };

  return (
    <Stack spacing={1}>
      <Alert
        severity="warning"
        action={
          <Button color="inherit" size="small" onClick={() => void onResend()} disabled={sending}>
            {sending ? 'Sending...' : 'Resend verification email'}
          </Button>
        }
      >
        <strong>Check your email:</strong> we sent a verification link to <strong>{email}</strong>. Open it while
        signed in to activate your account.
        {expiresAt && (
          <>
            {' '}
            Unverified accounts are deleted after {new Date(expiresAt).toLocaleString()}.
          </>
        )}
      </Alert>
      {result && <Alert severity={result.severity}>{result.message}</Alert>}
    </Stack>
  );
}
