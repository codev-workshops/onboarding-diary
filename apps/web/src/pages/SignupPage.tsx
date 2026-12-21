import { zodResolver } from '@hookform/resolvers/zod';
import { PASSWORD_MIN_LENGTH, shiftIsoDate } from '@onboarding-diary/shared';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { Link, useSearchParams } from 'react-router-dom';
import { toast } from 'sonner';
import { useAuth } from '../auth/auth-context';
import { Button } from '../components/ui/Button';
import { FormAlert } from '../components/ui/FormAlert';
import { TextField } from '../components/ui/TextField';
import { localTodayIso } from '../lib/dates';
import { applyServerErrors } from '../lib/form-errors';
import { SignupForm } from '../lib/form-schemas';
import { AuthCard } from './AuthCard';

const FIELDS = ['name', 'email', 'password', 'department', 'startDate'] as const;

export function SignupPage() {
  const { signup } = useAuth();
  const [params] = useSearchParams();
  const [formError, setFormError] = useState<string | null>(null);
  const today = localTodayIso();
  const {
    register,
    handleSubmit,
    setError,
    formState: { errors, isSubmitting },
  } = useForm({
    resolver: zodResolver(SignupForm),
    defaultValues: {
      name: '',
      email: '',
      password: '',
      confirmPassword: '',
      department: '',
      startDate: today,
    },
  });

  const onSubmit = handleSubmit(async ({ confirmPassword: _, ...body }) => {
    setFormError(null);
    try {
      await signup(body);
      toast.success(`Welcome, ${body.name}!`);
    } catch (error) {
      setFormError(applyServerErrors(error, setError, FIELDS));
    }
  });

  return (
    <AuthCard title="Create your account">
      <form noValidate onSubmit={onSubmit} className="flex flex-col gap-4">
        <FormAlert message={formError} />
        <TextField
          label="Full name"
          autoComplete="name"
          error={errors.name?.message}
          {...register('name')}
        />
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
          autoComplete="new-password"
          hint={`At least ${PASSWORD_MIN_LENGTH} characters.`}
          error={errors.password?.message}
          {...register('password')}
        />
        <TextField
          label="Confirm password"
          type="password"
          autoComplete="new-password"
          error={errors.confirmPassword?.message}
          {...register('confirmPassword')}
        />
        <TextField
          label="Department"
          autoComplete="organization-title"
          error={errors.department?.message}
          {...register('department')}
        />
        <TextField
          label="Start date"
          type="date"
          min={shiftIsoDate(today, { years: -1 })}
          max={shiftIsoDate(today, { months: 6 })}
          error={errors.startDate?.message}
          {...register('startDate')}
        />
        <Button type="submit" isLoading={isSubmitting}>
          Create account
        </Button>
        <p className="text-center text-sm text-slate-600">
          Already have an account?{' '}
          <Link to={{ pathname: '/login', search: params.toString() }} className="link">
            Log in
          </Link>
        </p>
      </form>
    </AuthCard>
  );
}
