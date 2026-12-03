import { useState } from 'react';
import { Link as RouterLink, useNavigate } from 'react-router-dom';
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
import { signup } from '../../api/authApi';
import { extractErrorCode, extractErrorMessage } from '../../api/client';
import { useAuth } from '../../auth/AuthContext';
import { setLoginChallenge } from '../../auth/loginChallenge';

const signupSchema = z
  .object({
    name: z.string().trim().min(1, 'Name is required').max(120, 'Name must be at most 120 characters'),
    email: z
      .string()
      .trim()
      .min(1, 'Email is required')
      .email('Enter a valid email address')
      .max(255, 'Email must be at most 255 characters'),
    password: z
      .string()
      .min(8, 'Password must be at least 8 characters')
      .max(72, 'Password must be at most 72 characters')
      .regex(/[A-Za-z]/, 'Password must include at least one letter')
      .regex(/\d/, 'Password must include at least one number'),
    confirmPassword: z.string().min(1, 'Please confirm your password'),
  })
  .refine((data) => data.password === data.confirmPassword, {
    message: 'Passwords do not match',
    path: ['confirmPassword'],
  });

type SignupFormValues = z.infer<typeof signupSchema>;

export function SignupPage() {
  const navigate = useNavigate();
  const { setSession } = useAuth();
  const [serverError, setServerError] = useState<string | null>(null);

  const {
    register,
    handleSubmit,
    setError,
    formState: { errors, isSubmitting },
  } = useForm<SignupFormValues>({
    resolver: zodResolver(signupSchema),
    defaultValues: { name: '', email: '', password: '', confirmPassword: '' },
  });

  const onSubmit = async (values: SignupFormValues) => {
    setServerError(null);
    try {
      const result = await signup({
        name: values.name.trim(),
        email: values.email.trim(),
        password: values.password,
      });
      if (result.status === 'ENROLLMENT_REQUIRED' && result.challengeToken) {
        setLoginChallenge({
          token: result.challengeToken,
          expiresAt: result.challengeExpiresAt,
          email: values.email.trim(),
        });
        navigate('/login/enroll', { replace: true });
        return;
      }
      setSession(result.token, result.user);
      navigate('/account', { replace: true });
    } catch (err) {
      if (extractErrorCode(err) === 'EMAIL_DOMAIN_NOT_ALLOWED') {
        setError('email', { message: extractErrorMessage(err) });
        return;
      }
      setServerError(extractErrorMessage(err, 'Unable to create account. Please try again.'));
    }
  };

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
      <Paper sx={{ width: '100%', maxWidth: 440, p: 4 }}>
        <Stack spacing={2.5}>
          <Box>
            <Typography variant="h5" color="primary" gutterBottom>
              Onboarding Diary
            </Typography>
            <Typography variant="h6">Create your account</Typography>
            <Typography variant="body2" color="text.secondary">
              New accounts start in Pending status until an Administrator assigns your role and department.
            </Typography>
          </Box>

          {serverError && <Alert severity="error">{serverError}</Alert>}

          <Box component="form" onSubmit={handleSubmit(onSubmit)} noValidate>
            <Stack spacing={2}>
              <TextField
                label="Full Name"
                fullWidth
                autoComplete="name"
                {...register('name')}
                error={Boolean(errors.name)}
                helperText={errors.name?.message}
              />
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
                autoComplete="new-password"
                {...register('password')}
                error={Boolean(errors.password)}
                helperText={errors.password?.message ?? 'Minimum 8 characters with at least one letter and one number'}
              />
              <TextField
                label="Confirm Password"
                type="password"
                fullWidth
                autoComplete="new-password"
                {...register('confirmPassword')}
                error={Boolean(errors.confirmPassword)}
                helperText={errors.confirmPassword?.message}
              />
              <Button
                type="submit"
                variant="contained"
                size="large"
                fullWidth
                disabled={isSubmitting}
              >
                {isSubmitting ? 'Creating account...' : 'Create Account'}
              </Button>
            </Stack>
          </Box>

          <Typography variant="body2" color="text.secondary" textAlign="center">
            Already have an account?{' '}
            <Link component={RouterLink} to="/login" underline="hover" fontWeight={600}>
              Sign in
            </Link>
          </Typography>
        </Stack>
      </Paper>
    </Box>
  );
}
