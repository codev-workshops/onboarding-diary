import { zodResolver } from '@hookform/resolvers/zod';
import { LoginRequest } from '@onboarding-diary/shared';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { Link, useSearchParams } from 'react-router-dom';
import { useAuth } from '../auth/auth-context';
import { Button } from '../components/ui/Button';
import { FormAlert } from '../components/ui/FormAlert';
import { TextField } from '../components/ui/TextField';
import { ApiError } from '../lib/api';
import { AuthCard } from './AuthCard';

export function LoginPage() {
  const { login } = useAuth();
  const [params] = useSearchParams();
  const [formError, setFormError] = useState<string | null>(null);
  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm({ resolver: zodResolver(LoginRequest), defaultValues: { email: '', password: '' } });

  const onSubmit = handleSubmit(async (values) => {
    setFormError(null);
    try {
      await login(values);
    } catch (error) {
      setFormError(
        error instanceof ApiError ? error.message : 'Something went wrong. Please try again.',
      );
    }
  });

  return (
    <AuthCard title="Log in">
      <form noValidate onSubmit={onSubmit} className="flex flex-col gap-4">
        {params.has('next') && !formError && (
          <p className="rounded-lg bg-slate-100 px-3 py-2 text-sm text-slate-700">
            Please log in to continue.
          </p>
        )}
        <FormAlert message={formError} />
        <TextField
          label="Email"
          type="email"
          autoComplete="email"
          error={errors.email?.message}
          {...register('email')}
        />
        <TextField
          label="Password"
          type="password"
          autoComplete="current-password"
          error={errors.password?.message}
          {...register('password')}
        />
        <Button type="submit" isLoading={isSubmitting}>
          Log in
        </Button>
        <p className="text-center text-sm text-slate-600">
          New here?{' '}
          <Link to={{ pathname: '/signup', search: params.toString() }} className="link">
            Create an account
          </Link>
        </p>
      </form>
    </AuthCard>
  );
}
