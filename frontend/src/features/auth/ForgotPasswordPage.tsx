import { useState } from 'react';
import { Link as RouterLink, Navigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { Alert, Box, Button, CircularProgress, Link, Stack, TextField } from '@mui/material';
import { getAuthOptions, requestPasswordReset } from '../../api/authApi';
import { extractErrorMessage } from '../../api/client';
import { AuthCard } from '../../components/AuthCard';

const schema = z.object({
  email: z.string().trim().min(1, 'Email is required').email('Enter a valid email address'),
});

/** `/forgot-password` (US-49): the reply never reveals whether the email is registered. */
export function ForgotPasswordPage() {
  const { data: options, isLoading } = useQuery({ queryKey: ['auth-options'], queryFn: getAuthOptions });
  const [sent, setSent] = useState<string | null>(null);
  const [serverError, setServerError] = useState<string | null>(null);
  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<z.infer<typeof schema>>({ resolver: zodResolver(schema), defaultValues: { email: '' } });

  if (isLoading) {
    return (
      <Box sx={{ display: 'flex', justifyContent: 'center', alignItems: 'center', minHeight: '100vh' }}>
        <CircularProgress />
      </Box>
    );
  }
  if (!options?.passwordResetAvailable) {
    return <Navigate to="/login" replace />;
  }

  const onSubmit = async (values: z.infer<typeof schema>) => {
    setServerError(null);
    try {
      setSent(await requestPasswordReset(values.email.trim()));
    } catch (err) {
      setServerError(extractErrorMessage(err, 'Unable to send the request. Please try again.'));
    }
  };

  return (
    <AuthCard
      title="Reset your password"
      subtitle="Enter your account email and we'll send you a link to choose a new password."
    >
      {sent ? (
        <Alert severity="success">{sent}</Alert>
      ) : (
        <Stack spacing={2} component="form" onSubmit={handleSubmit(onSubmit)} noValidate>
          {serverError && <Alert severity="error">{serverError}</Alert>}
          <TextField
            label="Email"
            type="email"
            autoComplete="email"
            autoFocus
            fullWidth
            {...register('email')}
            error={Boolean(errors.email)}
            helperText={errors.email?.message}
          />
          <Button type="submit" variant="contained" size="large" disabled={isSubmitting}>
            {isSubmitting ? 'Sending...' : 'Send reset link'}
          </Button>
        </Stack>
      )}
      <Link component={RouterLink} to="/login" underline="hover" textAlign="center" variant="body2">
        Back to sign in
      </Link>
    </AuthCard>
  );
}
